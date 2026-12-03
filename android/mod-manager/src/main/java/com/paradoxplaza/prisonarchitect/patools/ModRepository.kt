package com.paradoxplaza.prisonarchitect.patools

import android.net.Uri
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class ModChange(val mods: List<NativeModStore.InstalledMod>, val session: GameSession?)

/** Main-safe entry points for installed mods and the lifetime of extracted imports. */
internal class ModRepository @Inject constructor(
    private val store: NativeModStore,
    private val imports: ModImports,
    private val sessions: GameSessions,
) {
    suspend fun list() = withContext(Dispatchers.IO) { store.listByPriority() }

    suspend fun fromDocument(uri: Uri) = prepare { imports.fromDocument(uri) }
    suspend fun fromWorkshop(id: String) = prepare { imports.fromWorkshop(id) }

    // withContext may be cancelled after extraction succeeds but before delivering its result.
    private suspend fun prepare(extract: () -> NativeModStore.PreparedImport): NativeModStore.PreparedImport {
        var prepared: NativeModStore.PreparedImport? = null
        try {
            return withContext(Dispatchers.IO) { extract().also { prepared = it } }
        } catch (failure: Throwable) {
            prepared?.let { release(it) }
            throw failure
        }
    }

    suspend fun release(prepared: NativeModStore.PreparedImport) =
        withContext(NonCancellable + Dispatchers.IO) { prepared.close() }

    fun discard(prepared: NativeModStore.PreparedImport) {
        CoroutineScope(Dispatchers.IO).launch { prepared.close() }
    }

    suspend fun enable(mod: NativeModStore.InstalledMod, value: Boolean) = change { store.setEnabled(mod, value) }
    suspend fun move(name: String, position: Int) = change { store.moveToPriority(name, position) }
    suspend fun remove(mod: NativeModStore.InstalledMod) = change { store.remove(mod) }
    suspend fun install(prepared: NativeModStore.PreparedImport): ModChange {
        try {
            return change { store.commit(prepared, replace = prepared.replacesExisting) }
        } finally {
            release(prepared)
        }
    }

    private suspend fun change(action: () -> Unit) = withContext(Dispatchers.IO) {
        action()
        ModChange(store.listByPriority(), sessions.current())
    }
}
