package com.paradoxplaza.prisonarchitect.patools

import com.paradoxplaza.prisonarchitect.patools.NativeModStore.InvalidModException
import com.paradoxplaza.prisonarchitect.patools.NativeModStore.ModError
import me.zhanghai.android.libarchive.Archive
import me.zhanghai.android.libarchive.ArchiveEntry
import me.zhanghai.android.libarchive.ArchiveException
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipException
import java.util.zip.ZipFile

internal class ModArchive @Throws(IOException::class) constructor(private val file: Path) {
    fun interface EntryData {
        @Throws(IOException::class)
        fun open(): InputStream
    }

    fun interface Visitor {
        @Throws(IOException::class)
        fun entry(name: String, directory: Boolean, size: Long, crc: Long, data: EntryData)
    }

    private val zip = Files.newInputStream(file).use { input ->
        val first = input.read()
        val second = input.read()
        val third = input.read()
        val fourth = input.read()
        first == 'P'.code && second == 'K'.code &&
            ((third == 3 && fourth == 4) || (third == 5 && fourth == 6) || (third == 7 && fourth == 8))
    }

    private var zipCharset: Charset? = null

    @Throws(IOException::class)
    fun visit(visitor: Visitor) {
        if (zip) {
            visitZip(visitor)
        } else {
            try {
                visitNative(visitor)
            } catch (failure: LinkageError) {
                throw invalid(ModError.ARCHIVE_UNAVAILABLE, failure)
            }
        }
    }

    private fun visitZip(visitor: Visitor) {
        try {
            openZip().use { archive ->
                for (entry in archive.entries()) {
                    visitor.entry(entry.name, entry.isDirectory, entry.size, entry.crc) {
                        archive.getInputStream(entry)
                    }
                }
            }
        } catch (failure: ZipException) {
            throw invalid(ModError.CORRUPT_ENTRY, failure)
        } catch (failure: IllegalArgumentException) {
            // Android can reject a malformed UTF-8 name while enumerating entries.
            throw invalid(ModError.CORRUPT_ENTRY, failure)
        }
    }

    private fun openZip(): ZipFile {
        zipCharset?.let { return ZipFile(file.toFile(), it) }
        // Validate names before invoking any visitor. Retrying with the legacy
        // encoding must not extract the first part of the archive twice.
        val utf8Failure = try {
            return checkedZip(Charsets.UTF_8)
        } catch (failure: ZipException) {
            failure
        } catch (failure: IllegalArgumentException) {
            failure
        }
        try {
            return checkedZip(Charset.forName("GB18030"))
        } catch (failure: Exception) {
            if (failure !is ZipException && failure !is IllegalArgumentException) throw failure
            failure.addSuppressed(utf8Failure)
            throw invalid(ModError.CORRUPT_ENTRY, failure)
        }
    }

    private fun checkedZip(charset: Charset): ZipFile {
        val archive = ZipFile(file.toFile(), charset)
        var valid = false
        try {
            val entries = archive.entries()
            while (entries.hasMoreElements()) entries.nextElement()
            zipCharset = charset
            valid = true
            return archive
        } finally {
            if (!valid) archive.close()
        }
    }

    private fun visitNative(visitor: Visitor) {
        val archive = Archive.readNew()
        try {
            Archive.readSupportFilterGzip(archive)
            Archive.readSupportFilterBzip2(archive)
            Archive.readSupportFilterXz(archive)
            Archive.readSupportFormat7zip(archive)
            Archive.readSupportFormatRar(archive)
            Archive.readSupportFormatRar5(archive)
            Archive.readSupportFormatTar(archive)
            Archive.readOpenFileName(archive, file.toString().toByteArray(Charsets.UTF_8), 65536)
            var remaining = NativeModStore.MAX_EXPANDED
            while (true) {
                val entry = Archive.readNextHeader(archive)
                if (entry == 0L) break
                if (ArchiveEntry.isEncrypted(entry)) throw InvalidModException(ModError.ENCRYPTED_ARCHIVE)
                val type = ArchiveEntry.filetype(entry)
                val directory = type == ArchiveEntry.AE_IFDIR
                if ((!directory && type != ArchiveEntry.AE_IFREG) || ArchiveEntry.hardlinkIsSet(entry)) {
                    throw InvalidModException(ModError.UNSUPPORTED_ENTRY)
                }
                val size = ArchiveEntry.size(entry)
                if (size < 0 || size > remaining) throw InvalidModException(ModError.ARCHIVE_SIZE)
                remaining -= size
                var name = ArchiveEntry.pathnameUtf8(entry)
                    ?: ArchiveEntry.pathname(entry)?.toString(Charsets.UTF_8)
                    ?: throw InvalidModException(ModError.INVALID_PATH)
                if ((Archive.format(archive) and Archive.FORMAT_BASE_MASK) == Archive.FORMAT_TAR) {
                    while (name.startsWith("./")) name = name.substring(2)
                    if (directory && (name.isEmpty() || name == ".")) continue
                }
                visitor.entry(name, directory, size, -1) { EntryInputStream(archive) }
            }
        } catch (failure: ArchiveException) {
            val reason = when {
                Archive.readHasEncryptedEntries(archive) > 0 -> ModError.ENCRYPTED_ARCHIVE
                failure.message?.contains("Unrecognized archive format") == true -> ModError.UNSUPPORTED_FORMAT
                else -> ModError.CORRUPT_ENTRY
            }
            throw invalid(reason, failure)
        } finally {
            Archive.readFree(archive)
        }
    }

    private fun invalid(reason: ModError, cause: Throwable) =
        InvalidModException(reason).apply { initCause(cause) }

    // The enclosing archive owns the entry stream and advances it after each callback.
    private class EntryInputStream(private val archive: Long) : InputStream() {
        private val single = ByteArray(1)

        override fun read(): Int = if (read(single, 0, 1) < 0) -1 else single[0].toInt() and 0xff

        override fun read(bytes: ByteArray, offset: Int, length: Int): Int {
            if (length == 0) return 0
            val output = ByteBuffer.wrap(bytes, offset, length)
            Archive.readData(archive, output)
            val count = output.position() - offset
            return if (count == 0) -1 else count
        }
    }
}
