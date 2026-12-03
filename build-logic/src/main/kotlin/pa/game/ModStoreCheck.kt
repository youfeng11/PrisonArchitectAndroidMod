package pa.game

import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.tasks.Classpath
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.options.Option
import org.gradle.process.ExecOperations
import java.nio.file.Files
import javax.inject.Inject

abstract class ModStoreCheck : DefaultTask() {
    @get:Classpath abstract val testRuntime: ConfigurableFileCollection
    @get:InputFiles abstract val archives: ConfigurableFileCollection
    @get:Inject abstract val processes: ExecOperations

    @Option(option = "archive", description = "Test a local mod archive; repeat for multiple mods.")
    fun selectArchives(paths: List<String>) = archives.setFrom(paths)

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
                mainClass.set("$testPackage.VerifyGameSession")
                args(files.resolve("game-session").path)
            }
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
