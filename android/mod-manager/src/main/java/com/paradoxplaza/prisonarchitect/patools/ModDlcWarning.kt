package com.paradoxplaza.prisonarchitect.patools

import java.io.IOException
import java.nio.file.DirectoryIteratorException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path

/** Offline evidence available both in a staged mod and after installation. */
internal data class ModDlcWarning(val declared: List<String>, val signals: List<String>, val workshop: List<String> = emptyList()) {
    companion object {
        private val dlcRelatedFiles = listOf("materials_dlc.txt", "objects_d11_2.png", "prefabs_dlc.txt")
        private val noRequirement = setOf("no", "none", "false", "0", "n/a", "无", "無", "无需", "無需")
        private val tags = Regex("""\[/?(?:b|i|u|h[1-3]|list|\*|url)(?:=[^\]]*)?\]""", RegexOption.IGNORE_CASE)
        private val clauses = Regex("""[\r\n.!。！;；]+|(?<=[?？])|\bbut\b|但是|不过|不過""", RegexOption.IGNORE_CASE)
        private val negative = Regex(
            """\b(?:no|none|not|without|optional(?:ly)?|unnecessary|doesn['’]t|don['’]t|isn['’]t|aren['’]t)\b|""" +
                """无[需须]|無[需須]|[不毋][^，,。；;]{0,4}(?:需要|依[赖賴]|必[须須需]|要求)|可[选選]|非必[需須须要]|不强制|不強制|[:：]\s*[无無]\s*$""",
            RegexOption.IGNORE_CASE,
        )
        private const val DLC = """(?:(?<![A-Za-z0-9_])DLCs?(?![A-Za-z0-9_])|expansion packs?|资料片|資料片|扩展包|擴充包|擴展包)"""
        // Recognize named expansions in an explicit dependency clause even when it omits "DLC".
        private const val PACK = """(?:Island Bound|Going Green|Perfect Storm|Second Chances|Cleared for Transfer|Psych Ward|Future Tech Pack|Jungle Pack)"""
        private val requires = Regex(
            """\b(?:requires?|needs?|depends on|must (?:own|have|install)|only works with|requirements?\s*[:：])\s*""" +
                """(?:(?:the|an?|both|all|available)\s+)*(?:["“‘《]?(?:Prison Architect\s*[-:–]\s*)?$PACK\b|$DLC|(?-i:(?:[A-Z][\w'’-]*\s+){1,5})$DLC)|""" +
                """\brequired\s+$DLC|$DLC\s+(?:(?:is|are)\s+)?(?:required|needed|mandatory)\b|""" +
                """(?:需要|依[赖賴]|要求|必[须須](?:拥有|擁有|安装|安裝)?|必[备備])\s*[^，,。；;]{0,36}?(?:$DLC|$PACK)|""" +
                """$DLC\s*(?:为|為|是)?\s*(?:必需|必[须須]|必[备備])""",
            RegexOption.IGNORE_CASE,
        )

        /** RequiredDLC is an optional manager convention; Workshop metadata is not in the ZIP. */
        fun detect(modDirectory: Path, manifest: Map<String, String>): ModDlcWarning? {
            val field = manifest["RequiredDLC"].orEmpty().trim()
            val declared = if (field.isNotEmpty()) {
                field.split(',', '，', ';', '；', '、').map(String::trim)
                    .filter { it.isNotEmpty() && it.lowercase() !in noRequirement && !negative.containsMatchIn(it) }
                    .map { if (it.lowercase() in setOf("true", "yes", "1")) "DLC" else it }.distinct()
            } else {
                clauses.splitToSequence(tags.replace(manifest["Description"].orEmpty(), " "))
                    .map(String::trim)
                    .filterNot { it.endsWith('?') || it.endsWith('？') || negative.containsMatchIn(it) }
                    .mapNotNull { clause ->
                        val match = requires.find(clause) ?: return@mapNotNull null
                        // Keep the author's wording and DLC names without rendering a whole Workshop description.
                        val start = maxOf(0, match.range.first - 36)
                        clause.substring(start, minOf(clause.length, start + 180)).trim()
                    }.distinct().take(8).toList()
            }
            val signals = dlcRelatedPaths(modDirectory)
            val workshop = WorkshopRequirements.read(modDirectory, manifest["FileID"].orEmpty())?.dlc.orEmpty()
            return if (declared.isEmpty() && signals.isEmpty() && workshop.isEmpty()) null
                else ModDlcWarning(declared, signals, workshop)
        }

        private fun dlcRelatedPaths(modDirectory: Path): List<String> {
            // Imported roots are normalized to data/. Manually installed mods can use other casing.
            try {
                val exact = modDirectory.resolve("data")
                val data = if (Files.isDirectory(exact, NOFOLLOW_LINKS)) exact else {
                    Files.newDirectoryStream(modDirectory).use { entries ->
                        entries.firstOrNull {
                            it.fileName.toString().equals("data", ignoreCase = true) && Files.isDirectory(it, NOFOLLOW_LINKS)
                        }
                    } ?: return emptyList()
                }
                val matches = Files.newDirectoryStream(data).use { entries ->
                    entries.mapNotNullTo(mutableSetOf()) { file ->
                        val name = file.fileName.toString().lowercase()
                        name.takeIf { it in dlcRelatedFiles && Files.isRegularFile(file, NOFOLLOW_LINKS) }
                    }
                }
                return dlcRelatedFiles.filter { it in matches }.map { "data/$it" }
            } catch (_: IOException) {
                return emptyList()
            } catch (_: DirectoryIteratorException) {
                return emptyList()
            } catch (_: SecurityException) {
                return emptyList()
            }
        }
    }
}
