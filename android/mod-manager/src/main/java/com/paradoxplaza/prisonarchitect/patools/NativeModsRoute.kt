package com.paradoxplaza.prisonarchitect.patools

import android.os.Build
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import com.paradoxplaza.prisonarchitect.patools.workshop.WorkshopViewModel
import com.paradoxplaza.prisonarchitect.patools.workshop.WorkshopActions
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource

@Composable
internal fun NativeModsRoute(model: NativeModsViewModel, workshop: WorkshopViewModel, pickMod: () -> Unit, openGame: () -> Unit, openRepository: () -> Unit) {
    val ui by model.uiState.collectAsStateWithLifecycle()
    val workshopState by workshop.uiState.collectAsStateWithLifecycle()
    val detailState by workshop.detailsState.collectAsStateWithLifecycle()
    val launch by rememberUpdatedState(openGame)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(model, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            model.launches.collect { launch() }
        }
    }
    val review = ui.review
    val snackbar = remember { SnackbarHostState() }
    val notice = ui.message
    val noticeText = notice?.let { stringResource(it.resource, *it.args) }

    LaunchedEffect(notice, noticeText) {
        if (notice != null && noticeText != null) {
            snackbar.showSnackbar(noticeText)
            model.dismissMessage(notice)
        }
    }

    NativeModsTheme {
        ui.operationError?.let { failure ->
            ModErrorDialog(
                message = stringResource(failure.notice.resource, *failure.notice.args),
                details = failure.details,
                onClose = model::dismissError,
                onRetry = if (failure.workshopId != null) model::retryWorkshop else null,
            )
        }
        if (review != null) {
            ModInstallDialog(
                name = review.name,
                warning = review.dlcWarning,
                replacing = review.replacesExisting,
                requirements = review.requirements,
                onConfirm = model::confirmInstall,
                onDismiss = model::dismissInstall,
            )
        }
        if (ui.confirmRestart) {
            ModConfirmationDialog(
                title = R.string.mods_restart_title,
                message = stringResource(R.string.mods_restart_message),
                confirmLabel = R.string.mods_restart,
                onConfirm = model::restart,
                onDismiss = model::dismissRestart,
                cancelLabel = R.string.mods_return,
                icon = R.drawable.ms_sports_esports_24,
                onCancel = {
                    model.dismissRestart()
                    openGame()
                },
            )
        }
        NativeModsScreen(
            workshop = workshopState,
            workshopDetails = detailState,
            state = ui,
            actions = NativeModsActions(
                pickMod = pickMod,
                refresh = { model.refresh() },
                enable = model::enable,
                move = model::move,
                remove = model::remove,
                play = model::play,
                openRepository = openRepository,
                workshop = WorkshopActions(
                    show = workshop::show,
                    search = workshop::search,
                    sort = workshop::sort,
                    period = workshop::period,
                    goToPage = workshop::goTo,
                    retry = workshop::retry,
                    showDetails = workshop::showDetails,
                    download = model::downloadWorkshop,
                ),
            ),
            snackbar = snackbar,
        )
    }
}

@Composable
internal fun NativeModsTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val dark = isSystemInDarkTheme()
    val dynamic = Build.VERSION.SDK_INT >= 31 && !LocalInspectionMode.current
    MaterialTheme(
        colorScheme = when {
            dynamic && dark -> dynamicDarkColorScheme(context)
            dynamic -> dynamicLightColorScheme(context)
            dark -> darkColorScheme()
            else -> lightColorScheme()
        },
        content = content,
    )
}
