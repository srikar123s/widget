package com.srikar.screenlock

import android.content.Context
import android.util.Log
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Thread-safe, crash-proof, privacy-safe crash and lifecycle diagnostics tracker.
 *
 * Strictly records:
 * - Timestamps and service lifecycle events (CREATED, CONNECTED, UNBOUND, DESTROYED).
 * - Exception class names and stack traces if an uncaught crash occurs.
 *
 * Strictly DOES NOT record:
 * - Accessibility events, window contents, keystrokes, personal data, or network activity.
 */
object CrashDiagnostics {

    private const val TAG = "ScreenLockDiag"
    private const val MAX_RECENT_EVENTS = 25
    private const val LOG_FILE_NAME = "service_diagnostics.log"

    private val recentEvents = ConcurrentLinkedQueue<String>()
    private val timestampFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS").withZone(ZoneId.systemDefault())
    private val isInitialized = AtomicBoolean(false)

    fun init(context: Context) {
        if (!isInitialized.compareAndSet(false, true)) return

        try {
            val appContext = context.applicationContext ?: context
            val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                recordCrash(appContext, thread, throwable)
                defaultHandler?.uncaughtException(thread, throwable)
            }
            logEvent(appContext, "PROCESS_INITIALIZED (pid=${android.os.Process.myPid()})")
        } catch (_: Throwable) {
            // Diagnostics must never crash the hosting service or activity.
        }
    }

    fun logEvent(context: Context?, event: String) {
        try {
            val timestamp = timestampFormatter.format(Instant.now())
            val entry = "[$timestamp] $event"
            try {
                Log.i(TAG, entry)
            } catch (_: Throwable) {
                // Unit test environment where android.util.Log may not be mocked cleanly
            }

            recentEvents.add(entry)
            while (recentEvents.size > MAX_RECENT_EVENTS) {
                recentEvents.poll()
            }

            val filesDir = context?.applicationContext?.filesDir ?: context?.filesDir
            if (filesDir != null) {
                val file = File(filesDir, LOG_FILE_NAME)
                file.appendText("$entry\n")
                if (file.length() > 64 * 1024) {
                    val lines = file.readLines()
                    if (lines.size > 100) {
                        file.writeText(lines.takeLast(50).joinToString("\n") + "\n")
                    }
                }
            }
        } catch (_: Throwable) {
            // Never allow diagnostics logging to throw into AccessibilityService callbacks.
        }
    }

    private fun recordCrash(context: Context, thread: Thread, throwable: Throwable) {
        try {
            val timestamp = timestampFormatter.format(Instant.now())
            val crashLog = StringBuilder()
                .append("=== UNCAUGHT EXCEPTION ===\n")
                .append("Time: ").append(timestamp).append("\n")
                .append("Thread: ").append(thread.name).append(" (id=").append(thread.id).append(")\n")
                .append("Exception: ").append(throwable.javaClass.name).append(": ").append(throwable.message).append("\n")
                .append("Stack trace:\n")
                .append(Log.getStackTraceString(throwable))
                .append("==========================\n")
                .toString()

            try {
                Log.e(TAG, crashLog)
            } catch (_: Throwable) {
            }

            val file = File(context.filesDir, LOG_FILE_NAME)
            file.appendText(crashLog)
        } catch (_: Throwable) {
        }
    }

    fun getRecentEvents(): List<String> = recentEvents.toList()

    fun getDiagnosticsLog(context: Context): String {
        return try {
            val file = File(context.filesDir, LOG_FILE_NAME)
            if (file.exists()) file.readText() else "No diagnostic logs recorded yet."
        } catch (e: Exception) {
            "Failed to read diagnostic logs: ${e.message}"
        }
    }

    fun clearLogs(context: Context) {
        try {
            recentEvents.clear()
            val file = File(context.filesDir, LOG_FILE_NAME)
            if (file.exists()) file.delete()
        } catch (_: Throwable) {
        }
    }
}
