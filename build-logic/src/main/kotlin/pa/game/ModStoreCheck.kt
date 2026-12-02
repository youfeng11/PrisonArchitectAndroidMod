package pa.game

import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.tasks.Classpath
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.TaskAction
import org.gradle.process.ExecOperations
import java.io.File
import java.nio.file.Files
import javax.inject.Inject

internal class ModFixtures(root: File) {
    val standard = listOf("mods_Office_Chair.zip", "mods_Additional_Guard_Sprites.zip", "mods_Additional_Staff_Sprites.zip",
            "mods_2010s_Chinese_style_Prison_Mod.zip", "mods_clearer_needs_icons.zip", "batman-callout.zip",
            "super-grants.zip", "log-export-fix.zip").map { root.resolve("fixtures/mods/$it") }
    val upstream = listOf("PA-CarpentryMod-upstream.zip", "MailRoom-upstream.zip",
            "The-Creative-Grant-Mod-upstream.zip", "prison-architect-auto-staff-replacement-mod-upstream.zip")
            .map { root.resolve("fixtures/mods/$it") }
    val manufactury = root.resolve("fixtures/mods/mods_Manufactury_4_0.zip")
}

abstract class ModStoreCheck : DefaultTask() {
    @get:Classpath abstract val testRuntime: ConfigurableFileCollection
    @get:InputFiles abstract val archives: ConfigurableFileCollection
    @get:Inject abstract val processes: ExecOperations

    @TaskAction fun verify() {
        val testPackage = "com.paradoxplaza.prisonarchitect.patools"
        processes.javaexec {
            classpath(testRuntime)
            mainClass.set("$testPackage.VerifyMaterialDefinitionRepair")
            maxHeapSize = "64m"
        }
        val files = Files.createTempDirectory("pa-mod-store-").toFile()
        try {
            processes.javaexec {
                classpath(testRuntime)
                mainClass.set("$testPackage.VerifyNativeModStore")
                args(files.path)
                args(archives.files.map { it.path })
            }
        } finally {
            files.deleteRecursively()
        }
    }
}
