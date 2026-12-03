package com.paradoxplaza.prisonarchitect.patools

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.util.Properties

internal data class RequiredWorkshopMod(val id: String, val name: String)

internal data class WorkshopRequirements(
    val itemId: String,
    val dlc: List<String> = emptyList(),
    val mods: List<RequiredWorkshopMod> = emptyList(),
    val checked: Boolean = true,
) {
    fun save(directory: Path, manifestId: String = "F$itemId") {
        val data = Properties().apply {
            setProperty("item", itemId)
            setProperty("manifest", manifestId)
            setProperty("checked", checked.toString())
            setProperty("dlc", dlc.size.toString())
            setProperty("mods", mods.size.toString())
            dlc.forEachIndexed { i, name -> setProperty("dlc.$i", name) }
            mods.forEachIndexed { i, mod ->
                setProperty("mods.$i.id", mod.id)
                setProperty("mods.$i.name", mod.name)
            }
        }
        val bytes = ByteArrayOutputStream().use { output -> data.store(output, null); output.toByteArray() }
        writeAtomically(directory.resolve(FILE), bytes)
    }

    companion object {
        private const val FILE = ".patools-workshop-requirements"
        fun read(directory: Path, fileId: String): WorkshopRequirements? = try {
            val file = directory.resolve(FILE)
            if (!Files.isRegularFile(file, NOFOLLOW_LINKS) || Files.size(file) > 64 * 1024) null else {
                val data = Properties().apply { Files.newInputStream(file).use { load(it) } }
                val id = data.getProperty("item")
                if (id == null || !id.matches(Regex("[1-9][0-9]{0,19}")) ||
                    data.getProperty("manifest") != fileId) null else WorkshopRequirements(
                    id,
                    (0 until requireNotNull(data.getProperty("dlc")).toInt().also { require(it in 0..data.size) })
                        .map { requireNotNull(data.getProperty("dlc.$it")) },
                    (0 until requireNotNull(data.getProperty("mods")).toInt().also { require(it in 0..data.size) }).map {
                        RequiredWorkshopMod(requireNotNull(data.getProperty("mods.$it.id")),
                            requireNotNull(data.getProperty("mods.$it.name")))
                    },
                    data.getProperty("checked") == "true",
                )
            }
        } catch (_: IOException) { null } catch (_: IllegalArgumentException) { null }
    }
}
