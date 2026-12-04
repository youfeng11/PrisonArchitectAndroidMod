package com.paradoxplaza.prisonarchitect.patools

import java.nio.file.Path

/** A storage snapshot. Constructing it never reads the filesystem. */
internal class InstalledMod @JvmOverloads constructor(
    @JvmField val directory: Path,
    manifest: Map<String, String>,
    @JvmField val loadPosition: Int,
    @JvmField val dlcWarning: ModDlcWarning? = null,
    val requirements: WorkshopRequirements? = null,
) {
    @JvmField val name = manifest.getValue("Name")
    @JvmField val enabled = loadPosition >= 0
    @JvmField val author = manifest["Author"].orEmpty()
    @JvmField val version = manifest["Version"].orEmpty()
    @JvmField val date = manifest["Date"].orEmpty()
    @JvmField val description = manifest["Description"].orEmpty()
    val workshopId = requirements?.itemId ?: manifest["FileID"].orEmpty().removePrefix("F")
        .takeIf { it.matches(Regex("[1-9][0-9]{0,19}")) }
}

/** Opaque import handle. Only its repository may commit or release the extracted files. */
internal interface PreparedModImport {
    val name: String
    val dlcWarning: ModDlcWarning?
    val replacesExisting: Boolean
    val requirements: WorkshopRequirements?
}

internal data class ModChange(val mods: List<InstalledMod>, val session: GameSession?)
