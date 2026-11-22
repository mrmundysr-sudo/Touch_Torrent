package com.mundymorning.touchtorrent

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import java.io.File

/**
 * Developer diagnostics: saves the last uncaught Java/Kotlin exception to a file and reports how the previous
 * process ended (Android's exit-reason history, which also reveals native crashes). Shown on the test screen.
 */
object CrashReporter {
    private fun file(context: Context) = File(context.filesDir, "last_crash.txt")

    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                file(app).writeText("Thread: ${thread.name}\n" + throwable.stackTraceToString().take(6000))
            } catch (_: Throwable) {
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    /** Returns a human-readable description of the last crash information, or null if there is none. */
    fun read(context: Context): String? {
        val parts = mutableListOf<String>()
        val f = file(context)
        if (f.exists()) parts += "Last uncaught exception:\n" + f.readText()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
                val abnormal = am.getHistoricalProcessExitReasons(context.packageName, 0, 5)
                    .filter { it.reason != ApplicationExitInfo.REASON_USER_REQUESTED && it.reason != ApplicationExitInfo.REASON_EXIT_SELF }
                    .take(2)
                for (info in abnormal) {
                    val ageSec = (System.currentTimeMillis() - info.timestamp) / 1000
                    parts += "Previous process exit ${ageSec}s ago: reason=${reasonName(info.reason)} status=${info.status} " +
                        "importance=${info.importance} (100=foreground, 125=foreground service, 400+=background) " +
                        "rss=${info.rss / 1024}MB pss=${info.pss / 1024}MB description=${info.description}"
                }
            } catch (_: Throwable) {
            }
        }
        if (parts.isEmpty()) return null
        val crumbs = Breadcrumbs.tail(context, 40)
        if (crumbs.isNotEmpty()) parts += "Recent events:\n" + crumbs.joinToString("\n")
        val engineEvents = EventLog.tail(context, 40)
        if (engineEvents.isNotEmpty()) parts += "Engine events:\n" + engineEvents.joinToString("\n")
        return parts.joinToString("\n\n")
    }

    fun clear(context: Context) {
        file(context).delete()
        Breadcrumbs.clear(context)
    }

    private fun reasonName(reason: Int): String = when (reason) {
        ApplicationExitInfo.REASON_CRASH -> "CRASH (Java)"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "CRASH_NATIVE"
        ApplicationExitInfo.REASON_ANR -> "ANR"
        ApplicationExitInfo.REASON_SIGNALED -> "SIGNALED"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "LOW_MEMORY"
        ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "DEPENDENCY_DIED"
        ApplicationExitInfo.REASON_OTHER -> "OTHER"
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "INITIALIZATION_FAILURE"
        ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "PERMISSION_CHANGE"
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "EXCESSIVE_RESOURCE_USAGE"
        else -> "code $reason"
    }
}
