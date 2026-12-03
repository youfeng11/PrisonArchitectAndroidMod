package com.paradoxplaza.prisonarchitect.patools

import android.app.ActivityManager
import android.content.Context
import android.os.Process
import android.os.SystemClock
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.delay

internal class GameSessions @Inject constructor(@ApplicationContext private val context: Context) {
    private val preferences = context.getSharedPreferences("mod-restart", Context.MODE_PRIVATE)
    private val key get() = preferences.getString("session", null)
    val hasPendingChanges get() = key != null

    fun current() = GameSessionTracker.current(context)

    fun record(session: GameSession?) {
        if (key != session?.key) preferences.edit().putString("session", session?.key).apply()
    }

    fun pending(): GameSession? {
        val saved = key ?: return null
        val active = current()
        if (active?.pendingFor(saved) == true) return active
        record(null)
        return null
    }

    suspend fun stopIfCurrent(confirmed: GameSession): Boolean {
        if (confirmed == pending()) {
            Process.killProcess(confirmed.pid)
            val manager = context.getSystemService(ActivityManager::class.java)
            fun stillRunning() = manager.runningAppProcesses.orEmpty().any {
                it.uid == Process.myUid() && it.processName == context.packageName && it.pid == confirmed.pid
            }
            val deadline = SystemClock.elapsedRealtime() + 2_500
            while (stillRunning() && SystemClock.elapsedRealtime() < deadline) delay(50)
            if (stillRunning()) return false
        }
        return true
    }
}
