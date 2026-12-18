package app.novaspace

import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.os.Process
import java.io.PrintWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Host application bootstrap.
 *
 * The local space.log records uncaught Java/Kotlin crashes and (on Android 11+)
 * the OS-reported reason for the previous process exit. It never uploads logs.
 */
class NovaApp : Application() {
    private var previousHandler: Thread.UncaughtExceptionHandler? = null

    override fun onCreate() {
        super.onCreate()
        installCrashHandler()
        recordPreviousProcessExit()
    }

    private fun installCrashHandler() {
        previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            appendLog("UNCAUGHT_EXCEPTION") { out ->
                out.println("thread=${thread.name}")
                error.printStackTrace(out)
            }
            val fallback = previousHandler
            if (fallback != null) {
                fallback.uncaughtException(thread, error)
            } else {
                Process.killProcess(Process.myPid())
                kotlin.system.exitProcess(10)
            }
        }
    }

    private fun recordPreviousProcessExit() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        runCatching {
            val prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val lastRecorded = prefs.getLong(KEY_LAST_EXIT, 0L)
            val manager = getSystemService(ACTIVITY_SERVICE) as ActivityManager
            val exits = manager.getHistoricalProcessExitReasons(packageName, 0, 10)
            val newExits = exits.filter { it.timestamp > lastRecorded }.sortedBy { it.timestamp }
            if (newExits.isEmpty()) return
            newExits.forEach { info ->
                appendLog("PROCESS_EXIT") { out ->
                    out.println("timestamp=${formatTime(info.timestamp)}")
                    out.println("reason=${reasonName(info.reason)} (${info.reason})")
                    out.println("status=${info.status}")
                    out.println("importance=${info.importance}")
                    out.println("pid=${info.pid}")
                    out.println("pssKb=${info.pss}")
                    out.println("rssKb=${info.rss}")
                    info.description?.let { out.println("description=$it") }
                }
            }
            prefs.edit().putLong(KEY_LAST_EXIT, newExits.maxOf { it.timestamp }).apply()
        }
    }

    private inline fun appendLog(event: String, body: (PrintWriter) -> Unit) {
        synchronized(LOG_LOCK) {
            runCatching {
                openFileOutput(LOG_FILE, MODE_APPEND).bufferedWriter().use { writer ->
                    PrintWriter(writer).use { out ->
                        out.println()
                        out.println("===== $event | ${formatTime(System.currentTimeMillis())} =====")
                        body(out)
                        out.flush()
                    }
                }
            }
        }
    }

    private fun reasonName(reason: Int): String = when (reason) {
        ApplicationExitInfo.REASON_ANR -> "ANR"
        ApplicationExitInfo.REASON_CRASH -> "CRASH"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "NATIVE_CRASH"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "LOW_MEMORY"
        ApplicationExitInfo.REASON_EXIT_SELF -> "EXIT_SELF"
        ApplicationExitInfo.REASON_SIGNALED -> "SIGNALED"
        ApplicationExitInfo.REASON_USER_REQUESTED -> "USER_REQUESTED"
        ApplicationExitInfo.REASON_USER_STOPPED -> "USER_STOPPED"
        ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "DEPENDENCY_DIED"
        ApplicationExitInfo.REASON_OTHER -> "OTHER"
        else -> "UNKNOWN"
    }

    private fun formatTime(time: Long): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS Z", Locale.US).format(Date(time))

    companion object {
        const val LOG_FILE = "space.log"
        private const val PREFS = "space_crash_log"
        private const val KEY_LAST_EXIT = "last_recorded_exit"
        private val LOG_LOCK = Any()
    }
}
