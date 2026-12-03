package com.paradoxplaza.prisonarchitect.patools

import com.paradoxplaza.prisonarchitect.patools.workshop.SteamWorkshop
import com.paradoxplaza.prisonarchitect.patools.workshop.WorkshopBrowser
import com.paradoxplaza.prisonarchitect.patools.workshop.WorkshopDetails
import com.paradoxplaza.prisonarchitect.patools.workshop.WorkshopUiState

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import kotlinx.serialization.Serializable

@Serializable private data object Manager : NavKey
@Serializable private data object Workshop : NavKey
@Serializable private data class WorkshopDetail(val item: SteamWorkshop.Item) : NavKey

internal class NativeModsActions(
    val pickMod: () -> Unit,
    val refresh: () -> Unit,
    val enable: (NativeModStore.InstalledMod, Boolean) -> Unit,
    val move: (NativeModStore.InstalledMod, Int) -> Unit,
    val remove: (NativeModStore.InstalledMod) -> Unit,
    val play: () -> Unit,
    val openRepository: () -> Unit,
    val downloadWorkshop: (String) -> Unit,
    val showWorkshop: (String) -> Unit,
    val searchWorkshop: (String) -> Unit,
    val sortWorkshop: (String) -> Unit,
    val pageWorkshop: (Int) -> Unit,
    val retryListing: () -> Unit,
    val leaveWorkshop: () -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NativeModsScreen(
    state: NativeModsUiState,
    actions: NativeModsActions,
    snackbar: SnackbarHostState,
    workshop: WorkshopUiState = WorkshopUiState(),
) {
    val reorder = remember { ModReorderState() }
    var removing by rememberSaveable { mutableStateOf<String?>(null) }
    var details by rememberSaveable { mutableStateOf<String?>(null) }
    var workshopInput by rememberSaveable { mutableStateOf<String?>(null) }
    val stack = rememberNavBackStack(Manager)
    LaunchedEffect(Workshop in stack) {
        if (Workshop !in stack) actions.leaveWorkshop()
    }

    LaunchedEffect(state.importPending) {
        if (state.importPending) {
            details = null
            removing = null
            workshopInput = null
        }
    }

    state.mods.firstOrNull { it.directory.fileName.toString() == details }?.let { mod ->
        ModDetailsDialog(mod, onClose = { details = null })
    }
    state.mods.firstOrNull { it.directory.fileName.toString() == removing }?.let { mod ->
        ModConfirmationDialog(
            title = R.string.mods_delete_title,
            message = stringResource(R.string.mods_delete_message, mod.name),
            confirmLabel = R.string.mods_delete,
            confirmEnabled = state.canEdit,
            onConfirm = {
                removing = null
                actions.remove(mod)
            },
            onDismiss = { removing = null },
        )
    }
    workshopInput?.let { input ->
        val id = SteamWorkshop.itemId(input)
        AlertDialog(
            onDismissRequest = { workshopInput = null },
            title = { Text(stringResource(R.string.mods_workshop)) },
            text = {
                OutlinedTextField(value = input, onValueChange = { workshopInput = it }, singleLine = true,
                    label = { Text(stringResource(R.string.mods_workshop_link)) },
                    isError = input.isNotBlank() && id == null)
            },
            confirmButton = {
                TextButton(enabled = id != null && state.canEdit, onClick = {
                    if (id != null) {
                        workshopInput = null
                        actions.downloadWorkshop(id)
                    }
                }) { Text(stringResource(R.string.mods_workshop_download)) }
            },
            dismissButton = {
                TextButton(onClick = { workshopInput = null }) { Text(stringResource(android.R.string.cancel)) }
            },
        )
    }
    val back = { if (stack.size > 1) stack.removeAt(stack.lastIndex); Unit }
    NavDisplay(backStack = stack, onBack = back,
        transitionSpec = {
            slideInHorizontally(tween(300)) { it } togetherWith slideOutHorizontally(tween(300)) { -it / 4 }
        },
        popTransitionSpec = { workshopBackTransition() },
        predictivePopTransitionSpec = { edge ->
            workshopBackTransition(if (edge == androidx.activity.BackEventCompat.EDGE_RIGHT) -1 else 1)
        },
        entryProvider = entryProvider {
        entry<Workshop> {
            WorkshopBrowser(
                state = workshop, canEdit = state.canEdit, showProgress = state.showProgress,
                onBack = back, onPaste = { workshopInput = "" },
                onShow = actions.showWorkshop, onSearch = actions.searchWorkshop,
                onSort = actions.sortWorkshop, onPage = actions.pageWorkshop, onRetry = actions.retryListing,
                onSelect = { stack.add(WorkshopDetail(it)) })
        }
        entry<WorkshopDetail> { route ->
            WorkshopDetails(route.item, canEdit = state.canEdit, showProgress = state.showProgress,
                onBack = back, download = actions.downloadWorkshop)
        }
        entry<Manager> {
            ManagerHome(state, actions, snackbar, reorder, { details = it }, { removing = it }, { stack.add(Workshop) })
        }
    })
}

private fun workshopBackTransition(direction: Int = 1) =
    (slideInHorizontally(tween(300)) { -direction * it / 4 } togetherWith
        slideOutHorizontally(tween(300)) { direction * it }).apply { targetContentZIndex = -1f }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ManagerHome(state: NativeModsUiState, actions: NativeModsActions, snackbar: SnackbarHostState,
                        reorder: ModReorderState, details: (String) -> Unit, remove: (String) -> Unit, browse: () -> Unit) {
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.mods_title)) },
                actions = {
                    IconButton(enabled = state.canEdit, onClick = browse) {
                        Icon(painterResource(R.drawable.ms_storefront_24), contentDescription = stringResource(R.string.mods_workshop_browse))
                    }
                    IconButton(onClick = actions.openRepository) {
                        Icon(painterResource(R.drawable.ic_github), contentDescription = stringResource(R.string.mods_open_repository))
                    }
                },
                windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
            )
        },
        bottomBar = { PlayModBar(state, reorder.dragging == null, actions.play) },
    ) { insets ->
        NativeModsList(
            state = state,
            actions = actions,
            reorder = reorder,
            showDetails = { details(it.directory.fileName.toString()) },
            requestRemoval = { remove(it.directory.fileName.toString()) },
            modifier = Modifier.fillMaxSize().padding(insets).consumeWindowInsets(insets),
        )
    }
}

@Composable
private fun PlayModBar(state: NativeModsUiState, idle: Boolean, play: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Box(
            Modifier.fillMaxWidth().windowInsetsPadding(
                WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
            ),
            contentAlignment = Alignment.Center,
        ) {
            if (state.showProgress) {
                LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.TopCenter))
            }
            Button(
                modifier = Modifier.widthIn(max = 740.dp).fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                enabled = state.canPlay && idle,
                onClick = play,
            ) {
                ModActionLabel(
                    R.drawable.ms_sports_esports_24,
                    if (state.needsRestart) R.string.mods_apply_and_play else R.string.mods_play,
                )
            }
        }
    }
}
