package pa.game

import java.io.File

internal class ModFixtures(root: File) {
    private val directory = root.resolve("fixtures/mods")

    val officeChair = directory.resolve("mods_Office_Chair.zip")
    val guardSprites = directory.resolve("mods_Additional_Guard_Sprites.zip")
    val staffSprites = directory.resolve("mods_Additional_Staff_Sprites.zip")
    val chineseStyle = directory.resolve("mods_2010s_Chinese_style_Prison_Mod.zip")
    val clearerNeeds = directory.resolve("mods_clearer_needs_icons.zip")
    val logExport = directory.resolve("log-export-fix.zip")
    val laborers = directory.resolve("劳动者mod.zip")
    val manufactury = directory.resolve("mods_Manufactury_4_0.zip")
    val carpentry = directory.resolve("PA-CarpentryMod-upstream.zip")
    val mailroom = directory.resolve("MailRoom-upstream.zip")
    val creativeGrants = directory.resolve("The-Creative-Grant-Mod-upstream.zip")

    val standard = listOf(
        officeChair, guardSprites, staffSprites, chineseStyle, clearerNeeds,
        directory.resolve("batman-callout.zip"), directory.resolve("super-grants.zip"), logExport,
    )
    val upstream = listOf(
        carpentry, mailroom, creativeGrants,
        directory.resolve("prison-architect-auto-staff-replacement-mod-upstream.zip"),
    )
}
