package app.novaspace

import java.io.File
import java.io.IOException
import top.niunaijun.blackbox.core.env.BEnvironment

/**
 * Provisions directories at BlackBox's actual guest filesystem roots.
 *
 * BlackBox's BEnvironment and its filesystem/storage hooks resolve guest
 * /data/user and /storage/emulated paths into these app-private virtual roots.
 * This is distinct from the optional SAF export folder in GameStorageManager.
 */
class IsolatedStorage {
    data class GuestPaths(
        val privateData: File,
        val deviceProtectedData: File,
        val privateFiles: File,
        val privateCache: File,
        val externalData: File,
        val externalFiles: File,
        val externalCache: File,
        val obb: File,
        val downloads: File,
        val maps: File,
        val updates: File,
        val temp: File,
        val settings: File,
        val logs: File
    )

    fun ensureGame(packageName: String, userId: Int = 0): GuestPaths {
        requireValidPackage(packageName)
        BEnvironment.load()

        val privateData = BEnvironment.getDataDir(packageName, userId)
        val deviceProtectedData = BEnvironment.getDeDataDir(packageName, userId)
        val privateFiles = BEnvironment.getDataFilesDir(packageName, userId)
        val privateCache = BEnvironment.getDataCacheDir(packageName, userId)

        val externalData = BEnvironment.getExternalDataDir(packageName, userId)
        val externalFiles = BEnvironment.getExternalDataFilesDir(packageName, userId)
        val externalCache = BEnvironment.getExternalDataCacheDir(packageName, userId)
        val obb = BEnvironment.getExternalObbDir(packageName, userId)

        val downloads = File(externalFiles, "Download")
        val maps = File(externalFiles, "maps")
        val updates = File(externalFiles, "updates")
        val temp = File(externalCache, "temp")
        val settings = File(externalFiles, "settings")
        val logs = File(externalFiles, "logs")

        listOf(
            privateData, deviceProtectedData, privateFiles, privateCache,
            externalData, externalFiles, externalCache, obb,
            downloads, maps, updates, temp, settings, logs
        ).forEach(::ensureDirectory)

        return GuestPaths(
            privateData, deviceProtectedData, privateFiles, privateCache,
            externalData, externalFiles, externalCache, obb,
            downloads, maps, updates, temp, settings, logs
        )
    }

    private fun ensureDirectory(directory: File) {
        if (!directory.exists() && !directory.mkdirs()) {
            throw IOException("Cannot create guest storage directory: ${directory.absolutePath}")
        }
        if (!directory.isDirectory) {
            throw IOException("Guest storage path is not a directory: ${directory.absolutePath}")
        }
    }

    private fun requireValidPackage(value: String) {
        require(value.length in 3..255 && value.split('.').size >= 2 &&
            value.split('.').all { it.matches(Regex("[A-Za-z_][A-Za-z0-9_]*")) }) {
            "Invalid Android package name"
        }
    }
}
