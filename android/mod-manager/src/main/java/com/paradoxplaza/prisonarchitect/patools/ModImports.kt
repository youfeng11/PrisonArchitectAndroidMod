package com.paradoxplaza.prisonarchitect.patools

import android.content.Context
import android.net.Uri
import com.paradoxplaza.prisonarchitect.patools.workshop.SteamWorkshop
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.FileNotFoundException
import javax.inject.Inject

internal class ModImports @Inject constructor(
    @ApplicationContext private val context: Context,
    private val store: NativeModStore,
) {
    fun fromDocument(uri: Uri): NativeModStore.PreparedImport {
        val stream = context.contentResolver.openInputStream(uri) ?: throw FileNotFoundException()
        return stream.use { store.prepare(it) }
    }

    fun fromWorkshop(id: String): NativeModStore.PreparedImport =
        SteamWorkshop.download(id) { archive, cover, requirements -> store.prepare(archive, cover, requirements) }
}
