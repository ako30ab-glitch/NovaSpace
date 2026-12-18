package app.novaspace

import android.content.Context
import android.net.Uri
import java.io.File
import top.niunaijun.blackbox.BlackBoxCore

/**
 * Installs both host-selected apps and user-selected APK files into BlackBox user 0.
 * A success result is accepted only after BlackBox confirms the package is installed.
 */
class BlackBoxEngineProvider(context: Context) : EngineProvider {
    private val app = context.applicationContext as NovaApp
    private val isolatedStorage = IsolatedStorage()

    override val badge: Int = R.string.badge_virtual_engine

    override fun installHostApp(packageName: String): Boolean {
        requireEngineReady(packageName)
        require(packageName != app.packageName) { "NovaSpace cannot install itself as a guest." }
        return try {
            isolatedStorage.ensureGame(packageName, USER_ID)
            val core = BlackBoxCore.get()
            if (core.isInstalled(packageName, USER_ID)) return true

            val result = core.installPackageAsUser(packageName, USER_ID)
            verifyInstall(result.success, result.packageName, result.msg, packageName, core)
            app.recordDiagnostic("GUEST_HOST_INSTALL_SUCCESS", "package=$packageName")
            true
        } catch (error: Exception) {
            app.recordDiagnostic("GUEST_HOST_INSTALL_FAILED", "package=$packageName", error)
            throw IllegalStateException("نصب برنامه داخل فضای مجازی انجام نشد: ${error.message ?: "خطای نامشخص"}", error)
        }
    }

    override fun installApk(apkUri: Uri, packageName: String): Boolean {
        requireEngineReady(packageName)
        require(packageName != app.packageName) { "NovaSpace cannot install itself as a guest." }

        val stagedApk = File.createTempFile("novaspace-guest-", ".apk", app.cacheDir)
        try {
            app.contentResolver.openInputStream(apkUri).use { input ->
                requireNotNull(input) { "خواندن فایل APK انتخاب‌شده ممکن نیست." }.use { source ->
                    stagedApk.outputStream().use { target -> source.copyTo(target) }
                }
            }
            require(stagedApk.length() > 0L) { "فایل APK خالی است." }

            val archive = app.packageManager.getPackageArchiveInfo(stagedApk.absolutePath, 0)
                ?: throw IllegalArgumentException("فایل انتخاب‌شده APK معتبر نیست.")
            require(archive.packageName == packageName) {
                "شناسه بسته APK با اطلاعات بررسی‌شده مطابقت ندارد."
            }

            isolatedStorage.ensureGame(packageName, USER_ID)
            val core = BlackBoxCore.get()
            val result = core.installPackageAsUser(stagedApk, USER_ID)
            verifyInstall(result.success, result.packageName, result.msg, packageName, core)
            app.recordDiagnostic("GUEST_APK_INSTALL_SUCCESS", "package=$packageName bytes=${stagedApk.length()}")
            return true
        } catch (error: Exception) {
            app.recordDiagnostic("GUEST_APK_INSTALL_FAILED", "package=$packageName uri=$apkUri", error)
            throw IllegalStateException("نصب APK داخل فضای مجازی ناموفق بود: ${error.message ?: "خطای نامشخص"}", error)
        } finally {
            stagedApk.delete()
        }
    }

    override fun launch(pkg: String): Boolean {
        requireEngineReady(pkg)
        return try {
            val core = BlackBoxCore.get()
            isolatedStorage.ensureGame(pkg, USER_ID)
            if (!core.isInstalled(pkg, USER_ID)) installHostApp(pkg)

            val started = core.launchApk(pkg, USER_ID)
            if (!started) {
                app.recordDiagnostic("GUEST_LAUNCH_REJECTED", "BlackBox returned false for package=$pkg")
            }
            started
        } catch (error: Exception) {
            app.recordDiagnostic("GUEST_ENGINE_ERROR", "package=$pkg", error)
            false
        }
    }

    private fun requireEngineReady(packageName: String) {
        check(app.isBlackBoxReady) {
            app.recordDiagnostic("ENGINE_NOT_READY", "package=$packageName")
            "موتور مجازی هنوز آماده نیست. برنامه را ببندید و دوباره باز کنید."
        }
    }

    private fun verifyInstall(
        success: Boolean,
        resultPackage: String?,
        message: String?,
        expectedPackage: String,
        core: BlackBoxCore
    ) {
        val installed = core.isInstalled(expectedPackage, USER_ID)
        if (!success || resultPackage != expectedPackage || !installed) {
            throw IllegalStateException(
                message ?: "BlackBox install did not confirm package installation " +
                    "(success=$success, resultPackage=$resultPackage, installed=$installed). " +
                    "برنامه ممکن است با معماری ۳۲/۶۴ بیت ناسازگار یا از نوع Split APK باشد."
            )
        }
    }

    companion object {
        private const val USER_ID = 0
    }
}

object EngineProviderRegistry {
    fun create(context: Context): EngineProvider = BlackBoxEngineProvider(context.applicationContext)
}
