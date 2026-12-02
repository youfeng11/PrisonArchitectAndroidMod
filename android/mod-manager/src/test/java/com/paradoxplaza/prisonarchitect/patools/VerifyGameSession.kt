package com.paradoxplaza.prisonarchitect.patools

import java.io.File

/** Separate JVMs reproduce the game and the manager holding and probing the same file. */
internal object VerifyGameSession {
    @JvmStatic
    fun main(args: Array<String>) {
        val record = File(args[0])
        val first = GameSession(42, 100)
        val next = GameSession(42, 200)
        if (args.getOrNull(1) == "game") {
            GameSessionFile.hold(record, first).use {
                println("started")
                System.`in`.read()
            }
            println("closed")
            System.`in`.read()
            GameSessionFile.hold(record, next).use {
                println("reopened")
                System.`in`.read()
            }
            return
        }

        check(GameSessionFile.read(record) == null)
        // The child only needs the verifier, production classes and Kotlin runtime.
        val classpath = listOf(VerifyGameSession::class.java, GameSessionFile::class.java, Unit::class.java)
            .map { File(requireNotNull(it.protectionDomain?.codeSource).location.toURI()).path }
            .distinct().joinToString(File.pathSeparator)
        val executable = if (File.separatorChar == '\\') "java.exe" else "java"
        val java = File(System.getProperty("java.home"), "bin/$executable")
        val child = ProcessBuilder(java.path, "-cp", classpath, VerifyGameSession::class.java.name, record.path, "game")
            .redirectError(ProcessBuilder.Redirect.INHERIT).start()
        try {
            child.inputStream.bufferedReader().use { status ->
                check(status.readLine() == "started" && GameSessionFile.read(record) == first)
                check(!first.pendingFor(null) && first.pendingFor(first.key))
                child.outputStream.write(1)
                child.outputStream.flush()
                check(status.readLine() == "closed" && child.isAlive)
                check(GameSessionFile.read(record) == null)
                child.outputStream.write(1)
                child.outputStream.flush()
                check(status.readLine() == "reopened" && GameSessionFile.read(record) == next)
                check(!next.pendingFor(first.key))
            }
        } finally {
            child.destroyForcibly()
            child.waitFor()
        }
        check(record.isFile && GameSessionFile.read(record) == null)
        println("Game session distinguished active, closed, recreated and killed game instances.")
    }
}
