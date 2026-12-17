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
        engineReady = false
        try {
            VirtualCore.get().startup(this)
            VirtualCore.get().waitForEngine()
            engineReady = true
            Log.i("NOVA", "VirtualApp engine initialized; Xposed module loading is removed.")
        } catch (t: Throwable) {
            Log.e("NOVA", "VirtualApp engine initialization failed", t)
        }
        Log.i("NOVA", "Application.onCreate process=${NovaCrashHandler.processName(this)}")
    }

    companion object {
        @Volatile
        var engineReady: Boolean = false
            private set
    }
}
