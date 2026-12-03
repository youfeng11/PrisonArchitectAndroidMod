package com.paradoxplaza.prisonarchitect.patools

import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING

@Throws(IOException::class)
internal fun writeAtomically(target: Path, contents: ByteArray) {
    val staged = Files.createTempFile(target.parent, ".patools-write-", ".tmp")
    try {
        Files.write(staged, contents)
        Files.move(staged, target, ATOMIC_MOVE, REPLACE_EXISTING)
    } finally {
        Files.deleteIfExists(staged)
    }
}

internal fun readSmallText(path: Path, limit: Int): String {
    if (Files.size(path) > limit) throw NativeModStore.InvalidModException(NativeModStore.ModError.TEXT_SIZE)
    try {
        return Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(Files.readAllBytes(path))).toString()
    } catch (_: CharacterCodingException) {
        throw NativeModStore.InvalidModException(NativeModStore.ModError.TEXT_ENCODING)
    }
}
