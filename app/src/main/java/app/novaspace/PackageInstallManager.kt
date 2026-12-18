package app.novaspace

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.content.pm.PackageInstaller
import java.io.File

data class ApkMetadata(
    val packageName: String,
    val label: String,
    val versionName: String?,
    val versionCode: Long,
    val requestedPermissions: List<String>
) {
    fun summary(): String = buildString {
        append("Package: ").append(packageName)
        append("\nVersion: ").append(versionName ?: "unknown")
        append("\nVersion code: ").append(versionCode)
        if (requestedPermissions.isNotEmpty()) {
            append("\n\nRequested permissions:")
            requestedPermissions.take(12).forEach { append("\n• ").append(it) }
            if (requestedPermissions.size > 12) append("\n… and ").append(requestedPermissions.size - 12).append(" more")
        } else {
            append("\n\nNo manifest permissions declared.")
        }
    }
}

/**
 * Inspects an APK selected through the Storage Access Framework and installs it
 * through Android PackageInstaller. Android still controls confirmation and policy.
 */
data class InstalledPackageMetadata(
    val packageName: String,
    val label: String,
    val versionName: String?,
    val versionCode: Long,
    val minSdk: Int,
    val targetSdk: Int,
    val firstInstallTime: Long,
    val lastUpdateTime: Long,
    val requestedPermissions: List<String>
)

object PackageInstallManager {
    fun installedDetails(context: Context, packageName: String): InstalledPackageMetadata {
        val pm = context.packageManager
        val flags = PackageManager.GET_PERMISSIONS
        val info = if (Build.VERSION.SDK_INT >= 33) {
            pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(packageName, flags)
        }
        val app = requireNotNull(info.applicationInfo) { "Installed package metadata is missing." }
        return InstalledPackageMetadata(
            packageName = info.packageName,
            label = pm.getApplicationLabel(app).toString(),
            versionName = info.versionName,
            versionCode = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            },
            minSdk = app.minSdkVersion,
            targetSdk = app.targetSdkVersion,
            firstInstallTime = info.firstInstallTime,
            lastUpdateTime = info.lastUpdateTime,
            requestedPermissions = info.requestedPermissions?.toList() ?: emptyList()
        )
    }

    fun inspect(context: Context, uri: Uri): ApkMetadata {
        val temp = File.createTempFile("novaspace-inspect-", ".apk", context.cacheDir)
        try {
            context.contentResolver.openInputStream(uri).use { input ->
                requireNotNull(input) { "Cannot read the selected APK." }.use { source ->
                    temp.outputStream().use { target -> source.copyTo(target) }
                }
            }
            val pm = context.packageManager
            val flags = PackageManager.GET_PERMISSIONS
            val info: PackageInfo = if (Build.VERSION.SDK_INT >= 33) {
                pm.getPackageArchiveInfo(temp.absolutePath, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(temp.absolutePath, flags)
            } ?: throw IllegalArgumentException("The selected file is not a valid APK.")
            val appInfo = requireNotNull(info.applicationInfo) { "APK application metadata is missing." }
            appInfo.sourceDir = temp.absolutePath
            appInfo.publicSourceDir = temp.absolutePath
            return ApkMetadata(
                packageName = info.packageName,
                label = pm.getApplicationLabel(appInfo).toString(),
                versionName = info.versionName,
                versionCode = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else {
                    @Suppress("DEPRECATION")
                    info.versionCode.toLong()
                },
                requestedPermissions = info.requestedPermissions?.toList() ?: emptyList()
            )
        } finally {
            temp.delete()
        }
    }

    fun install(context: Context, uri: Uri, metadata: ApkMetadata) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(metadata.packageName)
        val sessionId = installer.createSession(params)
        try {
            installer.openSession(sessionId).use { session ->
                session.openWrite("base.apk", 0, -1).use { output ->
                    context.contentResolver.openInputStream(uri).use { input ->
                        requireNotNull(input) { "Cannot reopen the selected APK." }.use { source ->
                            source.copyTo(output)
                        }
                    }
                    session.fsync(output)
                }
                val callback = Intent(context, InstallStatusReceiver::class.java)
                    .setAction(InstallStatusReceiver.ACTION_INSTALL_STATUS)
                    .putExtra(InstallStatusReceiver.EXTRA_PACKAGE_NAME, metadata.packageName)
                val pending = PendingIntent.getBroadcast(
                    context,
                    sessionId,
                    callback,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                )
                session.commit(pending.intentSender)
            }
        } catch (error: Exception) {
            runCatching { installer.abandonSession(sessionId) }
            throw error
        }
    }
}
