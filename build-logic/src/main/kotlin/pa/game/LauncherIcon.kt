package pa.game

internal data class LauncherIcons(val table: ByteArray, val resourceIds: List<Long>)

/** Xiaomi's launcher rejects 0x80 activity icon IDs even when Resources can load them. */
internal fun addLauncherIcons(table: ByteArray, stockIcon: Long, paths: List<String>): LauncherIcons {
    require(stockIcon ushr 24 == 0x7fL)
    require(paths.isNotEmpty() && paths.distinct().size == paths.size)
    val root = Binary(table)
    val chunks = root.chunks(root.u16(2))
    val files = Binary(chunks.single { it.type == 1 }.bytes)
    require(files.i32(16) == 0x100)
    val fileNames = (0 until files.i32(8)).map { index ->
        val start = files.i32(20) + files.i32(28 + index * 4)
        val lengthAt = start + if (files.u8(start) and 128 != 0) 2 else 1
        val first = files.u8(lengthAt)
        val length = if (first and 128 != 0) ((first and 127) shl 8) or files.u8(lengthAt + 1) else first
        val textAt = lengthAt + if (first and 128 != 0) 2 else 1
        files.slice(textAt, length).toString(Charsets.UTF_8)
    }
    val fileIndices = paths.map { path -> fileNames.indices.single { fileNames[it] == path } }
    val stock = chunks.single { it.type == 0x200 && Binary(it.bytes).i32(8) == 0x7f }
    val pkg = Binary(stock.bytes)
    val children = pkg.chunks(stock.header)
    val keys = children.single { it.offset == pkg.i32(276) }
    val keyPool = Binary(keys.bytes)
    require(keys.type == 1 && keys.header == 28 && keyPool.i32(12) == 0 && keyPool.i32(16) == 0x100)
    val keyCount = keyPool.i32(8)
    val strings = keyPool.slice(keyPool.i32(20), keys.bytes.size - keyPool.i32(20))
    val names = paths.map { path ->
        val name = ("pa_" + path.substringAfterLast('/').substringBeforeLast('.')).toByteArray(Charsets.UTF_8)
        require(name.size < 128)
        concatenate(byteArrayOf(name.size.toByte(), name.size.toByte()), name, byteArrayOf(0))
    }
    val extra = concatenate(*names.toTypedArray())
    val text = concatenate(strings, extra, ByteArray((4 - extra.size % 4) % 4))
    var nameOffset = strings.size
    val nameOffsets = names.map { name -> nameOffset.toLong().also { nameOffset += name.size } }
    val poolStart = 28 + (keyCount + paths.size) * 4
    val newKeys = concatenate(words(0x001c0001, (poolStart + text.size).toLong(),
        (keyCount + paths.size).toLong(), 0, 0x100, poolStart.toLong(), 0),
        keyPool.slice(28, keyCount * 4), words(*nameOffsets.toLongArray()), text)

    val typeId = (stockIcon ushr 16).toInt() and 255
    val spec = children.single { it.type == 0x202 && Binary(it.bytes).u8(8) == typeId }
    val count = Binary(spec.bytes).i32(12)
    require(count > 0 && count + paths.size <= 0x10000)
    val newSpec = Binary(concatenate(spec.bytes, ByteArray(paths.size * 4)))
    newSpec.put32(4, newSpec.bytes.size.toLong())
    newSpec.put32(12, (count + paths.size).toLong())

    // Add one default configuration containing all new files. Existing density
    // variants keep their original entries and offsets; Android falls back to this one.
    val config = children.first { it.type == 0x201 && Binary(it.bytes).u8(8) == typeId }
    val configSize = Binary(config.bytes).i32(20)
    val headerSize = 20 + configSize
    val entriesStart = headerSize + (count + paths.size) * 4
    val type = Binary(ByteArray(entriesStart + paths.size * 16))
    type.put16(0, 0x201)
    type.put16(2, headerSize)
    type.put32(4, type.bytes.size.toLong())
    type.bytes[8] = typeId.toByte()
    type.put32(12, (count + paths.size).toLong())
    type.put32(16, entriesStart.toLong())
    type.put32(20, configSize.toLong())
    repeat(count) { type.put32(headerSize + it * 4, 0xffffffffL) }
    // File values and their XML dependencies must remain in package 0x7f;
    // reference aliases still resolve back to package 0x80 in Xiaomi's icon loader.
    fileIndices.forEachIndexed { index, file ->
        type.put32(headerSize + (count + index) * 4, (index * 16).toLong())
        words(8, (keyCount + index).toLong(), 0x03000008, file.toLong())
            .copyInto(type.bytes, entriesStart + index * 16)
    }
    val body = concatenate(*children.map {
        when (it.offset) {
            keys.offset -> newKeys
            spec.offset -> newSpec.bytes
            else -> it.bytes
        }
    }.toTypedArray(), type.bytes)
    val newPackage = Binary(concatenate(pkg.slice(0, stock.header), body))
    newPackage.put32(4, newPackage.bytes.size.toLong())
    val merged = Binary(concatenate(root.slice(0, root.u16(2)), *chunks.map {
        if (it.offset == stock.offset) newPackage.bytes else it.bytes
    }.toTypedArray()))
    merged.put32(4, merged.bytes.size.toLong())
    return LauncherIcons(merged.bytes, paths.indices.map {
        0x7f000000L or (typeId.toLong() shl 16) or (count + it).toLong()
    })
}
