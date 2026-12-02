package com.paradoxplaza.prisonarchitect.patools

import java.io.File
import java.io.FileNotFoundException
import java.io.RandomAccessFile

internal data class GameSession(val pid: Int, val started: Long) {
    val key get() = "$pid:$started"

    fun pendingFor(key: String?): Boolean = this.key == key
}

// Only the game Activity writes this file. The OS releases its exclusive lock
// on process death, even if Android never delivers onDestroy.
internal object GameSessionFile {
    // Keep the lock outside the record so a reader can inspect its owner even
    // on filesystems that enforce byte-range locks on reads.
    private const val LOCK_OFFSET = 12L

    fun hold(path: File, session: GameSession): RandomAccessFile {
        val file = RandomAccessFile(path, "rw")
        try {
            // Publish the complete identity before taking the lifetime lock.
            // Readers only read the record when an exclusive lock is held.
            file.writeInt(session.pid)
            file.writeLong(session.started)
            file.channel.lock(LOCK_OFFSET, 1, false)
            return file
        } catch (failure: Throwable) {
            file.close()
            throw failure
        }
    }

    // Activity resume and an import completion can both probe from the manager.
    @Synchronized
    fun read(path: File): GameSession? {
        val file = try {
            RandomAccessFile(path, "r")
        } catch (_: FileNotFoundException) {
            return null
        }
        return file.use {
            val probe = it.channel.tryLock(LOCK_OFFSET, 1, true)
            if (probe != null) {
                probe.release()
                null
            } else {
                GameSession(it.readInt(), it.readLong())
            }
        }
    }
}
