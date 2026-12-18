package app.novaspace.storage

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import java.io.IOException

/**
 * Provisions game folders in a user-selected PUBLIC shared-storage directory.
 * The user selects a NovaSpace folder (recommended: Documents/NovaSpace).
 * The resulting layout is <selected folder>/files/Storage/0/...
 *
 * SAF grants access only to the selected tree. Android still restricts access
 * to other apps' real Android/data and Android/obb directories; these are
 * NovaSpace-managed public folders, not mounts or redirection for a guest process.
 */
class GameStorageManager(private val context: Context) {
    private val prefs = context.getSharedPreferences("public_storage", Context.MODE_PRIVATE)
    private val resolver = context.contentResolver

    data class GamePaths(
        val root: DocumentFile,
        val dataRoot: DocumentFile,
        val obb: DocumentFile,
        val media: DocumentFile,
        val cache: DocumentFile,
        val files: DocumentFile,
        val downloads: DocumentFile,
        val maps: DocumentFile,
        val updates: DocumentFile,
        val temp: DocumentFile,
        val settings: DocumentFile,
        val logs: DocumentFile
    )

    fun hasPublicStorage(): Boolean = prefs.getString(KEY_TREE_URI, null) != null

    fun setPublicStorageTree(uri: Uri) {
        val root = DocumentFile.fromTreeUri(context, uri)
            ?: throw IOException("Selected public folder cannot be opened")
        if (!root.isDirectory || !root.canWrite()) throw IOException("Selected folder is not writable")
        prefs.edit().putString(KEY_TREE_URI, uri.toString()).apply()
    }

    fun publicStorageUri(): Uri? = prefs.getString(KEY_TREE_URI, null)?.let(Uri::parse)

    fun ensureGame(packageName: String): GamePaths {
        requireValidPackage(packageName)
        val treeUri = publicStorageUri()
            ?: throw IOException("Choose a public NovaSpace folder first")
        val selected = DocumentFile.fromTreeUri(context, treeUri)
            ?: throw IOException("Public storage permission is no longer available")

        // Exact requested relative layout: files/Storage/0/
        val filesRoot = directory(selected, "files")
        val storage = directory(filesRoot, "Storage")
        val storageRoot = directory(storage, "0")

        listOf("Alarms", "DCIM", "Documents", "Download", "Movies", "Music",
            "Notifications", "Pictures", "Podcasts", "Ringtones").forEach {
            directory(storageRoot, it)
        }

        val androidRoot = directory(storageRoot, "Android")
        val androidDataRoot = directory(androidRoot, "data")
        val androidObbRoot = directory(androidRoot, "obb")
        val androidMediaRoot = directory(androidRoot, "media")

        val dataRoot = directory(androidDataRoot, packageName)
        val obbRoot = directory(androidObbRoot, packageName)
        val mediaRoot = directory(androidMediaRoot, packageName)
        val cache = directory(dataRoot, "cache")
        val gameFiles = directory(dataRoot, "files")
        val downloads = directory(gameFiles, "Download")
        val maps = directory(gameFiles, "maps")
        val updates = directory(gameFiles, "updates")
        val temp = directory(cache, "temp")
        val settings = directory(gameFiles, "settings")
        val logs = directory(gameFiles, "logs")

        return GamePaths(storageRoot, dataRoot, obbRoot, mediaRoot, cache,
            gameFiles, downloads, maps, updates, temp, settings, logs)
    }

    fun importFile(packageName: String, source: Uri, area: Area, displayName: String): Uri {
        val paths = ensureGame(packageName)
        val base = when (area) {
            Area.OBB -> paths.obb
            Area.MEDIA -> paths.media
            Area.DOWNLOADS -> paths.downloads
            Area.MAPS -> paths.maps
            Area.UPDATES -> paths.updates
            Area.FILES -> paths.files
        }
        val name = safeFileName(displayName)
        base.findFile(name)?.let { if (!it.delete()) throw IOException("Cannot replace existing file") }
        val destination = base.createFile("application/octet-stream", name)
            ?: throw IOException("Cannot create destination file")
        try {
            val input = resolver.openInputStream(source) ?: throw IOException("Cannot open selected file")
            input.use { src ->
                resolver.openOutputStream(destination.uri, "w")?.use { dst ->
                    src.copyTo(dst)
                    dst.flush()
                } ?: throw IOException("Cannot write destination file")
            }
            return destination.uri
        } catch (error: Exception) {
            destination.delete()
            throw error
        }
    }

    fun clearTransient(packageName: String) {
        val cache = ensureGame(packageName).cache
        cache.listFiles().forEach { child -> child.delete() }
        directory(cache, "temp")
    }

    fun listFiles(packageName: String, area: Area): List<DocumentFile> {
        val paths = ensureGame(packageName)
        val dir = when (area) {
            Area.OBB -> paths.obb
            Area.MEDIA -> paths.media
            Area.DOWNLOADS -> paths.downloads
            Area.MAPS -> paths.maps
            Area.UPDATES -> paths.updates
            Area.FILES -> paths.files
        }
        return dir.listFiles().filter { it.isFile }.sortedBy { it.name ?: "" }
    }

    enum class Area { OBB, MEDIA, DOWNLOADS, MAPS, UPDATES, FILES }

    private fun directory(parent: DocumentFile, name: String): DocumentFile {
        require(name.isNotBlank() && name != "." && name != ".." &&
            !name.contains('/') && !name.contains('\\')) { "Invalid directory name" }
        val existing = parent.findFile(name)
        if (existing != null) {
            if (!existing.isDirectory) throw IOException("A file blocks required directory: $name")
            return existing
        }
        return parent.createDirectory(name) ?: throw IOException("Cannot create public directory: $name")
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

    companion object { private const val KEY_TREE_URI = "tree_uri" }
}
