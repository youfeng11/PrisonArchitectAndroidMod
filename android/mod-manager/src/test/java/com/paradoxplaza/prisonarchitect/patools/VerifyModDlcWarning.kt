package com.paradoxplaza.prisonarchitect.patools

import java.nio.file.Files
import java.nio.file.Path

internal object VerifyModDlcWarning {
    @JvmStatic
    fun verify(root: Path) {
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
