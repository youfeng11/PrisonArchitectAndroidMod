package com.paradoxplaza.prisonarchitect.patools

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.os.Process
import android.util.Log
import androidx.annotation.StringRes
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.PrintWriter
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Records import progress without putting archive names or paths in system history. */
@Singleton
internal class ModImportDiagnostics @Inject constructor(@ApplicationContext private val context: Context) {
    class Failure(@StringRes val reason: Int, val details: String)

    private val manager = context.getSystemService(ActivityManager::class.java)
    private val report = File(context.filesDir, "patools-mod-crash.txt")

    init {
        synchronized(ModImportDiagnostics::class.java) {
            if (!handlerInstalled) {
                val previous = Thread.getDefaultUncaughtExceptionHandler()
                if (previous != null) {
                    val device = deviceDetails()
                    Thread.setDefaultUncaughtExceptionHandler { thread, failure ->
                        try {
                            report.bufferedWriter().use { writer ->
                                writer.append(device).append("\nStage: ").append(currentStage)
                                    .append("\nThread: ").append(thread.name).append('\n')
                                PrintWriter(writer).also { failure.printStackTrace(it); it.flush() }
                            }
                        } catch (_: IOException) {
                            // The platform handler must still terminate a failed process.
                        } catch (_: RuntimeException) {
                        } catch (_: OutOfMemoryError) {
                            // System exit history remains available if writing is impossible.
                        } finally {
                            previous.uncaughtException(thread, failure)
                        }
                    }
                    handlerInstalled = true
                }
            }
        }
    }

    fun stage(value: String) {
        currentStage = value
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                manager.setProcessStateSummary((PREFIX + value).toByteArray(Charsets.UTF_8))
            } catch (failure: RuntimeException) {
                // Diagnostics must not turn an otherwise valid import into a failure.
                Log.w(TAG, "Could not record import stage", failure)
            }
        }
    }

    fun complete() = stage("IDLE")

    fun describe(failure: Throwable): String =
        deviceDetails() + "\nStage: $currentStage\n\n" + failure.stackTraceToString()

    fun previousFailure(): Failure? = try {
        readPreviousFailure()
    } catch (failure: IOException) {
        Log.w(TAG, "Could not read previous import failure", failure)
        null
    } catch (failure: RuntimeException) {
        Log.w(TAG, "Could not read process exit history", failure)
        null
    }

    private fun readPreviousFailure(): Failure? {
        val preferences = context.getSharedPreferences("patools-mod-diagnostics", Context.MODE_PRIVATE)
        val seen = preferences.getLong("seenExit", 0)
        val exit = if (Build.VERSION.SDK_INT >= 30) {
            manager.getHistoricalProcessExitReasons(context.packageName, 0, 32).firstOrNull {
                it.processName == "${context.packageName}:patools_mods" && it.timestamp > seen &&
                    (it.reason in CRASH_REASONS || isMemoryLimited(it.description) ||
                        (it.processStateSummary?.toString(Charsets.UTF_8)?.let { state ->
                            state.startsWith(PREFIX) && state != PREFIX + "IDLE"
                        } == true && it.reason !in NORMAL_REASONS))
            }
        } else null
        val javaReport = if (report.isFile) readReport() else ""
        if (exit == null && javaReport.isEmpty()) return null

        val details = buildString {
            append(deviceDetails())
            if (exit != null) {
                val stage = exit.processStateSummary?.toString(Charsets.UTF_8)?.removePrefix(PREFIX) ?: "UNKNOWN"
                append("\nStage: ").append(stage)
                append("\nExit time: ").append(java.util.Date(exit.timestamp))
                append("\nSystem reason: ").append(exit.reason).append("; status: ").append(exit.status)
                append("\nDescription: ").append(exit.description ?: "(none)")
                append("\nPSS/RSS (KiB): ").append(exit.pss).append('/').append(exit.rss)
            }
            if (javaReport.isNotEmpty()) append("\n\n").append(javaReport)
        }
        val reason = when {
            exit?.reason == ApplicationExitInfo.REASON_CRASH_NATIVE -> R.string.mods_error_previous_native_crash
            exit?.reason == ApplicationExitInfo.REASON_LOW_MEMORY ||
                isMemoryLimited(exit?.description) ||
                exit?.description?.contains("mem_pressure", ignoreCase = true) == true ||
                javaReport.contains("java.lang.OutOfMemoryError") -> R.string.mods_error_previous_memory
            else -> R.string.mods_error_previous_exit
        }
        // Consume only after the report is ready for the persistent error dialog.
        if (exit != null) preferences.edit().putLong("seenExit", exit.timestamp).apply()
        if (report.exists() && !report.delete()) Log.w(TAG, "Could not remove consumed crash report")
        return Failure(reason, details)
    }

    private fun readReport(): String = report.inputStream().use { input ->
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(4096)
        var remaining = 64 * 1024
        while (remaining > 0) {
            val count = input.read(buffer, 0, minOf(buffer.size, remaining))
            if (count < 0) break
            output.write(buffer, 0, count)
            remaining -= count
        }
        output.toString(Charsets.UTF_8.name())
    }

    private fun deviceDetails(): String = buildString {
        append("Device: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
        append("\nAndroid: ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT).append(')')
        append("\nTarget SDK: ").append(context.applicationInfo.targetSdkVersion)
        append("\nProcess: ").append(if (Process.is64Bit()) "64-bit" else "32-bit")
        append("\nABIs: ").append(Build.SUPPORTED_ABIS.joinToString())
        append("\nHeap limit (MiB): ").append(Runtime.getRuntime().maxMemory() / (1024 * 1024))
    }

    private companion object {
        // Android 17 reports this limit as REASON_OTHER, including outside an active import.
        fun isMemoryLimited(description: String?) = description?.contains("MemoryLimiter:AnonSwap") == true

        const val TAG = "PAToolsMods"
        const val PREFIX = "PA_IMPORT:"
        @Volatile var currentStage = "IDLE"
        var handlerInstalled = false
        val CRASH_REASONS = setOf(
            ApplicationExitInfo.REASON_CRASH, ApplicationExitInfo.REASON_CRASH_NATIVE,
            ApplicationExitInfo.REASON_ANR, ApplicationExitInfo.REASON_INITIALIZATION_FAILURE,
        )
        val NORMAL_REASONS = setOf(
            ApplicationExitInfo.REASON_USER_REQUESTED, ApplicationExitInfo.REASON_EXIT_SELF,
            ApplicationExitInfo.REASON_PACKAGE_UPDATED, ApplicationExitInfo.REASON_PACKAGE_STATE_CHANGE,
        )
    }
}
