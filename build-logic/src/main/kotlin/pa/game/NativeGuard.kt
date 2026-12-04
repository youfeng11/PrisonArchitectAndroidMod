package pa.game

import java.io.File
import java.security.MessageDigest

/** The guard owns its certificate pin and protected-entry hashes in native read-only data. */
internal class NativeGuard(private val tools: Toolchain) {
    fun build(certificate: ByteArray, entries: Map<String, ByteArray>, staging: File): ByteArray {
        val header = staging.resolve("guard_expected.h")
        fun digest(data: ByteArray) = MessageDigest.getInstance("SHA-256").digest(data)
            .joinToString(",") { (it.toInt() and 255).toString() }
        header.writeText(buildString {
            appendLine("static const unsigned char expected_certificate[32] = {${digest(certificate)}};")
            appendLine("typedef struct { const char *name; unsigned char digest[32]; } ProtectedEntry;")
            appendLine("static const ProtectedEntry expected_entries[] = {")
            for ((name, bytes) in entries) {
                require(name.matches(Regex("[A-Za-z0-9_./-]+")))
                appendLine("{\"$name\",{${digest(bytes)}}},")
            }
            appendLine("};")
            appendLine("#define EXPECTED_COUNT (sizeof(expected_entries) / sizeof(expected_entries[0]))")
        })
        val source = tools.root.resolve("game/signature-guard")
        val output = staging.resolve("libpaguard.so")
        tools.run(tools.native("clang"), "--target=armv7a-linux-androideabi28", "-shared", "-fPIC",
            "-Oz", "-fvisibility=hidden", "-fstack-protector-strong", "-Wall", "-Wextra", "-Werror",
            "-I", staging, source.resolve("guard.c"), source.resolve("sha256/sha256.c"),
            "-Wl,-z,relro,-z,now", "-Wl,--no-undefined", "-Wl,-soname,libpaguard.so",
            "-ldl", "-lz", "-o", output)
        return output.readBytes()
    }

    companion object {
        fun isProtected(name: String) = name == "AndroidManifest.xml" ||
            name == "lib/armeabi-v7a/libmain.so" || Regex("classes[0-9]*\\.dex").matches(name)
    }
}

/** Add DT_NEEDED without moving existing engine code or relocation targets. */
internal fun requireNativeGuard(bytes: ByteArray): ByteArray {
    val elf = Binary(bytes)
    require(elf.u8(4) == 1 && elf.u8(5) == 1)
    val headers = (0 until elf.u16(44)).map { elf.i32(28) + it * elf.u16(42) }
    val dynamic = headers.single { elf.i32(it) == 2 }
    val loads = headers.filter { elf.i32(it) == 1 }
    val bank = loads.maxBy { elf.u32(it + 4) }
    require(elf.u32(bank + 4) + elf.u32(bank + 16) == bytes.size.toLong())
    val tags = (0 until elf.i32(dynamic + 16) / 8).map { elf.i32(dynamic + 4) + it * 8 }
        .takeWhile { elf.i32(it) != 0 }.map { elf.u32(it) to elf.u32(it + 4) }
    val stringsAddress = tags.single { it.first == 5L }.second
    val stringsSize = tags.single { it.first == 10L }.second.toInt()
    require(elf.u16(46) == 40 && elf.u16(48) > 0) { "Expected ELF32 section headers" }
    val sections = (0 until elf.u16(48)).map { elf.i32(32) + it * 40 }
    sections.forEach { elf.bounds(it, 40) }
    val dynamicSection = sections.single { elf.i32(it + 4) == 6 }
    require(elf.u32(dynamicSection + 16) == elf.u32(dynamic + 4) &&
        elf.u32(dynamicSection + 20) == elf.u32(dynamic + 16)) { "Inconsistent ELF dynamic table" }
    val stringsSection = sections[elf.i32(dynamicSection + 24)]
    require(elf.i32(stringsSection + 4) == 3 && elf.u32(stringsSection + 12) == stringsAddress &&
        elf.i32(stringsSection + 20) == stringsSize) { "Inconsistent ELF dynamic string table" }
    val segment = loads.single { stringsAddress >= elf.u32(it + 8) && stringsAddress < elf.u32(it + 8) + elf.u32(it + 16) }
    val stringsOffset = (elf.u32(segment + 4) + stringsAddress - elf.u32(segment + 8)).toInt()
    val strings = concatenate(elf.slice(stringsOffset, stringsSize), "libpaguard.so\u0000".toByteArray())
    val stringsAt = (bytes.size + 3) and -4
    val dynamicAt = (stringsAt + strings.size + 3) and -4
    fun address(offset: Int) = elf.u32(bank + 8) + offset - elf.u32(bank + 4)
    val newTags = tags.map { (tag, value) ->
        tag to when (tag) {
            5L -> address(stringsAt)
            10L -> strings.size.toLong()
            else -> value
        }
    } + listOf(1L to stringsSize.toLong(), 0L to 0L)
    val table = words(*newTags.flatMap { listOf(it.first, it.second) }.toLongArray())
    val finalSize = dynamicAt + table.size
    elf.put32(bank + 16, finalSize - elf.u32(bank + 4))
    elf.put32(bank + 20, finalSize - elf.u32(bank + 4))
    elf.put32(dynamic + 4, dynamicAt.toLong())
    elf.put32(dynamic + 8, address(dynamicAt))
    elf.put32(dynamic + 12, address(dynamicAt))
    elf.put32(dynamic + 16, table.size.toLong())
    elf.put32(dynamic + 20, table.size.toLong())
    elf.put32(dynamic + 24, 4)
    elf.put32(dynamic + 28, 4)
    // Android reads dependencies from SHT_DYNAMIC before using PT_DYNAMIC for relocation.
    elf.put32(dynamicSection + 8, elf.u32(dynamicSection + 8) and 1L.inv())
    elf.put32(dynamicSection + 12, address(dynamicAt))
    elf.put32(dynamicSection + 16, dynamicAt.toLong())
    elf.put32(dynamicSection + 20, table.size.toLong())
    elf.put32(stringsSection + 12, address(stringsAt))
    elf.put32(stringsSection + 16, stringsAt.toLong())
    elf.put32(stringsSection + 20, strings.size.toLong())
    return concatenate(elf.bytes, ByteArray(stringsAt - bytes.size), strings,
        ByteArray(dynamicAt - stringsAt - strings.size), table)
}
