package app.novaspace.storage

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * Creates the Android-like shared-storage layout inside NovaSpace's private sandbox:
 * files/Storage/0/Android/{data,obb,media}/<package>.
 *
 * This is a managed directory tree, not an OS-level mount or automatic redirection
 * of a real guest process. Real redirection requires the guest runtime.
 */
class GameStorageManager(context: Context) {
    private val storageRoot = File(context.filesDir, "Storage/0").canonicalFile
    private val resolver = context.contentResolver

    data class GamePaths(
        val root: File,
        val dataRoot: File,
        val obb: File,
        val media: File,
        val cache: File,
        val files: File,
        val downloads: File,
        val maps: File,
        val updates: File,
        val temp: File,
        val settings: File,
        val logs: File
    )

    fun ensureGame(packageName: String): GamePaths {
        requireValidPackage(packageName)
        ensureDirectory(storageRoot)

        // Create the complete shared-storage skeleton first, including the
        // Android category roots. mkdirs() is not relied on implicitly here:
        // each required parent is validated as a directory.
        listOf(
            "Alarms", "DCIM", "Documents", "Download", "Movies", "Music",
            "Notifications", "Pictures", "Podcasts", "Ringtones"
        ).forEach { ensureDirectory(File(storageRoot, it)) }

        val androidRoot = File(storageRoot, "Android")
        ensureDirectory(androidRoot)
        val androidDataRoot = File(androidRoot, "data")
        val androidObbRoot = File(androidRoot, "obb")
        val androidMediaRoot = File(androidRoot, "media")
        listOf(androidDataRoot, androidObbRoot, androidMediaRoot).forEach(::ensureDirectory)

        // Package-specific directories are isolated by the exact Android package name.
        val dataRoot = safeChild(androidDataRoot, packageName)
        val obbRoot = safeChild(androidObbRoot, packageName)
        val mediaRoot = safeChild(androidMediaRoot, packageName)

        val cache = File(dataRoot, "cache")
        val files = File(dataRoot, "files")
        val downloads = File(files, "Download")
        val maps = File(files, "maps")
        val updates = File(files, "updates")
        val temp = File(cache, "temp")
        val settings = File(files, "settings")
        val logs = File(files, "logs")

        listOf(dataRoot, obbRoot, mediaRoot, cache, files, downloads, maps,
            updates, temp, settings, logs).forEach(::ensureDirectory)

        return GamePaths(storageRoot, dataRoot, obbRoot, mediaRoot, cache, files,
            downloads, maps, updates, temp, settings, logs)
    }

    fun importFile(packageName: String, source: Uri, area: Area, displayName: String): File {
        val paths = ensureGame(packageName)
        val base = when (area) {
            Area.OBB -> paths.obb
            Area.MEDIA -> paths.media
            Area.DOWNLOADS -> paths.downloads
            Area.MAPS -> paths.maps
            Area.UPDATES -> paths.updates
            Area.FILES -> paths.files
        }
        val safeName = safeFileName(displayName)
        val destination = File(base, safeName).canonicalFile
        requireDirectChild(base, destination)
        val temporary = File(base, ".$safeName.part").canonicalFile
        requireDirectChild(base, temporary)

        try {
            val input = resolver.openInputStream(source) ?: throw IOException("Cannot open selected file")
            input.use { src ->
                FileOutputStream(temporary).use { dst ->
                    src.copyTo(dst)
                    dst.fd.sync()
                }
            }
            if (destination.exists() && !destination.delete()) throw IOException("Cannot replace existing file")
            if (!temporary.renameTo(destination)) throw IOException("Cannot finalize imported file")
            return destination
        } catch (error: Exception) {
            temporary.delete()
            throw error
        }
    }

    /** Removes transient cache/temp contents only; preserves data, OBB and media. */
    fun clearTransient(packageName: String) {
        val paths = ensureGame(packageName)
        clearChildren(paths.cache)
        ensureDirectory(paths.temp)
    }

    fun listFiles(packageName: String, area: Area): List<File> {
        val paths = ensureGame(packageName)
        val dir = when (area) {
            Area.OBB -> paths.obb
            Area.MEDIA -> paths.media
            Area.DOWNLOADS -> paths.downloads
            Area.MAPS -> paths.maps
            Area.UPDATES -> paths.updates
            Area.FILES -> paths.files
        }
        return dir.listFiles()?.filter { it.isFile }?.sortedBy { it.name } ?: emptyList()
    }

    enum class Area { OBB, MEDIA, DOWNLOADS, MAPS, UPDATES, FILES }

    private fun safeChild(parent: File, vararg segments: String): File {
        var current = parent
        segments.forEach { segment ->
            require(segment.isNotBlank() && segment != "." && segment != ".." &&
                !segment.contains('/') && !segment.contains('\\')) { "Invalid path segment" }
            current = File(current, segment)
        }
        return current.canonicalFile.also(::requireInsideStorage)
    }

    private fun ensureDirectory(dir: File) {
        val canonical = dir.canonicalFile
        requireInsideStorage(canonical)
        if (!canonical.exists() && !canonical.mkdirs()) throw IOException("Cannot create directory: $canonical")
        if (!canonical.isDirectory) throw IOException("Storage path is not a directory: $canonical")
        requireInsideStorage(canonical)
    }

    private fun clearChildren(dir: File) {
        dir.listFiles()?.forEach { child ->
            if (child.isDirectory) child.deleteRecursively() else child.delete()
        }
    }

    private fun requireValidPackage(value: String) {
        require(value.length in 3..255 && value.split('.').size >= 2 &&
            value.split('.').all { it.matches(Regex("[A-Za-z_][A-Za-z0-9_]*")) }) {
            "Invalid Android package name"
        }
    }

    private fun safeFileName(value: String): String {
        val name = value.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[^A-Za-z0-9._ -]"), "_").trim()
        require(name.isNotBlank() && name != "." && name != ".." && name.length <= 180) {
            "Invalid file name"
        }
        return name
    }

    private fun requireDirectChild(parent: File, child: File) {
        if (child.parentFile?.canonicalFile != parent.canonicalFile) {
            throw SecurityException("Destination escaped package directory")
        }
        requireInsideStorage(child)
    }

    private fun requireInsideStorage(file: File) {
        val prefix = storageRoot.path + File.separator
        if (file != storageRoot && !file.path.startsWith(prefix)) {
            throw SecurityException("Storage path escaped NovaSpace Storage/0")
        }
    }
}
