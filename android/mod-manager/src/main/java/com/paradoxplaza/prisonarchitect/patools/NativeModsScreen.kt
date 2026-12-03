package com.paradoxplaza.prisonarchitect.patools

import com.paradoxplaza.prisonarchitect.patools.workshop.SteamWorkshop
import com.paradoxplaza.prisonarchitect.patools.workshop.WorkshopBrowser
import com.paradoxplaza.prisonarchitect.patools.workshop.WorkshopDetails
import com.paradoxplaza.prisonarchitect.patools.workshop.WorkshopUiState

import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.runtime.mutableIntStateOf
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
    val showWorkshopDetails: (String, Boolean) -> Unit,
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
    val stack = rememberNavBackStack(Manager)
    val pager = rememberPagerState(pageCount = { 2 })
    // Restore a stack saved before Workshop became a tab in the shared home.
    LaunchedEffect(Unit) {
        if (Workshop in stack) {
            stack.remove(Workshop)
            pager.scrollToPage(1)
        }
    }
    var handledInstall by rememberSaveable { mutableIntStateOf(state.installRevision) }
    LaunchedEffect(state.installRevision) {
        if (state.installRevision != handledInstall) {
            handledInstall = state.installRevision
            while (stack.size > 1) stack.removeAt(stack.lastIndex)
            pager.scrollToPage(0)
        }
    }
    val installed = remember(state.mods) { state.mods.mapNotNull { it.workshopId }.toSet() }

    LaunchedEffect(state.importPending) {
        if (state.importPending) {
            details = null
            removing = null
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
    val back = { if (stack.size > 1) stack.removeAt(stack.lastIndex); Unit }
    NavDisplay(backStack = stack, onBack = back,
        transitionSpec = {
            slideInHorizontally(tween(300)) { it } togetherWith slideOutHorizontally(tween(300)) { -it / 4 }
        },
        popTransitionSpec = { workshopBackTransition() },
        predictivePopTransitionSpec = { workshopBackTransition() },
        entryProvider = entryProvider {
            // Only used while the saved legacy destination is being migrated above.
            entry<Workshop> {}
            entry<WorkshopDetail> { route ->
                WorkshopDetails(route.item, canEdit = state.canEdit, showProgress = state.showProgress,
                    onBack = back, download = actions.downloadWorkshop, state = workshop, load = actions.showWorkshopDetails,
                    installed = route.item.id in installed, downloading = state.downloading == route.item.id)
            }
            entry<Manager> {
                ManagerHome(state, actions, snackbar, reorder, { details = it }, { removing = it },
                    workshop, installed, pager, { stack.add(WorkshopDetail(it)) })
            }
    })
}

private fun workshopBackTransition() =
    slideInHorizontally(tween(300)) { -it / 4 } togetherWith
        slideOutHorizontally(tween(300)) { it }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ManagerHome(state: NativeModsUiState, actions: NativeModsActions, snackbar: SnackbarHostState,
                        reorder: ModReorderState, details: (String) -> Unit, remove: (String) -> Unit,
                        workshop: WorkshopUiState, installed: Set<String>, pager: PagerState,
                        select: (SteamWorkshop.Item) -> Unit) {
    val scope = rememberCoroutineScope()
    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            Column {
                TopAppBar(
                    title = { Text(stringResource(R.string.mods_title)) },
                    actions = {
                        IconButton(onClick = actions.openRepository) {
                            Icon(painterResource(R.drawable.ic_github), stringResource(R.string.mods_open_repository))
                        }
                    },
                    windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                )
                ModDestinations(pager.currentPage == 1,
                    onInstalled = { scope.launch { pager.animateScrollToPage(0) } },
                    onWorkshop = { scope.launch { pager.animateScrollToPage(1) } })
            }
        },
    ) { insets ->
        HorizontalPager(pager, beyondViewportPageCount = 1, userScrollEnabled = reorder.dragging == null,
            modifier = Modifier.fillMaxSize().padding(insets).consumeWindowInsets(insets)) { page ->
            when (page) {
                0 -> Column(Modifier.fillMaxSize()) {
                    NativeModsList(
                        state = state,
                        actions = actions,
                        reorder = reorder,
                        showDetails = { details(it.directory.fileName.toString()) },
                        requestRemoval = { remove(it.directory.fileName.toString()) },
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    )
                    PlayModBar(state, reorder.dragging == null, actions.play)
                }
                1 -> WorkshopBrowser(
                    state = workshop, showProgress = state.showProgress, installed = installed,
                    active = pager.currentPage == 1,
                    onShow = actions.showWorkshop, onSearch = actions.searchWorkshop,
                    onSort = actions.sortWorkshop, onPage = actions.pageWorkshop,
                    onRetry = actions.retryListing, onSelect = select,
                )
            }
        }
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


@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModDestinations(workshop: Boolean, onInstalled: () -> Unit, onWorkshop: () -> Unit) {
    PrimaryTabRow(selectedTabIndex = if (workshop) 1 else 0,
        modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
        Tab(selected = !workshop, onClick = onInstalled,
            text = { Text(stringResource(R.string.mods_installed)) },
            icon = { Icon(painterResource(R.drawable.ms_extension_24), null) })
        Tab(selected = workshop, onClick = onWorkshop,
            text = { Text(stringResource(R.string.mods_workshop_browse)) },
            icon = { Icon(painterResource(R.drawable.ms_storefront_24), null) })
    }
}
