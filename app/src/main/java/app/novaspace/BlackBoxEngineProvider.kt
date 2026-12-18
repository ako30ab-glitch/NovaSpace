package app.novaspace

import android.content.Context
import top.niunaijun.blackbox.BlackBoxCore

/**
 * Installs a host-installed package into BlackBox user 0, then starts its guest copy.
 * The real guest data roots are provided by BlackBox's BEnvironment.
 */
class BlackBoxEngineProvider(context: Context) : EngineProvider {
    private val app = context.applicationContext as NovaApp
    private val isolatedStorage = IsolatedStorage()

    override val badge: Int = R.string.badge_virtual_engine

    override fun installApk(apkUri: android.net.Uri, packageName: String): Boolean {
        if (!app.isBlackBoxReady) {
            app.recordDiagnostic("ENGINE_NOT_READY", "Cannot install guest APK; package=$packageName")
            return false
        }
        if (packageName == app.packageName) {
            app.recordDiagnostic("GUEST_INSTALL_REJECTED", "Refusing to install NovaSpace inside itself")
            return false
        }
        return runCatching {
            isolatedStorage.ensureGame(packageName, USER_ID)
            val result = BlackBoxCore.get().installPackageAsUser(apkUri, USER_ID)
            if (!result.success) {
                app.recordDiagnostic(
                    "GUEST_INSTALL_FAILED",
                    "package=$packageName message=${result.msg ?: "unknown install error"}"
                )
                false
            } else {
                true
            }
        }.getOrElse { error ->
            app.recordDiagnostic("GUEST_INSTALL_ERROR", "package=$packageName", error)
            false
        }
    }

    override fun launch(pkg: String): Boolean {
        if (!app.isBlackBoxReady) {
            app.recordDiagnostic("ENGINE_NOT_READY", "BlackBox initialization is not ready; package=$pkg")
            return false
        }

        return runCatching {
            isolatedStorage.ensureGame(pkg, USER_ID)
            val core = BlackBoxCore.get()

            if (!core.isInstalled(pkg, USER_ID)) {
                val result = core.installPackageAsUser(pkg, USER_ID)
                if (!result.success) {
                    app.recordDiagnostic(
                        "GUEST_INSTALL_FAILED",
                        "package=$pkg message=${result.msg ?: "unknown install error"}"
                    )
                    return false
                }
            }

            val started = core.launchApk(pkg, USER_ID)
            if (!started) app.recordDiagnostic("GUEST_LAUNCH_REJECTED", "BlackBox did not start package=$pkg")
            started
        }.getOrElse { error ->
            app.recordDiagnostic("GUEST_ENGINE_ERROR", "package=$pkg", error)
            false
        }
    }

    companion object {
        private const val USER_ID = 0
    }
}

object EngineProviderRegistry {
    fun create(context: Context): EngineProvider = BlackBoxEngineProvider(context.applicationContext)
}
