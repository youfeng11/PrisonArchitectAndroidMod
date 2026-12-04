package com.paradoxplaza.prisonarchitect.patools

import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

@HiltViewModel
internal class NativeModsViewModel @Inject constructor(
    private val sessions: GameSessions,
    private val repository: ModRepository,
    private val errors: ModOperationErrors,
) : ViewModel() {
    private data class ImportRequest(val uri: Uri, val confirm: Boolean)

    private var pendingImport: ImportRequest? = null
    private var activeImport: ImportRequest? = null
    // A recreated process must obtain fresh consent, even for a file picker URI.
    val archiveToRestore: Uri? get() = activeImport?.uri ?: pendingImport?.uri
    private var hasResumed = false
    private val mutableState = MutableStateFlow(NativeModsUiState(
        needsRestart = sessions.hasPendingChanges,
        homeRequest = System.nanoTime(),
    ))
    val uiState = mutableState.asStateFlow()
    private var state: NativeModsUiState
        get() = mutableState.value
        set(value) { mutableState.value = value }

    private val launchRequests = Channel<Unit>(Channel.CONFLATED)
    val launches = launchRequests.receiveAsFlow()
    private var installReview: PreparedModImport? = null
    private var restartRequest: GameSession? = null

    init { reload(showConfirmation = false) }

    fun openHome() {
        state = state.copy(homeRequest = System.nanoTime())
    }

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
                val previous = errors.previousFailure()
                if (previous != null) state = state.copy(operationError = previous)
            }
            val updated = repository.list()
            state = state.copy(mods = updated, loaded = true, thumbnailRevision = state.thumbnailRevision + 1)
            if (showConfirmation) state = state.copy(message = ModNotice(R.string.mods_refreshed))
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

    fun downloadWorkshop(id: String) = runTask(workshopId = id) {
        state = state.copy(downloading = id)
        var staged: PreparedModImport? = null
        try {
            staged = repository.fromWorkshop(id)
            review(checkNotNull(staged))
            staged = null
        } finally {
            state = state.copy(downloading = null)
            staged?.let { repository.release(it) }
        }
    }

    private fun review(prepared: PreparedModImport) {
        installReview = prepared
        state = state.copy(review = InstallReview(prepared.name, prepared.dlcWarning, prepared.replacesExisting, prepared.requirements))
    }

    fun dismissInstall() = runTask {
        val prepared = installReview ?: return@runTask
        installReview = null
        state = state.copy(review = null)
        activeImport = null
        repository.release(prepared)
    }

    fun confirmInstall() = runTask {
        val prepared = installReview ?: return@runTask
        installReview = null
        state = state.copy(review = null)
        activeImport = null
        commitImport(prepared)
    }

    override fun onCleared() {
        installReview?.let(repository::discard)
        super.onCleared()
    }

    fun enable(mod: InstalledMod, value: Boolean) = change { repository.enable(mod, value) }

    fun move(mod: InstalledMod, targetIndex: Int) {
        if (state.busy || !state.loaded || state.pickingArchive || installReview != null) return
        val previous = state.mods
        val from = previous.indexOfFirst { it.directory == mod.directory && it.enabled }
        val enabledCount = previous.count { it.enabled }
        if (from < 0 || targetIndex !in 0 until enabledCount || from == targetIndex) return

        state = state.copy(mods = previous.toMutableList().apply { add(targetIndex, removeAt(from)) })
        runTask {
            try {
                changeAndReload { repository.move(mod.name, targetIndex) }
            } catch (failure: Exception) {
                state = state.copy(mods = previous)
                throw failure
            }
        }
    }

    fun remove(mod: InstalledMod) = change { repository.remove(mod) }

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
        state = state.copy(operationError = ModOperationError(ModNotice(resource, *arguments), ""))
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

    fun dismissMessage(notice: ModNotice) {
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
            var staged: PreparedModImport? = null
            try {
                staged = repository.fromDocument(request.uri)
                val prepared = checkNotNull(staged)
                if (request.confirm || prepared.replacesExisting || prepared.dlcWarning != null) {
                    review(prepared)
                    staged = null // The dialog now owns these exact extracted bytes.
                } else {
                    commitImport(prepared)
                }
            } finally {
                if (installReview == null) activeImport = null
                staged?.let { repository.release(it) }
            }
        }
    }

    private suspend fun commitImport(prepared: PreparedModImport) {
        changeAndReload { repository.install(prepared) }
        state = state.copy(thumbnailRevision = state.thumbnailRevision + 1, installRevision = state.installRevision + 1)
    }

    private fun change(action: suspend () -> ModChange) = runTask { changeAndReload(action) }

    private suspend fun changeAndReload(action: suspend () -> ModChange) {
        val changed = action()
        setPendingSession(changed.session)
        state = state.copy(mods = changed.mods, loaded = true, message = ModNotice(R.string.mods_saved))
    }

    private fun runTask(workshopId: String? = null, work: suspend () -> Unit) {
        if (state.busy) return
        state = state.copy(busy = true)
        viewModelScope.launch {
            try {
                work()
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: Exception) {
                state = state.copy(operationError = errors.report(failure, workshopId))
            } finally {
                state = state.copy(busy = false)
            }
            startPendingImport()
        }
    }
}
