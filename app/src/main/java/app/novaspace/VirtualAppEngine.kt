package app.novaspace

import android.content.Context
import android.util.Log
import com.lody.virtual.client.core.VirtualCore
import com.lody.virtual.client.ipc.VActivityManager

/**
 * Installs the selected host APK into VirtualApp's private guest package space,
 * then starts its launcher activity in virtual user 0.
 */
class RealVirtualEngine(private val context: Context) : VirtualEngine {
    override val badge: Int = R.string.badge_virtual

    override fun launch(pkg: String): Boolean {
        return try {
            val hostInfo = context.packageManager.getApplicationInfo(pkg, 0)
            val apkPath = hostInfo.sourceDir
            val result = VirtualCore.get().installPackage(apkPath, 0)
            if (!result.isSuccess) {
                Log.e(TAG, "Guest install failed for $pkg: ${result.error}")
                return false
            }

            val launchIntent = VirtualCore.get().getLaunchIntent(pkg, USER_ID)
            if (launchIntent == null) {
                Log.e(TAG, "No guest launcher activity found for $pkg")
                return false
            }
            val startResult = VActivityManager.get().startActivity(launchIntent, USER_ID)
            Log.i(TAG, "Virtual guest launch requested for $pkg; result=$startResult")
            true
        } catch (t: Throwable) {
            Log.e(TAG, "Virtual guest launch failed for $pkg", t)
            false
        }
    }

    companion object {
        private const val TAG = "NOVA-ENGINE"
        private const val USER_ID = 0
    }
}
