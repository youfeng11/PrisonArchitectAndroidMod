package com.paradoxplaza.prisonarchitect.patools

import com.paradoxplaza.prisonarchitect.patools.workshop.SteamWorkshop

import android.net.Uri
import android.util.Log
import androidx.annotation.StringRes
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import java.io.FileNotFoundException
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class InstallReview(val name: String, val dlcWarning: ModDlcWarning?, val replacesExisting: Boolean)

internal data class NativeModsUiState(
    val mods: List<NativeModStore.InstalledMod> = emptyList(),
    val loaded: Boolean = false,
    val busy: Boolean = false,
    val refreshing: Boolean = false,
    val pickingArchive: Boolean = false,
    val needsRestart: Boolean = false,
    val confirmRestart: Boolean = false,
    val thumbnailRevision: Int = 0,
    val installRevision: Int = 0,
    val downloading: String? = null,
    val review: InstallReview? = null,
    val message: NativeModsViewModel.Notice? = null,
    val operationError: NativeModsViewModel.OperationError? = null,
) {
    val importPending get() = review != null
    val canRefresh get() = !busy && !pickingArchive && !importPending
    val canEdit get() = loaded && canRefresh
    val canPlay get() = canRefresh
    val showProgress get() = busy && !refreshing
}

@HiltViewModel
internal class NativeModsViewModel @Inject constructor(
    private val sessions: GameSessions,
    private val imports: ModImports,
    private val diagnostics: ModImportDiagnostics,
    private val store: NativeModStore,
) : ViewModel() {
    class Notice(@StringRes val resource: Int, vararg arguments: String) {
        val args = arguments
    }
    class OperationError(val notice: Notice, val details: String, val workshopId: String? = null)
    private data class ImportRequest(val uri: Uri, val confirm: Boolean)

    private var pendingImport: ImportRequest? = null
    private var activeImport: ImportRequest? = null
    // A recreated process must obtain fresh consent, even for a file picker URI.
    val archiveToRestore: Uri? get() = activeImport?.uri ?: pendingImport?.uri
    private var hasResumed = false
    private val mutableState = MutableStateFlow(NativeModsUiState(needsRestart = sessions.hasPendingChanges))
    val uiState = mutableState.asStateFlow()
    private var state: NativeModsUiState
        get() = mutableState.value
        set(value) { mutableState.value = value }

    private val launchRequests = Channel<Unit>(Channel.CONFLATED)
    val launches = launchRequests.receiveAsFlow()
    private var installReview: NativeModStore.PreparedImport? = null
    private var restartRequest: GameSession? = null

    init { reload(showConfirmation = false) }

    fun onResume() {
        if (pendingSession() != restartRequest) dismissRestart()
        if (hasResumed) refresh(showConfirmation = false)
        hasResumed = true
    }

    fun refresh(showConfirmation: Boolean = true) {
        if (state.busy || state.pickingArchive || installReview != null) return
        reload(showConfirmation)
    }

    private fun reload(showConfirmation: Boolean) = runTask {
        state = state.copy(refreshing = state.loaded)
        try {
            if (!state.loaded) {
                val previous = withContext(Dispatchers.IO) { diagnostics.previousFailure() }
                if (previous != null) state = state.copy(operationError = OperationError(Notice(previous.reason), previous.details))
            }
            val updated = withContext(Dispatchers.IO) { store.listByPriority() }
            state = state.copy(mods = updated, loaded = true, thumbnailRevision = state.thumbnailRevision + 1)
            if (showConfirmation) state = state.copy(message = Notice(R.string.mods_refreshed))
        } finally {
            state = state.copy(refreshing = false)
        }
    }

    fun startPicker() {
        state = state.copy(pickingArchive = true)
    }

    fun onArchivePicked(uri: Uri?) {
        state = state.copy(pickingArchive = false)
        if (uri == null) startPendingImport() else requestImport(ImportRequest(uri, confirm = false))
    }

    fun offerExternalArchive(uri: Uri) = requestImport(ImportRequest(uri, confirm = true))

    fun downloadWorkshop(id: String) = runTask {
        state = state.copy(downloading = id)
        var staged: NativeModStore.PreparedImport? = null
        try {
            withContext(Dispatchers.IO) {
                staged = imports.fromWorkshop(id)
            }
            diagnostics.complete()
            review(checkNotNull(staged))
            staged = null
        } catch (failure: SteamWorkshop.Unavailable) {
            reportFailure(failure, R.string.mods_workshop_unavailable)
        } catch (failure: SteamWorkshop.ConnectionFailure) {
            val reason = when (failure.stage) {
                SteamWorkshop.Stage.DETAILS -> R.string.mods_workshop_details_error
                SteamWorkshop.Stage.FILE -> R.string.mods_workshop_file_error
            }
            reportFailure(failure, reason, workshopId = id)
        } finally {
            state = state.copy(downloading = null)
            staged?.let { withContext(NonCancellable + Dispatchers.IO) { it.close() } }
        }
    }

    private fun review(prepared: NativeModStore.PreparedImport) {
        installReview = prepared
        state = state.copy(review = InstallReview(prepared.name, prepared.dlcWarning, prepared.replacesExisting))
    }

    fun dismissInstall() = runTask {
        val prepared = installReview ?: return@runTask
        installReview = null
        state = state.copy(review = null)
        activeImport = null
        withContext(NonCancellable + Dispatchers.IO) { prepared.close() }
    }

    fun confirmInstall() = runTask {
        val prepared = installReview ?: return@runTask
        installReview = null
        state = state.copy(review = null)
        activeImport = null
        commitImport(prepared)
    }

    override fun onCleared() {
        installReview?.let { prepared -> CoroutineScope(Dispatchers.IO).launch { prepared.close() } }
        super.onCleared()
    }

    fun enable(mod: NativeModStore.InstalledMod, value: Boolean) = change { store.setEnabled(mod, value) }

    fun move(mod: NativeModStore.InstalledMod, targetIndex: Int) {
        if (state.busy || !state.loaded || state.pickingArchive || installReview != null) return
        val previous = state.mods
        val from = previous.indexOfFirst { it.directory == mod.directory && it.enabled }
        val enabledCount = previous.count { it.enabled }
        if (from < 0 || targetIndex !in 0 until enabledCount || from == targetIndex) return

        state = state.copy(mods = previous.toMutableList().apply { add(targetIndex, removeAt(from)) })
        runTask {
            try {
                changeAndReload { store.moveToPriority(mod.name, targetIndex) }
            } catch (failure: Exception) {
                state = state.copy(mods = previous)
                throw failure
            }
        }
    }

    fun remove(mod: NativeModStore.InstalledMod) = change { store.remove(mod) }

    private fun setPendingSession(session: GameSession?) {
        sessions.record(session)
        state = state.copy(needsRestart = session != null)
    }

    private fun pendingSession(): GameSession? {
        val current = sessions.pending()
        state = state.copy(needsRestart = current != null)
        return current
    }

    fun play() {
        restartRequest = pendingSession()
        if (restartRequest == null) launchRequests.trySend(Unit)
        else state = state.copy(confirmRestart = true)
    }

    fun dismissRestart() {
        restartRequest = null
        state = state.copy(confirmRestart = false)
    }

    fun restart() = runTask {
        val confirmed = restartRequest ?: return@runTask
        dismissRestart()
        if (!sessions.stopIfCurrent(confirmed)) {
            error(R.string.mods_game_still_running)
            return@runTask
        }
        setPendingSession(null)
        state = state.copy(message = null)
        launchRequests.trySend(Unit)
    }

    fun error(@StringRes resource: Int, vararg arguments: String) {
        state = state.copy(operationError = OperationError(Notice(resource, *arguments), ""))
    }

    fun dismissError() {
        state = state.copy(operationError = null)
        startPendingImport()
    }

    fun retryWorkshop() {
        val id = state.operationError?.workshopId ?: return
        if (state.busy) return
        state = state.copy(operationError = null)
        downloadWorkshop(id)
    }

    private fun reportFailure(failure: Throwable, @StringRes resource: Int, vararg arguments: String, workshopId: String? = null) {
        Log.e("PAToolsMods", "Mod operation failed", failure)
        state = state.copy(operationError = OperationError(Notice(resource, *arguments), diagnostics.describe(failure), workshopId))
        diagnostics.complete()
    }

    fun dismissMessage(notice: Notice) {
        if (state.message === notice) state = state.copy(message = null)
    }

    private fun requestImport(request: ImportRequest) {
        // A picker result or external intent may arrive during a refresh or an open dialog.
        pendingImport = request
        startPendingImport()
    }

    private fun startPendingImport() {
        if (state.busy || state.pickingArchive || installReview != null || state.operationError != null) return
        val request = pendingImport ?: return
        pendingImport = null
        activeImport = request
        dismissRestart()
        runTask {
            var staged: NativeModStore.PreparedImport? = null
            try {
                diagnostics.stage("READ_DOCUMENT")
                withContext(Dispatchers.IO) {
                    staged = imports.fromDocument(request.uri)
                }
                val prepared = checkNotNull(staged)
                if (request.confirm || prepared.replacesExisting || prepared.dlcWarning != null) {
                    diagnostics.complete()
                    review(prepared)
                    staged = null // The dialog now owns these exact extracted bytes.
                } else {
                    commitImport(prepared)
                }
            } catch (failure: FileNotFoundException) {
                reportFailure(failure, R.string.mods_import_unreadable)
            } finally {
                if (installReview == null) activeImport = null
                staged?.let { withContext(NonCancellable + Dispatchers.IO) { it.close() } }
            }
        }
    }

    private suspend fun commitImport(prepared: NativeModStore.PreparedImport) {
        try {
            changeAndReload {
                store.commit(prepared, replace = prepared.replacesExisting)
                diagnostics.stage("REFRESH_LIST")
            }
            state = state.copy(thumbnailRevision = state.thumbnailRevision + 1, installRevision = state.installRevision + 1)
            diagnostics.complete()
        } finally {
            withContext(NonCancellable + Dispatchers.IO) { prepared.close() }
        }
    }

    private fun change(action: () -> Unit) = runTask { changeAndReload(action) }

    private suspend fun changeAndReload(action: () -> Unit) {
        val session = withContext(Dispatchers.IO) {
            action()
            sessions.current()
        }
        setPendingSession(session)
        val updated = withContext(Dispatchers.IO) { store.listByPriority() }
        state = state.copy(mods = updated, loaded = true, message = Notice(R.string.mods_saved))
    }

    private fun runTask(work: suspend () -> Unit) {
        if (state.busy) return
        state = state.copy(busy = true)
        viewModelScope.launch {
            try {
                work()
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: NativeModStore.InvalidModException) {
                val resource = when (failure.reason) {
                    NativeModStore.ModError.NAME_MISMATCH -> R.string.mods_error_name_mismatch
                    NativeModStore.ModError.AMBIGUOUS_NAME -> R.string.mods_error_ambiguous_name
                    NativeModStore.ModError.MISSING_UPDATE -> R.string.mods_error_missing_update
                    NativeModStore.ModError.CHANGED_UPDATE -> R.string.mods_error_changed_update
                    NativeModStore.ModError.DUPLICATE_PATH_OR_SIZE -> R.string.mods_error_duplicate_path_or_size
                    NativeModStore.ModError.CORRUPT_ENTRY -> R.string.mods_error_corrupt_entry
                    NativeModStore.ModError.MISSING_MANIFEST -> R.string.mods_error_missing_manifest
                    NativeModStore.ModError.TOO_MANY_ENTRIES -> R.string.mods_error_too_many_entries
                    NativeModStore.ModError.INVALID_PATH -> R.string.mods_error_invalid_path
                    NativeModStore.ModError.MULTIPLE_MODS -> R.string.mods_error_multiple_mods
                    NativeModStore.ModError.INVALID_NAME -> R.string.mods_error_invalid_name
                    NativeModStore.ModError.LONG_SELECTION -> R.string.mods_error_long_selection
                    NativeModStore.ModError.TEXT_SIZE -> R.string.mods_error_text_size
                    NativeModStore.ModError.TEXT_ENCODING -> R.string.mods_error_text_encoding
                    NativeModStore.ModError.ARCHIVE_SIZE -> R.string.mods_error_archive_size
                    NativeModStore.ModError.ENCRYPTED_ARCHIVE -> R.string.mods_error_encrypted_archive
                    NativeModStore.ModError.UNSUPPORTED_FORMAT -> R.string.mods_error_archive_format
                    NativeModStore.ModError.UNSUPPORTED_ENTRY -> R.string.mods_error_archive_entry
                    NativeModStore.ModError.ARCHIVE_UNAVAILABLE -> R.string.mods_error_archive_unavailable
                }
                reportFailure(failure, resource, *failure.arguments)
            } catch (failure: IOException) {
                reportFailure(failure, R.string.mods_io_error)
            } catch (failure: SecurityException) {
                reportFailure(failure, R.string.mods_access_error)
            } catch (failure: RuntimeException) {
                // Document providers and lazy file streams can report failures
                // outside IOException. Keep the operation on the error path
                // instead of letting a coroutine terminate the activity.
                reportFailure(failure, R.string.mods_io_error)
            } finally {
                state = state.copy(busy = false)
            }
            startPendingImport()
        }
    }
}
