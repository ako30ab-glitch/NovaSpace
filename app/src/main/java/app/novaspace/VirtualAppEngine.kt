package app.novaspace

import android.content.Context
import android.util.Log
import com.lody.virtual.client.core.VirtualCore
import com.lody.virtual.client.ipc.VActivityManager
import java.io.File

/**
 * Installs the complete host APK set (base + split APKs) into VirtualApp,
 * then starts its launcher activity in virtual user 0.
 */
class RealVirtualEngine(private val context: Context) : VirtualEngine {
    override val badge: Int = R.string.badge_virtual

    override fun launch(pkg: String): Boolean {
        return try {
            if (!NovaApplication.engineReady) {
                Log.e(TAG, "VirtualApp engine is not ready; refusing guest launch for $pkg")
                return false
            }

            val hostInfo = context.packageManager.getApplicationInfo(pkg, 0)
            val splitPaths = hostInfo.splitSourceDirs.orEmpty()
            val installPath = if (splitPaths.isEmpty()) {
                hostInfo.sourceDir
            } else {
                val stagingDir = File(context.getDir(STAGING_DIR, Context.MODE_PRIVATE), pkg)
                if (!stagingDir.exists() && !stagingDir.mkdirs()) {
                    error("Unable to create APK staging directory: ${stagingDir.absolutePath}")
                }

                File(hostInfo.sourceDir).copyTo(File(stagingDir, "base.apk"), overwrite = true)
                val splitNames = hostInfo.splitNames.orEmpty()
                splitPaths.forEachIndexed { index, splitPath ->
                    val rawName = splitNames.getOrNull(index)?.takeIf { it.isNotBlank() }
                        ?: "split_$index"
                    val safeName = rawName.replace(Regex("[^A-Za-z0-9._-]"), "_")
                    File(splitPath).copyTo(File(stagingDir, "$safeName.apk"), overwrite = true)
                }
                Log.i(TAG, "Staged base APK and ${splitPaths.size} split APKs for $pkg")
                stagingDir.absolutePath
            }

            val result = VirtualCore.get().installPackage(installPath, 0)
            if (!result.isSuccess) {
                Log.e(TAG, "Guest install failed for $pkg from $installPath: ${result.error}")
                return false
            }

            val launchIntent = VirtualCore.get().getLaunchIntent(pkg, USER_ID)
            if (launchIntent == null) {
                Log.e(TAG, "No guest launcher activity found for $pkg after install")
                return false
            }

            val startResult = VActivityManager.get().startActivity(launchIntent, USER_ID)
            val started = startResult >= 0
            if (started) {
                Log.i(TAG, "Virtual guest launch accepted for $pkg; result=$startResult")
            } else {
                Log.e(TAG, "Virtual guest launch rejected for $pkg; result=$startResult")
            }
            started
        } catch (t: Throwable) {
            Log.e(TAG, "Virtual guest launch failed for $pkg", t)
            false
        }
    }

    companion object {
        private const val TAG = "NOVA-ENGINE"
        private const val USER_ID = 0
        private const val STAGING_DIR = "guest_apk_staging"
    }
}
