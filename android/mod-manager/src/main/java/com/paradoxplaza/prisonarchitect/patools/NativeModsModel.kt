package com.paradoxplaza.prisonarchitect.patools

import android.app.ActivityManager
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.Process
import android.os.SystemClock
import android.util.Log
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.io.FileNotFoundException
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class NativeModsModel(private val context: Context) : ViewModel() {
    class Notice(@StringRes val resource: Int, vararg arguments: String) {
        val args = arguments
    }
    class OperationError(val notice: Notice, val details: String, val workshopId: String? = null)
    private data class ImportRequest(val uri: Uri, val confirm: Boolean)

    private val diagnostics = ModImportDiagnostics(context)
    private val store = NativeModStore(context.filesDir.toPath(), diagnostics::stage)
    private var pendingImport: ImportRequest? = null
    private var activeImport: ImportRequest? = null
    // A recreated process must obtain fresh consent, even for a file picker URI.
    val archiveToRestore: Uri? get() = activeImport?.uri ?: pendingImport?.uri
    private var hasResumed = false
    var mods by mutableStateOf<List<NativeModStore.InstalledMod>>(emptyList())
        private set
    var busy by mutableStateOf(false)
        private set
    var refreshing by mutableStateOf(false)
        private set
    var pickingArchive by mutableStateOf(false)
        private set
    var installReview by mutableStateOf<NativeModStore.PreparedImport?>(null)
        private set
    var loaded by mutableStateOf(false)
        private set
    var message by mutableStateOf<Notice?>(null)
        private set
    var operationError by mutableStateOf<OperationError?>(null)
        private set
    // Only the manager process uses these preferences. A new game session
    // loads the current mods even if the previous manager process was killed.
    private val restartPrefs = context.getSharedPreferences("mod-restart", Context.MODE_PRIVATE)
    private var pendingSessionKey by mutableStateOf(restartPrefs.getString("session", null))
    val needsRestart: Boolean get() = pendingSessionKey != null
    var restartRequest by mutableStateOf<GameSession?>(null)
        private set
    var thumbnailRevision by mutableStateOf(0)
        private set

    init { reload(showConfirmation = false) }

    fun onResume() {
        if (pendingSession() != restartRequest) dismissRestart()
        if (hasResumed) refresh(showConfirmation = false)
        hasResumed = true
    }

    fun refresh(showConfirmation: Boolean = true) {
        if (busy || pickingArchive || installReview != null) return
        reload(showConfirmation)
    }

    private fun reload(showConfirmation: Boolean) = runTask {
        refreshing = loaded
        try {
            if (!loaded) {
                val previous = withContext(Dispatchers.IO) { diagnostics.previousFailure() }
                if (previous != null) operationError = OperationError(Notice(previous.reason), previous.details)
            }
            mods = withContext(Dispatchers.IO) { store.listByPriority() }
            loaded = true
            thumbnailRevision++
            if (showConfirmation) message = Notice(R.string.mods_refreshed)
        } finally {
            refreshing = false
        }
    }

    fun restorePicker(state: Bundle) {
        if (state.getBoolean("pickingArchive")) startPicker()
    }

    fun startPicker() {
        pickingArchive = true
    }

    fun onArchivePicked(uri: Uri?) {
        pickingArchive = false
        if (uri == null) startPendingImport() else requestImport(ImportRequest(uri, confirm = false))
    }

    fun offerExternalArchive(uri: Uri) = requestImport(ImportRequest(uri, confirm = true))

    fun downloadWorkshop(id: String) = runTask {
        var staged: NativeModStore.PreparedImport? = null
        try {
            withContext(Dispatchers.IO) {
                SteamWorkshop.download(id) { archive, cover -> staged = store.prepare(archive, cover) }
            }
            diagnostics.complete()
            installReview = checkNotNull(staged)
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
            staged?.let { withContext(NonCancellable + Dispatchers.IO) { it.close() } }
        }
    }

    fun dismissInstall() = runTask {
        val prepared = installReview ?: return@runTask
        installReview = null
        activeImport = null
        withContext(NonCancellable + Dispatchers.IO) { prepared.close() }
    }

    fun confirmInstall() = runTask {
        val prepared = installReview ?: return@runTask
        installReview = null
        activeImport = null
        commitImport(prepared)
    }

    override fun onCleared() {
        installReview?.let { prepared -> CoroutineScope(Dispatchers.IO).launch { prepared.close() } }
        super.onCleared()
    }

    fun enable(mod: NativeModStore.InstalledMod, value: Boolean) = change { store.setEnabled(mod, value) }

    fun move(mod: NativeModStore.InstalledMod, targetIndex: Int) {
        if (busy || !loaded || pickingArchive || installReview != null) return
        val previous = mods
        val from = previous.indexOfFirst { it.directory == mod.directory && it.enabled }
        val enabledCount = previous.count { it.enabled }
        if (from < 0 || targetIndex !in 0 until enabledCount || from == targetIndex) return

        mods = previous.toMutableList().apply { add(targetIndex, removeAt(from)) }
        runTask {
            try {
                changeAndReload { store.moveToPriority(mod.name, targetIndex) }
            } catch (failure: Exception) {
                mods = previous
                throw failure
            }
        }
    }

    fun remove(mod: NativeModStore.InstalledMod) = change { store.remove(mod) }

    private fun setPendingSession(session: GameSession?) {
        val key = session?.key
        if (pendingSessionKey == key) return
        pendingSessionKey = key
        restartPrefs.edit().putString("session", key).apply()
    }

    private fun pendingSession(): GameSession? {
        val key = pendingSessionKey ?: return null
        val current = GameSessionTracker.current(context)
        if (current?.pendingFor(key) == true) return current
        setPendingSession(null)
        return null
    }

    fun play(openGame: () -> Unit) {
        restartRequest = pendingSession()
        if (restartRequest == null) openGame()
    }

    fun dismissRestart() {
        restartRequest = null
    }

    fun restart(openGame: () -> Unit) = runTask {
        val confirmed = restartRequest ?: return@runTask
        dismissRestart()
        if (confirmed == pendingSession()) {
            Process.killProcess(confirmed.pid)
            val manager = context.getSystemService(ActivityManager::class.java)
            fun stillRunning() = manager.runningAppProcesses.orEmpty().any {
                it.uid == Process.myUid() && it.processName == context.packageName && it.pid == confirmed.pid
            }
            val deadline = SystemClock.elapsedRealtime() + 2_500
            while (stillRunning() && SystemClock.elapsedRealtime() < deadline) delay(50)
            if (stillRunning()) {
                error(R.string.mods_game_still_running)
                return@runTask
            }
        }
        setPendingSession(null)
        message = null
        openGame()
    }

    fun error(@StringRes resource: Int, vararg arguments: String) {
        operationError = OperationError(Notice(resource, *arguments), "")
    }

    fun dismissError() {
        operationError = null
        startPendingImport()
    }

    fun retryWorkshop() {
        val id = operationError?.workshopId ?: return
        if (busy) return
        operationError = null
        downloadWorkshop(id)
    }

    private fun reportFailure(failure: Throwable, @StringRes resource: Int, vararg arguments: String, workshopId: String? = null) {
        Log.e("PAToolsMods", "Mod operation failed", failure)
        operationError = OperationError(Notice(resource, *arguments), diagnostics.describe(failure), workshopId)
        diagnostics.complete()
    }

    fun dismissMessage(notice: Notice) {
        if (message === notice) message = null
    }

    private fun requestImport(request: ImportRequest) {
        // A picker result or external intent may arrive during a refresh or an open dialog.
        pendingImport = request
        startPendingImport()
    }

    private fun startPendingImport() {
        if (busy || pickingArchive || installReview != null || operationError != null) return
        val request = pendingImport ?: return
        pendingImport = null
        activeImport = request
        dismissRestart()
        runTask {
            var staged: NativeModStore.PreparedImport? = null
            try {
                diagnostics.stage("READ_DOCUMENT")
                withContext(Dispatchers.IO) {
                    val stream = context.contentResolver.openInputStream(request.uri) ?: throw FileNotFoundException()
                    stream.use { staged = store.prepare(it) }
                }
                val prepared = checkNotNull(staged)
                if (request.confirm || prepared.replacesExisting || prepared.dlcWarning != null) {
                    diagnostics.complete()
                    installReview = prepared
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
            thumbnailRevision++
            diagnostics.complete()
        } finally {
            withContext(NonCancellable + Dispatchers.IO) { prepared.close() }
        }
    }

    private fun change(action: () -> Unit) = runTask { changeAndReload(action) }

    private suspend fun changeAndReload(action: () -> Unit) {
        val session = withContext(Dispatchers.IO) {
            action()
            GameSessionTracker.current(context)
        }
        setPendingSession(session)
        mods = withContext(Dispatchers.IO) { store.listByPriority() }
        loaded = true
        message = Notice(R.string.mods_saved)
    }

    private fun runTask(work: suspend () -> Unit) {
        if (busy) return
        busy = true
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
                busy = false
            }
            startPendingImport()
        }
    }
}
