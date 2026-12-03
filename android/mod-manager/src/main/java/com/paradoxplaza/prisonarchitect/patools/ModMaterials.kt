package com.paradoxplaza.prisonarchitect.patools

import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path

internal object ModMaterials {
    private const val MAX_MATERIALS = 8L * 1024 * 1024

    private fun materialsStamp(path: Path?): String =
        if (path == null || !Files.isRegularFile(path, NOFOLLOW_LINKS)) "-" else
            "${Files.size(path)}:${Files.getLastModifiedTime(path, NOFOLLOW_LINKS)}"

    fun prepare(mod: Path, freshImport: Boolean = false) {
        try {
            val data = child(mod, "data") ?: return
            val materials = child(data, "materials.txt") ?: data.resolve("materials.txt")
            val overlay = child(data, "materials_dlc.txt")
            if (Files.notExists(materials, NOFOLLOW_LINKS) && overlay == null) return
            val marker = mod.resolve(".patools-materials-v1")
            fun stamp() = "${materialsStamp(materials)}|${materialsStamp(overlay)}"
            if (!freshImport && Files.isRegularFile(marker, NOFOLLOW_LINKS) && Files.size(marker) < 256 &&
                readSmallText(marker, 256) == stamp()) return
            val source = if (Files.notExists(materials, NOFOLLOW_LINKS)) byteArrayOf() else {
                if (!Files.isRegularFile(materials, NOFOLLOW_LINKS) || Files.size(materials) > MAX_MATERIALS) return
                Files.readAllBytes(materials)
            }
            val repaired = MaterialDefinitionRepair.repairNestedSprites(source)
            if (repaired != null) writeAtomically(materials, repaired)
            if (overlay != null && Files.isRegularFile(overlay, NOFOLLOW_LINKS) && Files.size(overlay) in 1..MAX_MATERIALS) {
                val desktop = Files.readAllBytes(overlay)
                if (!source.contentEquals(desktop)) {
                    val merged = MobileCallouts.merge(repaired ?: source, desktop)
                    if (merged != null && merged.size <= MAX_MATERIALS) writeAtomically(materials, merged)
                }
            }
            writeAtomically(marker, stamp().toByteArray())
        } catch (_: IOException) {
            // The original material file stays in place on a failed read or write.
        } catch (_: RuntimeException) {
            // Skip definitions the repair cannot safely interpret.
        }
    }

    private fun child(directory: Path, name: String): Path? {
        if (!Files.isDirectory(directory, NOFOLLOW_LINKS)) return null
        return Files.list(directory).use { entries ->
            entries.filter { it.fileName.toString().equals(name, ignoreCase = true) }.findFirst().orElse(null)
        }
    }
}
