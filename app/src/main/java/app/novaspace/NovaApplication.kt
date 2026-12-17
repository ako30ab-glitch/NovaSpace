package app.novaspace

import android.app.Application
import android.content.Context
import android.util.Log
import com.lody.virtual.client.core.VirtualCore

class NovaApplication : Application() {
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        NovaCrashHandler.install(base)
        Log.i("NOVA", "Application.attachBaseContext process=${NovaCrashHandler.processName(base)}")
    }

    override fun onCreate() {
        super.onCreate()
        NovaCrashHandler.install(this)
        try {
            // Xposed implementation remains in the source tree, but stays disabled.
            getFileStreamPath(".disable_xposed").apply {
                if (!exists()) createNewFile()
            }
            VirtualCore.get().startup(this)
            if (VirtualCore.get().isMainProcess) {
                VirtualCore.get().waitForEngine()
            }
            Log.i("NOVA", "VirtualApp engine initialized; xposed disabled.")
        } catch (t: Throwable) {
            Log.e("NOVA", "VirtualApp engine initialization failed", t)
        }
        Log.i("NOVA", "Application.onCreate process=${NovaCrashHandler.processName(this)}")
    }
}
