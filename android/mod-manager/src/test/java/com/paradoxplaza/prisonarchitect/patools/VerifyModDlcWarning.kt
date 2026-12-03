package com.paradoxplaza.prisonarchitect.patools

import java.nio.file.Files
import java.nio.file.Path
import com.paradoxplaza.prisonarchitect.patools.workshop.WorkshopPage

internal object VerifyModDlcWarning {
    @JvmStatic
    fun verify(root: Path) {
        val page = WorkshopPage.parse("123", """
            <div class="apphub_AppName">Prison Architect</div>
            <div class="workshopItemTitle">Dependency Test</div>
            <p>This description mentions Going Green but declares no requirement here.</p>
            <div class="requiredDLCContainer">
                <span class="requiredDLCName"><a href="https://store.steampowered.com/app/1493470">Going Green</a></span>
            </div>
            <div id="RequiredItems">
                <a href="https://steamcommunity.com/workshop/filedetails/?id=456">
                    <div class="requiredItem">Fixes &amp; Qol</div>
                </a>
            </div>
        """.trimIndent())
        check(page.requirements.dlc == listOf("Going Green"))
        check(page.requirements.mods == listOf(RequiredWorkshopMod("456", "Fixes & Qol")))
        val cached = Files.createDirectory(root.resolve("workshop-requirements"))
        page.requirements.save(cached)
        check(WorkshopRequirements.read(cached, "F123") == page.requirements)
        check(WorkshopRequirements.read(cached, "F999") == null)
        val warning = ModDlcWarning.detect(cached, mapOf("FileID" to "F123"))
        check(warning?.workshop == listOf("Going Green") && warning.declared.isEmpty())
        WorkshopRequirements("123", checked = false).save(cached)
        check(WorkshopRequirements.read(cached, "F123")?.checked == false)
        check(ModDlcWarning.detect(cached, mapOf("FileID" to "F123")) == null)

        val mod = Files.createDirectory(root.resolve("dlc-evidence"))
        fun warn(vararg fields: Pair<String, String>) = ModDlcWarning.detect(mod, mapOf(*fields))

        check(warn("Name" to "DLC compatibility patch") == null)
        val explicit = warn("RequiredDLC" to "Going Green; Island Bound")
        check(explicit?.declared == listOf("Going Green", "Island Bound"))
        check(warn("RequiredDLC" to "None") == null)
        check(warn("RequiredDLC" to "false") == null)
        for (description in listOf("Requires the Going Green DLC.", "This mod requires Island Bound.",
                "[b]Required DLC:[/b] Gangs", "This DLC is required.", "需要《绿色环保》DLC 才能使用。")) {
            check(warn("Description" to description)?.declared?.isNotEmpty() == true) { description }
        }
        for (description in listOf("Does not require any DLC.", "Required DLC: none", "Required DLC: 无", "Need DLC? No.", "No DLC required.",
                "Compatible with Going Green DLC.", "Requires power and supports the Going Green DLC.",
                "Going Green DLC is optional.", "本模组不需要任何 DLC。", "支持 DLC。", "需要电力，但 DLC 可选。")) {
            check(warn("Description" to description) == null) { description }
        }

        val data = Files.createDirectory(mod.resolve("Data"))
        Files.createFile(data.resolve("d11.txt"))
        check(warn() == null)
        Files.createFile(data.resolve("Materials_DLC.TXT"))
        val inferred = checkNotNull(warn())
        check(inferred.declared.isEmpty() && inferred.signals == listOf("data/materials_dlc.txt"))
        Files.delete(data.resolve("Materials_DLC.TXT"))
        Files.createFile(data.resolve("objects_d11_2.png"))
        val both = checkNotNull(warn("RequiredDLC" to "Perfect Storm"))
        check(both.declared == listOf("Perfect Storm") && both.signals == listOf("data/objects_d11_2.png"))
    }
}
