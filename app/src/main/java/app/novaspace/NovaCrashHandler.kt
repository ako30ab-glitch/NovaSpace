package app.novaspace

import android.app.Application
import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Process
import android.util.Log
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Installs in every process that instantiates NovaApplication. */
object NovaCrashHandler {
    @Volatile private var installed = false
    private val lock = Any()

    fun install(context: Context) {
        synchronized(lock) {
            if (installed) return
            val previous = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, error ->
                try {
                    val report = writeReport(context.applicationContext, thread, error)
                    Log.e("NOVA", "Uncaught exception saved: ${report.absolutePath}", error)
                } catch (writeError: Throwable) {
                    Log.e("NOVA", "Could not save crash report", writeError)
                    Log.e("NOVA", "Original uncaught exception", error)
                }
                if (previous != null) {
                    previous.uncaughtException(thread, error)
                } else {
                    Process.killProcess(Process.myPid())
                    kotlin.system.exitProcess(10)
                }
            }
            installed = true
            Log.i("NOVA", "Crash handler installed process=${processName(context)} pid=${Process.myPid()}")
        }
    }

    private fun writeReport(context: Context, thread: Thread, error: Throwable): File {
        val dir = File(context.filesDir, "crash-reports")
        if (!dir.exists() && !dir.mkdirs()) {
            throw IllegalStateException("Cannot create crash report directory: ${dir.absolutePath}")
        }
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.US).format(Date())
        val process = processName(context).replace(Regex("[^A-Za-z0-9_.-]"), "_")
        val file = File(dir, "crash-$stamp-$process.txt")
        val trace = StringWriter()
        error.printStackTrace(PrintWriter(trace))
        file.writeText(buildString {
            appendLine("Nova Space crash report")
            appendLine("timestamp=$stamp")
            appendLine("process=$process")
            appendLine("pid=${Process.myPid()}")
            appendLine("thread=${thread.name}")
            appendLine("manufacturer=${Build.MANUFACTURER}")
            appendLine("model=${Build.MODEL}")
            appendLine("android=${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("appVersion=${appVersion(context)}")
            appendLine()
            append(trace.toString())
        }, Charsets.UTF_8)
        return file
    }

    fun latestReport(context: Context): File? =
        File(context.filesDir, "crash-reports")
            .listFiles { file -> file.isFile && file.name.endsWith(".txt") }
            ?.maxByOrNull { it.lastModified() }

    fun processName(context: Context): String {
        if (Build.VERSION.SDK_INT >= 28) return Application.getProcessName()
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        return manager?.runningAppProcesses
            ?.firstOrNull { it.pid == Process.myPid() }?.processName
            ?: context.packageName
    }

    private fun appVersion(context: Context): String = try {
        @Suppress("DEPRECATION")
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "unknown"
    } catch (_: Exception) {
        "unknown"
    }
}
