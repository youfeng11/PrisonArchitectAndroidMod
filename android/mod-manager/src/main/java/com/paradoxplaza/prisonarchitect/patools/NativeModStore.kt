package com.paradoxplaza.prisonarchitect.patools

import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.UncheckedIOException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.attribute.FileTime
import java.security.MessageDigest
import java.util.function.Consumer
import java.util.zip.CRC32

internal class NativeModStore @JvmOverloads constructor(
    private val files: Path,
    private val progress: Consumer<String> = Consumer {},
) {
    private val mods = files.resolve("mods")
    private val selection = files.resolve("patools-active-mods.txt")
    private val backups = files.resolve("patools-mod-backups")

    class InstalledMod @JvmOverloads constructor(
        @JvmField val directory: Path,
        manifest: Map<String, String>,
        @JvmField val loadPosition: Int,
        @JvmField val dlcWarning: ModDlcWarning? = null,
    ) {
        @JvmField val name = manifest.getValue("Name")
        @JvmField val enabled = loadPosition >= 0
        @JvmField val author = manifest["Author"].orEmpty()
        @JvmField val version = manifest["Version"].orEmpty()
        @JvmField val date = manifest["Date"].orEmpty()
        @JvmField val description = manifest["Description"].orEmpty()
    }

    @Throws(IOException::class)
    fun list(): List<InstalledMod> {
        cleanAbandonedImportsOnFirstUse()
        recoverUpdates()
        repairInstalledMaterials()
        if (!Files.isDirectory(mods, NOFOLLOW_LINKS)) return emptyList()
        val enabled = enabledNames().toList()
        val result = mutableListOf<InstalledMod>()
        forEachInstalledManifest { directory, metadata ->
            result += InstalledMod(directory, metadata, enabled.indexOf(metadata.getValue("Name")),
                ModDlcWarning.detect(directory, metadata))
        }
        result.sortWith(compareBy<InstalledMod> { if (it.enabled) it.loadPosition else Int.MAX_VALUE }
            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name })
        return result
    }

    private inline fun forEachInstalledManifest(visit: (Path, Map<String, String>) -> Unit) {
        if (!Files.isDirectory(mods, NOFOLLOW_LINKS)) return
        Files.list(mods).use { entries ->
            for (directory in entries.sorted().iterator()) {
                val manifest = directory.resolve(MANIFEST)
                if (!Files.isDirectory(directory, NOFOLLOW_LINKS) ||
                    !Files.isRegularFile(manifest, NOFOLLOW_LINKS)
                ) continue
                val metadata = try {
                    manifestMetadata(readSmallText(manifest, 64 * 1024))
                } catch (_: InvalidModException) {
                    continue // Ignore manually installed directories with invalid manifests.
                }
                visit(directory, metadata)
            }
        }
    }

    // The store replaces whole directories. A snapshot distinguishes a newer
    // installation even when it occupies the same path and uses the same name.
    internal data class InstallTarget(val directory: Path, val fileKey: Any?, val created: FileTime)

    private fun installedTarget(name: String): InstallTarget? {
        recoverUpdates()
        var match: Path? = null
        forEachInstalledManifest { directory, metadata ->
            if (metadata["Name"] == name) {
                if (match != null) throw InvalidModException(ModError.AMBIGUOUS_NAME)
                match = directory
            }
        }
        return match?.let {
            val attributes = Files.readAttributes(it, BasicFileAttributes::class.java, NOFOLLOW_LINKS)
            InstallTarget(it, attributes.fileKey(), attributes.creationTime())
        }
    }

    // The engine applies the final layer last. Display that layer first.
    @Throws(IOException::class)
    fun listByPriority(): List<InstalledMod> = list().sortedByDescending { it.loadPosition }

    /** The extracted contents stay outside mods until the original bytes have been approved. */
    class PreparedImport internal constructor(
        val name: String,
        val dlcWarning: ModDlcWarning?,
        internal val previous: InstallTarget?,
        private var staging: Path?,
    ) : Closeable {
        val replacesExisting: Boolean get() = previous != null

        @Synchronized
        internal fun consume(install: (Path) -> String): String {
            val directory = staging ?: throw IOException("Mod import is no longer available")
            return try {
                install(directory.resolve("content"))
            } finally {
                close()
            }
        }

        @Synchronized
        override fun close() {
            staging?.let(::discard)
            staging = null
        }
    }

    @Throws(IOException::class)
    @JvmOverloads
    fun prepare(input: InputStream, workshopCover: (() -> InputStream)? = null): PreparedImport {
        cleanAbandonedImportsOnFirstUse()
        progress.accept("COPY_ARCHIVE")
        val staging = Files.createTempDirectory(files, STAGING_PREFIX)
        var prepared = false
        try {
            val download = staging.resolve("mod.archive")
            val content = Files.createDirectory(staging.resolve("content"))
            Files.newOutputStream(download).use { output -> copy(input, output, MAX_ARCHIVE) }
            extract(download, content)
            Files.delete(download) // Keep only the extracted content while the dialog is open.
            progress.accept("REPAIR_MATERIALS")
            repairModMaterialsIfPossible(content, freshImport = true)
            progress.accept("READ_MANIFEST")
            val manifest = content.resolve(MANIFEST)
            val rawText = readSmallText(manifest, 64 * 1024)
            val text = rawText.removePrefix("\uFEFF")
            // Keep the UTF-8 signature out of the native parser's first token.
            if (text.length != rawText.length) Files.write(manifest, text.toByteArray())
            val metadata = manifestMetadata(text)
            val name = metadata.getValue("Name")
            val warning = ModDlcWarning.detect(content, metadata)
            if (workshopCover != null && Files.notExists(content.resolve(THUMBNAIL))) {
                val cover = content.resolve(WORKSHOP_COVER)
                if (Files.notExists(cover)) {
                    try {
                        workshopCover().use { image ->
                            Files.newOutputStream(cover).use { output -> copy(image, output, 8L * 1024 * 1024) }
                        }
                    } catch (_: IOException) {
                        Files.deleteIfExists(cover)
                    }
                }
            }
            progress.accept("CHECK_INSTALLED")
            val result = PreparedImport(name, warning, installedTarget(name), staging)
            prepared = true
            return result
        } finally {
            if (!prepared) discard(staging)
        }
    }

    @Throws(IOException::class)
    fun commit(prepared: PreparedImport, replace: Boolean): String = prepared.consume { content ->
        val name = prepared.name
        val installed = installedTarget(name)
        if (replace) {
            if (installed == null) throw InvalidModException(ModError.MISSING_UPDATE, name)
            if (installed != prepared.previous) throw InvalidModException(ModError.CHANGED_UPDATE, name)
            progress.accept("COMMIT_MOD")
            replaceContent(installed.directory, content)
        } else {
            if (installed != null) throw DuplicateModException(name)
            progress.accept("COMMIT_MOD")
            Files.createDirectories(mods)
            val destination = mods.resolve("patools_" + id(name))
            val enabled = enabledNames().apply { add(name) }
            Files.move(content, destination, ATOMIC_MOVE)
            try {
                writeSelection(enabled)
            } catch (failure: IOException) {
                Files.move(destination, content, ATOMIC_MOVE)
                throw failure
            }
        }
        name
    }

    @Throws(IOException::class)
    fun install(input: InputStream): String = commit(prepare(input), replace = false)

    @Throws(IOException::class)
    fun update(input: InputStream, installedName: String): String = prepare(input).use {
        if (it.name != installedName) throw InvalidModException(ModError.NAME_MISMATCH, installedName)
        commit(it, replace = true)
    }

    // Only :patools_mods stages imports. Its first access after process death can
    // reclaim orphaned directories. Other Activity/Store instances in that same
    // process must leave dialogs' prepared imports alone.
    private fun cleanAbandonedImportsOnFirstUse() {
        val root = files.toAbsolutePath().normalize()
        synchronized(initializedImportRoots) {
            if (root in initializedImportRoots || !Files.isDirectory(root, NOFOLLOW_LINKS)) return
            Files.newDirectoryStream(root, "$STAGING_PREFIX*").use { entries ->
                for (entry in entries) if (Files.isDirectory(entry, NOFOLLOW_LINKS)) discard(entry)
            }
            initializedImportRoots.add(root)
        }
    }

    private fun replaceContent(destination: Path, content: Path) {
        Files.createDirectories(backups)
        val previous = backups.resolve(destination.fileName)
        Files.move(destination, previous, ATOMIC_MOVE)
        try {
            Files.move(content, destination, ATOMIC_MOVE)
        } catch (failure: IOException) {
            try {
                Files.move(previous, destination, ATOMIC_MOVE)
            } catch (rollback: IOException) {
                failure.addSuppressed(rollback)
            }
            throw failure
        }
        discard(previous)
    }

    private fun recoverUpdates() {
        if (!Files.isDirectory(backups, NOFOLLOW_LINKS)) return
        Files.list(backups).use { entries ->
            for (previous in entries.iterator()) {
                if (!Files.isDirectory(previous, NOFOLLOW_LINKS)) continue
                val destination = mods.resolve(previous.fileName)
                if (Files.isDirectory(destination, NOFOLLOW_LINKS)) {
                    discard(previous)
                } else if (!Files.exists(destination, NOFOLLOW_LINKS) &&
                    Files.isRegularFile(previous.resolve(MANIFEST), NOFOLLOW_LINKS)
                ) {
                    Files.createDirectories(mods)
                    Files.move(previous, destination, ATOMIC_MOVE)
                }
            }
        }
    }

    private fun repairInstalledMaterials() {
        if (!Files.isDirectory(mods, NOFOLLOW_LINKS)) return
        try {
            Files.list(mods).use { entries ->
                for (dir in entries.iterator()) {
                    if (Files.isDirectory(dir, NOFOLLOW_LINKS)) repairModMaterialsIfPossible(dir)
                }
            }
        } catch (_: IOException) {
            // Listing installed mods can proceed even if material repair is unavailable.
        }
    }

    @Throws(IOException::class)
    fun setEnabled(mod: InstalledMod, enabled: Boolean) {
        val names = enabledNames()
        if (enabled) names.add(mod.name) else names.remove(mod.name)
        writeSelection(names)
    }

    @Throws(IOException::class)
    fun moveToPriority(name: String, targetIndex: Int) {
        val names = enabledNames().toMutableList()
        val priority = listByPriority().filter { it.enabled }.map { it.name }.distinct().toMutableList()
        val current = priority.indexOf(name)
        if (current < 0 || targetIndex !in priority.indices || current == targetIndex) return
        priority.add(targetIndex, priority.removeAt(current))
        val installed = priority.toSet()
        var layer = priority.lastIndex
        for (i in names.indices) {
            if (names[i] in installed) names[i] = priority[layer--]
        }
        writeSelection(names.toCollection(LinkedHashSet()))
    }

    @Throws(IOException::class)
    fun remove(mod: InstalledMod) {
        val trash = Files.createTempDirectory(files, ".patools-trash-")
        val moved = trash.resolve("content")
        try {
            Files.move(mod.directory, moved, ATOMIC_MOVE)
            try {
                setEnabled(mod, false)
            } catch (failure: IOException) {
                Files.move(moved, mod.directory, ATOMIC_MOVE)
                throw failure
            }
        } catch (failure: IOException) {
            if (!Files.exists(moved)) discard(trash)
            throw failure
        }
        discard(trash)
    }

    private fun extract(archive: Path, target: Path) {
        progress.accept("SCAN_ARCHIVE")
        val source = ModArchive(archive)
        val root = findRoot(source)
        val written = mutableSetOf<Path>()
        var remaining = MAX_EXPANDED
        progress.accept("EXTRACT_FILES")
        source.visit { path, directory, size, checksum, data ->
            if (directory || !path.startsWith(root) || isMetadata(path)) return@visit
            val relative = path.substring(root.length)
            val normalized = when {
                relative.equals(MANIFEST, ignoreCase = true) -> MANIFEST
                relative.equals(THUMBNAIL, ignoreCase = true) -> THUMBNAIL
                relative.equals(LANGUAGE_MANIFEST, ignoreCase = true) -> LANGUAGE_MANIFEST
                relative.startsWith(LANGUAGE_DIRECTORY, ignoreCase = true) ->
                    LANGUAGE_DIRECTORY + relative.substring(LANGUAGE_DIRECTORY.length)
                relative.startsWith("data/", ignoreCase = true) -> "data/" + relative.substring(5)
                else -> relative
            }
            val output = target.resolve(normalized)
            if (!written.add(output) || size > remaining) throw InvalidModException(ModError.DUPLICATE_PATH_OR_SIZE)
            Files.createDirectories(output.parent)
            val crc = if (checksum >= 0) CRC32() else null
            val length = data.open().use { input ->
                Files.newOutputStream(output).use { sink -> copy(input, sink, remaining, crc) }
            }
            if ((size >= 0 && length != size) || (crc != null && crc.value != checksum)) {
                throw InvalidModException(ModError.CORRUPT_ENTRY)
            }
            remaining -= length
        }
        val manifest = target.resolve(MANIFEST)
        if (manifest !in written) {
            val languageManifest = target.resolve(LANGUAGE_MANIFEST)
            if (languageManifest !in written) throw InvalidModException(ModError.MISSING_MANIFEST)
            Files.copy(languageManifest, manifest)
        }
    }

    private fun enabledNames(): LinkedHashSet<String> {
        val contents = if (Files.exists(selection)) readSmallText(selection, MAX_SELECTION) else {
            val preferences = files.resolve("preferences.txt")
            if (!Files.exists(preferences)) return linkedSetOf()
            val fields = readSmallText(preferences, 128 * 1024).splitToSequence(LINE_BREAK)
                .map { splitField(it) }.firstOrNull { it.size == 2 && it[0] == "Mods" }
            fields?.get(1)?.removeSurrounding("\"").orEmpty()
        }
        val names = if (contents.startsWith('\n')) contents.substring(1).split('\n') else contents.split(',')
        return names.toCollection(LinkedHashSet()).apply {
            remove("")
            remove("(empty)")
        }
    }

    private fun writeSelection(names: Set<String>) {
        val contents = if (names.any { ',' in it }) names.joinToString("\n", prefix = "\n") else names.joinToString(",")
        val encoded = contents.toByteArray()
        if (encoded.size > MAX_SELECTION) throw InvalidModException(ModError.LONG_SELECTION)
        writeAtomically(selection, encoded)
    }

    enum class ModError {
        NAME_MISMATCH, AMBIGUOUS_NAME, MISSING_UPDATE, CHANGED_UPDATE, DUPLICATE_PATH_OR_SIZE, CORRUPT_ENTRY,
        MISSING_MANIFEST, TOO_MANY_ENTRIES, INVALID_PATH, MULTIPLE_MODS, INVALID_NAME, LONG_SELECTION,
        TEXT_SIZE, TEXT_ENCODING, ARCHIVE_SIZE, ENCRYPTED_ARCHIVE, UNSUPPORTED_FORMAT, UNSUPPORTED_ENTRY,
        ARCHIVE_UNAVAILABLE,
    }

    class InvalidModException(@JvmField val reason: ModError, @JvmField vararg val arguments: String) :
        IOException(reason.name)

    class DuplicateModException(@JvmField val name: String) : IOException(name)

    companion object {
        private const val STAGING_PREFIX = ".patools-mod-"
        private val initializedImportRoots = mutableSetOf<Path>()
        private const val MAX_ARCHIVE = 512L * 1024 * 1024
        const val MAX_EXPANDED = 1024L * 1024 * 1024
        private const val MAX_ENTRIES = 20000
        private const val MAX_SELECTION = 4096
        private const val MANIFEST = "manifest.txt"
        const val THUMBNAIL = "thumbnail.png"
        const val WORKSHOP_COVER = ".patools-workshop-cover"
        private const val LANGUAGE_DIRECTORY = "data/language/"
        private const val LANGUAGE_MANIFEST = LANGUAGE_DIRECTORY + MANIFEST
        private const val MAX_MATERIALS = 8L * 1024 * 1024
        private val LINE_BREAK = Regex("\\R")
        private val FIELD_DELIMITER = Regex("[ \\t]+")
        private val METADATA_KEYS = setOf("Author", "Version", "Date", "Description", "RequiredDLC")

        private fun materialsStamp(path: Path?): String =
            if (path == null || !Files.isRegularFile(path, NOFOLLOW_LINKS)) "-" else
                "${Files.size(path)}:${Files.getLastModifiedTime(path, NOFOLLOW_LINKS)}"

        private fun repairModMaterialsIfPossible(mod: Path, freshImport: Boolean = false) {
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

        private fun findRoot(source: ModArchive): String {
            val roots = mutableListOf<String>()
            var count = 0
            source.visit { name, directory, _, _, _ ->
                if (++count > MAX_ENTRIES) throw InvalidModException(ModError.TOO_MANY_ENTRIES)
                val path = if (directory) name.removeSuffix("/") else name
                for (segment in path.split('/')) {
                    if (segment.isEmpty() || segment == "." || segment == ".." ||
                        '\\' in segment || ':' in segment || segment.any(Char::isISOControl)
                    ) throw InvalidModException(ModError.INVALID_PATH)
                }
                if (!directory && !isMetadata(name) && path.substringAfterLast('/').equals(MANIFEST, ignoreCase = true)) {
                    roots.add(path.substring(0, path.lastIndexOf('/') + 1))
                }
            }
            roots.sortBy { it.length }
            var root = roots.firstOrNull() ?: throw InvalidModException(ModError.MISSING_MANIFEST)
            if (root.endsWith(LANGUAGE_DIRECTORY, ignoreCase = true)) {
                val start = root.length - LANGUAGE_DIRECTORY.length
                if (start == 0 || root[start - 1] == '/') root = root.substring(0, start)
            }
            for (other in roots.drop(1)) {
                if (!other.startsWith(root) || !other.startsWith("data/", root.length, ignoreCase = true)) {
                    throw InvalidModException(ModError.MULTIPLE_MODS)
                }
            }
            return root
        }

        private fun isMetadata(path: String): Boolean =
            path.startsWith("__MACOSX/") || path.endsWith("/.DS_Store") || path == ".DS_Store"

        // Match the native text parser's ASCII whitespace rules.
        private fun splitField(line: String) = line.trim { it <= ' ' }.split(FIELD_DELIMITER, limit = 2)

        private fun parseManifestName(text: String): String {
            for (line in text.removePrefix("\uFEFF").splitToSequence(LINE_BREAK)) {
                val fields = splitField(line)
                if (fields.size != 2 || fields[0] != "Name") continue
                val raw = fields[1]
                val value = if (raw.startsWith('"')) {
                    val end = raw.indexOf('"', 1)
                    if (end < 0) break
                    raw.substring(1, end)
                } else raw.takeWhile { it != ' ' && it != '\t' }
                if (value.any { it > ' ' } && value != "(empty)" && '"' !in value && value.none(Char::isISOControl)) {
                    return value
                }
                break
            }
            throw InvalidModException(ModError.INVALID_NAME)
        }

        private fun manifestMetadata(text: String): Map<String, String> {
            val metadata = linkedMapOf("Name" to parseManifestName(text))
            for (line in text.splitToSequence(LINE_BREAK)) {
                val fields = splitField(line)
                if (fields.size != 2 || fields[0] !in METADATA_KEYS || fields[0] in metadata) continue
                val raw = fields[1]
                val value = if (raw.startsWith('"')) {
                    val end = raw.lastIndexOf('"')
                    if (end == 0) continue
                    raw.substring(1, end)
                } else raw
                metadata[fields[0]] = value.replace("\\r\\n", "\n").replace("\\n", "\n").replace("\\r", "\n")
            }
            return metadata
        }

        @JvmStatic
        @Throws(IOException::class)
        fun writeAtomically(target: Path, contents: ByteArray) {
            val staged = Files.createTempFile(target.parent, ".patools-write-", ".tmp")
            try {
                Files.write(staged, contents)
                Files.move(staged, target, ATOMIC_MOVE, REPLACE_EXISTING)
            } finally {
                Files.deleteIfExists(staged)
            }
        }

        private fun readSmallText(path: Path, limit: Int): String {
            if (Files.size(path) > limit) throw InvalidModException(ModError.TEXT_SIZE)
            try {
                return Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(Files.readAllBytes(path))).toString()
            } catch (_: CharacterCodingException) {
                throw InvalidModException(ModError.TEXT_ENCODING)
            }
        }

        private fun copy(input: InputStream, output: OutputStream, limit: Long, crc: CRC32? = null): Long {
            val buffer = ByteArray(65536)
            var total = 0L
            while (true) {
                val count = input.read(buffer)
                if (count < 0) return total
                total += count
                if (total > limit) throw InvalidModException(ModError.ARCHIVE_SIZE)
                output.write(buffer, 0, count)
                crc?.update(buffer, 0, count)
            }
        }

        private fun id(name: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(name.toByteArray())
            val digits = "0123456789abcdef"
            return buildString(32) {
                for (i in 0 until 16) {
                    val byte = digest[i].toInt() and 0xff
                    append(digits[byte ushr 4])
                    append(digits[byte and 0xf])
                }
            }
        }

        private fun discard(directory: Path) {
            try {
                Files.walk(directory).use { entries ->
                    entries.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
                }
            } catch (_: IOException) {
                // Staging and trash directories sit outside the native mod search path.
            } catch (_: UncheckedIOException) {
                // A lazy directory traversal can report the same I/O failure unchecked.
            }
        }
    }
}
