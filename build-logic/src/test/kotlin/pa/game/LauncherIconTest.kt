package pa.game

import org.junit.Assert.*
import org.junit.Test

class LauncherIconTest {
    private fun pool(vararg names: String): ByteArray {
        val text = mutableListOf<Byte>()
        val offsets = names.map { name ->
            val offset = text.size
            text += name.length.toByte()
            text += name.length.toByte()
            text += name.toByteArray().toList()
            text += 0.toByte()
            offset.toLong()
        }
        while (text.size % 4 != 0) text += 0.toByte()
        val start = 28 + names.size * 4
        return concatenate(words(0x001c0001, (start + text.size).toLong(), names.size.toLong(),
            0, 0x100, start.toLong(), 0), words(*offsets.toLongArray()), text.toByteArray())
    }

    @Test fun fileEntryPreservesStockDensityEntriesAndManagerPackage() {
        val typeNames = pool("attr", "color", "drawable")
        val keys = pool("original_icon")
        val spec = words(0x00100202, 20, 3, 1, 0x100)
        val density = Binary(ByteArray(96)).apply {
            put16(0, 0x201); put16(2, 76); put32(4, 96)
            bytes[8] = 3; put32(12, 1); put32(16, 80); put32(20, 56)
            put16(34, 480); put16(44, 4)
            words(8, 0, 0x03000008, 0).copyInto(bytes, 80)
        }.bytes
        val header = Binary(ByteArray(288)).apply {
            put16(0, 0x200); put16(2, 288); put32(8, 0x7f)
            put32(268, 288); put32(276, (288 + typeNames.size).toLong())
        }
        val stock = Binary(concatenate(header.bytes, typeNames, keys, spec, density))
        stock.put32(4, stock.bytes.size.toLong())
        val manager = words(0x000c0200, 12, 0x80)
        val paths = listOf("res/patools/drawable/ic_mods_launcher.xml",
            "res/patools/drawable/ic_mods_launcher_badge.xml", "res/patools/drawable/ms_extension_24.xml")
        val global = pool("res/original.png", *paths.toTypedArray())
        val input = concatenate(words(0x000c0002, (12 + global.size + stock.bytes.size + manager.size).toLong(), 2),
            global, stock.bytes, manager)
        val result = addLauncherIcons(input, 0x7f030000, paths)
        assertEquals(listOf(0x7f030001L, 0x7f030002L, 0x7f030003L), result.resourceIds)
        val chunks = Binary(result.table).chunks(12)
        assertArrayEquals(global, chunks[0].bytes)
        assertArrayEquals(manager, chunks[2].bytes)
        val children = Binary(chunks[1].bytes).chunks(288)
        assertArrayEquals(density, children.single { it.type == 0x201 && Binary(it.bytes).u16(34) == 480 }.bytes)
        val updatedSpec = Binary(children.single { it.type == 0x202 }.bytes)
        assertEquals(4, updatedSpec.i32(12))
        assertEquals(0x100, updatedSpec.i32(16))
        val icon = Binary(children.last().bytes)
        assertEquals(0xffffffffL, icon.u32(76))
        repeat(3) { index ->
            assertEquals(index * 16, icon.i32(80 + index * 4))
            val entry = icon.i32(16) + index * 16
            assertEquals(index + 1, icon.i32(entry + 4)) // New key; original stays index zero.
            assertEquals(3, icon.u8(entry + 11)) // TYPE_STRING, not an alias to 0x80.
            assertEquals(index + 1, icon.i32(entry + 12)) // Existing global file-string index.
        }
    }
}
