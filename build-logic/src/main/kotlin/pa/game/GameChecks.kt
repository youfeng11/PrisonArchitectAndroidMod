package pa.game

import java.io.File
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.zip.ZipFile

internal class GameChecks(private val root: File, sdk: File, private val python: String) {
    private val tools = Toolchain(root, sdk)
    fun run(apk: File, obb: File, mode: String, projectVersion: String, log: (String) -> Unit) {
        require(mode in listOf("smoke", "full"))
        root.resolve("build").mkdirs()
        ZipFile(apk).use { require(it.getEntry(OBB_ASSET) != null) { "APK is missing the bundled OBB" } }
        val samples = ModFixtures(root)
        require(obb.isFile) { "Missing OBB $obb" }
        if (mode == "full") {
            (samples.standard + listOf(samples.laborers, samples.manufactury)).forEach {
                require(it.isFile) { "Missing regression fixture $it" }
            }
            samples.upstream.forEach { require(it.isFile) { "Missing upstream fixture $it; see fixtures/mods/README.md" } }
            require(root.resolve("fixtures/native/native-regions.tsv").isFile) { "Run generateNativeRegions first" }
        }
        val checks = linkedMapOf("APK signature" to listOf(tools.android("apksigner", true).path, "verify", apk.path))
        fun add(name: String, script: String, vararg args: String) {
            checks[name] = listOf(python, root.resolve("game/checks/$script").path) + args
        }
        val scan = mutableListOf(apk.path)
        if (mode == "smoke") scan += "--no-mod-fixtures" else scan += listOf("--obb", obb.path)
        add("Native mod loading", "verify_native_mod_scan.py", *scan.toTypedArray())
        add("Native Lua job API", "verify_native_mod_lua.py", apk.path)
        add("Program list gestures", "verify_native_program_scroll.py", apk.path)
        val researchMods = if (mode == "full") listOf(samples.manufactury.path, samples.mailroom.path, samples.creativeGrants.path) else emptyList()
        add("Desktop research and tablet controls", "verify_desktop_research.py", apk.path, obb.path, *researchMods.toTypedArray())
        add("Bundled resources and startup", "verify_offline_game.py", apk.path, obb.path, tools.android("aapt").path,
            "--project-version", projectVersion)
        add("Mod texture color quality", "verify_native_quantization.py", apk.path)
        if (mode == "full") {
            add("Office Chair atlas", "verify_native_mod_atlas.py", apk.path, obb.path, samples.officeChair.path)
            add("Guard and staff atlases", "verify_native_mod_atlas.py", apk.path, obb.path, samples.guardSprites.path, samples.staffSprites.path)
            add("Chinese style atlas", "verify_native_mod_atlas.py", apk.path, obb.path, samples.chineseStyle.path)
            add("Sheets and complaint icons", "verify_native_mod_atlas.py", apk.path, obb.path,
                samples.chineseStyle.path, "--full-sheets", "--complaints", samples.clearerNeeds.path)
            add("Sprite replacements and previews", "verify_native_sprite_replacements.py", apk.path)
            add("Production and providers", "verify_native_production.py", apk.path, obb.path, samples.logExport.path)
            add("Custom staff behavior", "verify_native_default_staff.py", apk.path, samples.laborers.path)
            add("Custom staff atlas", "verify_native_mod_atlas.py", apk.path, obb.path, samples.laborers.path)
            add("Manufactury atlas", "verify_native_mod_atlas.py", apk.path, obb.path, samples.manufactury.path)
            add("Upstream mod atlases", "verify_native_mod_atlas.py", apk.path, obb.path,
                samples.carpentry.path, samples.mailroom.path, samples.creativeGrants.path)
        }
        val executor = Executors.newFixedThreadPool(4)
        try {
            val results = executor.invokeAll(checks.map { (name, command) -> Callable {
                name to runCatching { tools.run(command) }
            } })
            val failed = mutableListOf<String>()
            for (future in results) {
                val (name, result) = future.get()
                log("[${if (result.isSuccess) "PASS" else "FAIL"}] $name")
                log(result.getOrElse { failed += name; it.message ?: it.toString() })
            }
            check(failed.isEmpty()) { "Failed checks: ${failed.joinToString()}" }
            log("Passed ${checks.size} checks for $apk")
        } finally { executor.shutdownNow() }
    }
}
