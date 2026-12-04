package com.paradoxplaza.prisonarchitect.patools

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

import androidx.compose.animation.core.tween
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.res.stringResource
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import com.paradoxplaza.prisonarchitect.patools.workshop.WorkshopItem
import com.paradoxplaza.prisonarchitect.patools.workshop.WorkshopDetails
import com.paradoxplaza.prisonarchitect.patools.workshop.WorkshopDetailsUiState
import com.paradoxplaza.prisonarchitect.patools.workshop.WorkshopUiState
import com.paradoxplaza.prisonarchitect.patools.workshop.LocalWorkshopTransition
import kotlinx.serialization.Serializable

@Serializable private data object Manager : NavKey
@Serializable private data object Workshop : NavKey
@Serializable private data class WorkshopDetail(val item: WorkshopItem) : NavKey

@Composable
internal fun NativeModsScreen(
    state: NativeModsUiState,
    actions: NativeModsActions,
    snackbar: SnackbarHostState,
    workshop: WorkshopUiState = WorkshopUiState(),
    workshopDetails: WorkshopDetailsUiState = WorkshopDetailsUiState(),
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
            icon = R.drawable.ms_delete_24,
            destructive = true,
            onConfirm = {
                removing = null
                actions.remove(mod)
            },
            onDismiss = { removing = null },
        )
    }
    val back = { if (stack.size > 1) stack.removeAt(stack.lastIndex); Unit }
    SharedTransitionLayout {
        CompositionLocalProvider(LocalWorkshopTransition provides this) {
            NavDisplay(backStack = stack, onBack = back,
                transitionSpec = { workshopTransition() },
                popTransitionSpec = { workshopTransition() },
                predictivePopTransitionSpec = { workshopTransition() },
                entryProvider = entryProvider {
                    // Only used while the saved legacy destination is being migrated above.
                    entry<Workshop> {}
                    entry<WorkshopDetail> { route ->
                        WorkshopDetails(route.item, canEdit = state.canEdit, showProgress = state.showProgress,
                            onBack = back, download = actions.workshop.download, state = workshopDetails, load = actions.workshop.showDetails,
                            installed = route.item.id in installed, downloading = state.downloading == route.item.id)
                    }
                    entry<Manager> {
                        NativeModsHome(state, actions, snackbar, reorder, { details = it }, { removing = it },
                            workshop, installed, pager, { stack.add(WorkshopDetail(it)) })
                    }
                })
        }
    }
}

private fun workshopTransition() = fadeIn(tween(400)) togetherWith fadeOut(tween(400))
