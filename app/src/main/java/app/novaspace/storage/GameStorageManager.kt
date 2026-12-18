package app.novaspace.storage

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest

/**
 * Per-game storage owned by NovaSpace.
 *
 * IMPORTANT: these folders are a private file area for NovaSpace. They do not,
 * by themselves, redirect a guest app's /data/data, Android/data or OBB access.
 * Guest filesystem redirection requires a real guest runtime and is deliberately
 * not claimed here.
 */
class GameStorageManager(context: Context) {
    private val root = File(context.filesDir, "HEZWIN/Games").canonicalFile
    private val resolver = context.contentResolver

    data class GamePaths(
        val root: File,
        val data: File,
        val files: File,
        val obb: File,
        val downloads: File,
        val maps: File,
        val updates: File,
        val cache: File,
        val temp: File,
        val settings: File,
        val logs: File
    )

    fun ensureGame(packageName: String): GamePaths {
        requireValidPackage(packageName)
        val gameRoot = File(root, directoryName(packageName)).canonicalFile
        requireInsideRoot(gameRoot)
        val paths = GamePaths(
            root = gameRoot,
            data = File(gameRoot, "data"),
            files = File(gameRoot, "files"),
            obb = File(gameRoot, "obb"),
            downloads = File(gameRoot, "downloads"),
            maps = File(gameRoot, "maps"),
            updates = File(gameRoot, "updates"),
            cache = File(gameRoot, "cache"),
            temp = File(gameRoot, "temp"),
            settings = File(gameRoot, "settings"),
            logs = File(gameRoot, "logs")
        )
        listOf(paths.root, paths.data, paths.files, paths.obb, paths.downloads,
            paths.maps, paths.updates, paths.cache, paths.temp, paths.settings,
            paths.logs).forEach {
            if (!it.exists() && !it.mkdirs()) throw IOException("Cannot create storage directory: $it")
            if (!it.isDirectory) throw IOException("Storage path is not a directory: $it")
            requireInsideRoot(it.canonicalFile)
        }
        return paths
    }

    /** Copies a user-selected file into a managed area using a temporary file + rename. */
    fun importFile(packageName: String, source: Uri, area: Area, displayName: String): File {
        val paths = ensureGame(packageName)
        val base = when (area) {
            Area.OBB -> paths.obb
            Area.DOWNLOADS -> paths.downloads
            Area.MAPS -> paths.maps
            Area.UPDATES -> paths.updates
            Area.FILES -> paths.files
        }
        val safeName = safeFileName(displayName)
        val destination = File(base, safeName).canonicalFile
        if (destination.parentFile != base.canonicalFile) throw SecurityException("Invalid destination")
        val temp = File(base, ".$safeName.part").canonicalFile
        if (temp.parentFile != base.canonicalFile) throw SecurityException("Invalid temporary path")
        try {
            val input = resolver.openInputStream(source) ?: throw IOException("Cannot open selected file")
            input.use { src ->
                FileOutputStream(temp).use { dst -> src.copyTo(dst); dst.fd.sync() }
            }
            if (destination.exists() && !destination.delete()) throw IOException("Cannot replace existing file")
            if (!temp.renameTo(destination)) throw IOException("Cannot finalize imported file")
            return destination
        } catch (e: Exception) {
            temp.delete()
            throw e
        }
    }

    /** Safe cleanup for transient cache/temp data only. Never removes game data or OBB. */
    fun clearTransient(packageName: String) {
        val paths = ensureGame(packageName)
        clearChildren(paths.cache)
        clearChildren(paths.temp)
    }

    fun listFiles(packageName: String, area: Area): List<File> {
        val paths = ensureGame(packageName)
        val dir = when (area) {
            Area.OBB -> paths.obb
            Area.DOWNLOADS -> paths.downloads
            Area.MAPS -> paths.maps
            Area.UPDATES -> paths.updates
            Area.FILES -> paths.files
        }
        return dir.listFiles()?.filter { it.isFile }?.sortedBy { it.name } ?: emptyList()
    }

    enum class Area { OBB, DOWNLOADS, MAPS, UPDATES, FILES }

    private fun clearChildren(dir: File) {
        dir.listFiles()?.forEach { child ->
            if (child.isDirectory) child.deleteRecursively() else child.delete()
        }
    }

    private fun requireValidPackage(value: String) {
        require(value.length in 3..255 && value.split('.').size >= 2 &&
            value.split('.').all { part -> part.matches(Regex("[A-Za-z_][A-Za-z0-9_]*")) }) {
            "Invalid Android package name"
        }
    }

    private fun directoryName(packageName: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(packageName.toByteArray(Charsets.UTF_8))
            .take(8).joinToString("") { "%02x".format(it) }
        val readable = packageName.replace('.', '_').take(48)
        return "${readable}_${digest}"
    }

    private fun safeFileName(value: String): String {
        val name = value.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[^A-Za-z0-9._ -]"), "_").trim()
        require(name.isNotBlank() && name != "." && name != ".." && name.length <= 180) {
            "Invalid file name"
        }
        return name
    }

    private fun requireInsideRoot(file: File) {
        val prefix = root.path + File.separator
        if (file != root && !file.path.startsWith(prefix)) {
            throw SecurityException("Storage path escaped NovaSpace game root")
        }
    }
}
