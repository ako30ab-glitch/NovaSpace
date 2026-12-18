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
import top.niunaijun.blackbox.BlackBoxCore
import top.niunaijun.blackbox.app.configuration.ClientConfiguration

/**
 * Host bootstrap: starts BlackBox and records local process diagnostics.
 * Logs stay in the app-private filesDir/space.log and are never uploaded.
 */
class NovaApp : Application() {
    private var previousHandler: Thread.UncaughtExceptionHandler? = null
    var isBlackBoxReady: Boolean = false
        private set
    lateinit var engineProvider: EngineProvider
        private set

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        runCatching {
            BlackBoxCore.get().doAttachBaseContext(base, object : ClientConfiguration() {
                override fun getHostPackageName(): String = base.packageName
            })
            isBlackBoxReady = true
        }.onFailure { error ->
            recordDiagnostic("BLACKBOX_ATTACH_FAILED", error.message ?: "Unknown initialization error", error)
        }
    }

    override fun onCreate() {
        super.onCreate()
        installCrashHandler()
        recordPreviousProcessExit()

        if (isBlackBoxReady) {
            runCatching { BlackBoxCore.get().doCreate() }
                .onFailure { error ->
                    isBlackBoxReady = false
                    recordDiagnostic("BLACKBOX_CREATE_FAILED", error.message ?: "Unknown initialization error", error)
                }
        }
        engineProvider = EngineProviderRegistry.create(this)
    }

    fun recordDiagnostic(event: String, message: String, error: Throwable? = null) {
        appendLog(event) { out ->
            out.println(message)
            error?.printStackTrace(out)
        }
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
