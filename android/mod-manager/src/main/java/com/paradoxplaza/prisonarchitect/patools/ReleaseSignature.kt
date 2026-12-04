package com.paradoxplaza.prisonarchitect.patools

import android.os.Process
import kotlin.system.exitProcess

internal object ReleaseSignature {
    private external fun nativeEnforce()

    @JvmStatic
    fun enforce() {
        try {
            System.loadLibrary("paguard")
            nativeEnforce()
        } catch (_: LinkageError) {
            exit()
        } catch (_: SecurityException) {
            exit()
        }
    }

    private fun exit(): Nothing {
        Process.killProcess(Process.myPid())
        exitProcess(0)
    }
}
