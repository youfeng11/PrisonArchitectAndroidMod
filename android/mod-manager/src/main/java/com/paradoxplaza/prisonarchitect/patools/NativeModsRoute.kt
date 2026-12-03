package com.paradoxplaza.prisonarchitect.patools

import android.os.Build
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
internal fun NativeModsRoute(model: NativeModsModel, pickMod: () -> Unit, openGame: () -> Unit, openRepository: () -> Unit) {
    val review = model.installReview
    val canEdit = !model.busy && !model.pickingArchive && review == null
    val snackbar = remember { SnackbarHostState() }
    val notice = model.message
    val noticeText = notice?.let { stringResource(it.resource, *it.args) }

    LaunchedEffect(notice, noticeText) {
        if (notice != null && noticeText != null) {
            snackbar.showSnackbar(noticeText)
            model.dismissMessage(notice)
        }
    }

    NativeModsTheme {
        model.operationError?.let { failure ->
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
                onConfirm = model::confirmInstall,
                onDismiss = model::dismissInstall,
            )
        }
        if (model.restartRequest != null) {
            ModConfirmationDialog(
                title = R.string.mods_restart_title,
                message = stringResource(R.string.mods_restart_message),
                confirmLabel = R.string.mods_restart,
                onConfirm = { model.restart(openGame) },
                onDismiss = model::dismissRestart,
                cancelLabel = R.string.mods_return,
                onCancel = {
                    model.dismissRestart()
                    openGame()
                },
            )
        }
        NativeModsScreen(
            state = NativeModsUiState(
                mods = model.mods,
                loaded = model.loaded,
                canRefresh = canEdit,
                canPlay = canEdit,
                showProgress = model.busy && !model.refreshing,
                refreshing = model.refreshing,
                needsRestart = model.needsRestart,
                thumbnailRevision = model.thumbnailRevision,
                importPending = review != null,
            ),
            actions = NativeModsActions(
                pickMod = pickMod,
                refresh = { model.refresh() },
                enable = model::enable,
                move = model::move,
                remove = model::remove,
                play = { model.play(openGame) },
                openRepository = openRepository,
                downloadWorkshop = model::downloadWorkshop,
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
