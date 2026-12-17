package app.novaspace

import android.app.Application
import android.content.Context
import android.util.Log

class NovaApplication : Application() {
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        NovaCrashHandler.install(base)
        Log.i("NOVA", "Application.attachBaseContext process=${NovaCrashHandler.processName(base)}")
    }

    override fun onCreate() {
        super.onCreate()
        NovaCrashHandler.install(this)
        Log.i("NOVA", "Application.onCreate process=${NovaCrashHandler.processName(this)}")
    }
}
