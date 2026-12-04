package com.paradoxplaza.prisonarchitect.patools

import android.app.Activity
import android.content.Context
import android.os.Process
import android.os.SystemClock
import android.util.Log
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile

// The patched game calls the two static methods in its main process.
// The mod manager reads the lease from its separate :patools_mods process.
internal object GameSessionTracker {
    private var owner: Activity? = null
    private var lease: RandomAccessFile? = null

    private fun path(context: Context) = File(context.filesDir, "patools-game-session")

    @JvmStatic
    fun onGameStart(activity: Activity) {
        if (owner === activity) return
        close()
        try {
            lease = GameSessionFile.hold(path(activity), GameSession(Process.myPid(), SystemClock.elapsedRealtimeNanos()))
            owner = activity
        } catch (failure: IOException) {
            Log.w("PAGameSession", "Cannot publish game session", failure)
        }
    }

    @JvmStatic
    fun onGameDestroy(activity: Activity) {
        if (owner !== activity) return
        close()
        // SDL clears its Java fields, but the v49 native engine is not safe to initialize twice.
        // Task dismissal finishes the game; ordinary backgrounding does not reach this branch.
        if (activity.isFinishing && !activity.isChangingConfigurations) {
            Log.i("PAGameSession", "Game task finished; releasing native process")
            Process.killProcess(Process.myPid())
        }
    }

    private fun close() {
        try {
            lease?.close()
        } catch (failure: IOException) {
            Log.w("PAGameSession", "Cannot close game session", failure)
        } finally {
            lease = null
            owner = null
        }
    }

    fun current(context: Context): GameSession? = try {
        GameSessionFile.read(path(context))
    } catch (failure: IOException) {
        Log.w("PAGameSession", "Cannot read game session", failure)
        null
    }
}
