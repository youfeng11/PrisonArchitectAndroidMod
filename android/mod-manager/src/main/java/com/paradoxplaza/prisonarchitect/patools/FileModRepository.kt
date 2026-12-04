package com.paradoxplaza.prisonarchitect.patools

import android.net.Uri
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class FileModRepository @Inject constructor(
    private val store: NativeModStore,
    private val imports: ModImports,
    private val sessions: GameSessions,
    private val diagnostics: ModImportDiagnostics,
    @param:IoDispatcher private val io: CoroutineDispatcher,
    @param:ApplicationScope private val cleanup: CoroutineScope,
) : ModRepository {
    private class StoredImport(val contents: NativeModStore.PreparedImport) : PreparedModImport {
        override val name get() = contents.name
        override val dlcWarning get() = contents.dlcWarning
        override val replacesExisting get() = contents.replacesExisting
        override val requirements get() = contents.requirements
    }

    override suspend fun list() = withContext(io) { store.listByPriority() }

    override suspend fun fromDocument(uri: Uri) = prepare {
        diagnostics.stage("READ_DOCUMENT")
        imports.fromDocument(uri)
    }

    override suspend fun fromWorkshop(id: String) = prepare { imports.fromWorkshop(id) }

    // Cancellation can occur after extraction but before withContext delivers its result.
    private suspend fun prepare(extract: () -> NativeModStore.PreparedImport): PreparedModImport {
        var prepared: PreparedModImport? = null
        try {
            return withContext(io) {
                StoredImport(extract()).also {
                    prepared = it
                    diagnostics.complete()
                }
            }
        } catch (failure: Throwable) {
            prepared?.let { release(it) }
            throw failure
        }
    }

    override suspend fun release(prepared: PreparedModImport) =
        withContext(NonCancellable + io) { (prepared as StoredImport).contents.close() }

    override fun discard(prepared: PreparedModImport) {
        cleanup.launch { release(prepared) }
    }

    override suspend fun enable(mod: InstalledMod, value: Boolean) = change { store.setEnabled(mod, value) }
    override suspend fun move(name: String, position: Int) = change { store.moveToPriority(name, position) }
    override suspend fun remove(mod: InstalledMod) = change { store.remove(mod) }

    override suspend fun install(prepared: PreparedModImport): ModChange {
        try {
            return change { store.commit((prepared as StoredImport).contents, replace = prepared.replacesExisting) }
                .also { diagnostics.complete() }
        } finally {
            release(prepared)
        }
    }

    private suspend fun change(action: () -> Unit) = withContext(io) {
        action()
        ModChange(store.listByPriority(), sessions.current())
    }
}
