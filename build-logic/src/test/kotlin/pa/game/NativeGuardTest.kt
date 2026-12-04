package pa.game

import org.junit.Assert.*
import org.junit.Test

class NativeGuardTest {
    @Test fun engineDependencyPreservesExistingAddressesAndNames() {
        val input = Binary(ByteArray(1024))
        input.bytes[4] = 1
        input.bytes[5] = 1
        input.put32(28, 52)
        input.put32(32, 512)
        input.put16(42, 32)
        input.put16(44, 2)
        input.put16(46, 40)
        input.put16(48, 3)
        // One load segment and an existing dynamic table, with an existing dependency.
        val load = 52
        val dynamic = 84
        listOf(1L, 0, 0x1000, 0x1000, 1024, 1024, 5, 4096).forEachIndexed { i, v -> input.put32(load + i * 4, v) }
        listOf(2L, 256, 0x1100, 0x1100, 40, 40, 6, 4).forEachIndexed { i, v -> input.put32(dynamic + i * 4, v) }
        words(1, 0, 5, 0x1190, 10, 8, 6, 0x1140, 0, 0).copyInto(input.bytes, 256)
        "libc.so\u0000".toByteArray().copyInto(input.bytes, 400)
        ByteArray(64) { 0x5a }.copyInto(input.bytes, 320)
        val dynamicSection = 552
        val stringsSection = 592
        words(0, 6, 3, 0x1100, 256, 40, 2, 0, 4, 8).copyInto(input.bytes, dynamicSection)
        words(0, 3, 2, 0x1190, 400, 8, 0, 0, 1, 0).copyInto(input.bytes, stringsSection)
        val originalCode = input.slice(320, 64)

        val output = Binary(requireNativeGuard(input.bytes.copyOf()))
        assertArrayEquals(originalCode, output.slice(320, 64))
        assertEquals(output.bytes.size.toLong(), output.u32(load + 16))
        assertEquals(output.u32(load + 16), output.u32(load + 20))
        val table = output.i32(dynamic + 4)
        assertEquals(0x1000L + table, output.u32(dynamic + 8))
        val tags = (0 until output.i32(dynamic + 16) / 8).map {
            output.u32(table + it * 8) to output.u32(table + it * 8 + 4)
        }
        assertEquals(0x1140L, tags.single { it.first == 6L }.second)
        val strings = tags.single { it.first == 5L }.second.toInt() - 0x1000
        // These are the consistency checks performed by Android's ELF reader.
        assertEquals(output.u32(dynamic + 4), output.u32(dynamicSection + 16))
        assertEquals(output.u32(dynamic + 16), output.u32(dynamicSection + 20))
        assertEquals(output.u32(dynamic + 8), output.u32(dynamicSection + 12))
        assertEquals(2L, output.u32(dynamicSection + 8))
        assertEquals(strings.toLong(), output.u32(stringsSection + 16))
        assertEquals(tags.single { it.first == 5L }.second, output.u32(stringsSection + 12))
        assertEquals(tags.single { it.first == 10L }.second, output.u32(stringsSection + 20))
        assertEquals(2, output.i32(dynamicSection + 24))
        val names = tags.filter { it.first == 1L }.map { (_, offset) ->
            output.bytes.copyOfRange(strings + offset.toInt(), output.bytes.size)
                .takeWhile { it != 0.toByte() }.toByteArray().toString(Charsets.UTF_8)
        }
        assertEquals(listOf("libc.so", "libpaguard.so"), names)
        assertEquals(0L to 0L, tags.last())
    }
}
