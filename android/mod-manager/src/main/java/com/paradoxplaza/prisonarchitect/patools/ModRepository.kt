package com.paradoxplaza.prisonarchitect.patools

import android.net.Uri

/** Main-safe operations for installed mods and extracted imports. */
internal interface ModRepository {
    suspend fun list(): List<InstalledMod>
    suspend fun fromDocument(uri: Uri): PreparedModImport
    suspend fun fromWorkshop(id: String): PreparedModImport
    suspend fun release(prepared: PreparedModImport)
    fun discard(prepared: PreparedModImport)
    suspend fun enable(mod: InstalledMod, value: Boolean): ModChange
    suspend fun move(name: String, position: Int): ModChange
    suspend fun remove(mod: InstalledMod): ModChange
    suspend fun install(prepared: PreparedModImport): ModChange
}
