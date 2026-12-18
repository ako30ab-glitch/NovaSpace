package app.novaspace

import android.content.Context
import android.graphics.drawable.Drawable
import android.net.Uri
import app.novaspace.storage.GameStorageManager

data class AppInfo(val pkg: String, val label: String, val icon: Drawable)

/** Keeps the launcher list and the optional user-selected shared-storage area. */
class AppStore(ctx: Context) {
    private val context = ctx.applicationContext
    private val sp = context.getSharedPreferences("space_apps", Context.MODE_PRIVATE)
    val storage = GameStorageManager(context)
    private val isolatedStorage = IsolatedStorage()

    private fun read(): Set<String> = HashSet(sp.getStringSet("pkgs", emptySet()) ?: emptySet())
    fun all(): List<String> = read().sorted()

    fun add(pkg: String) {
        val app = context as? NovaApp
        check(app?.isBlackBoxReady == true) { "NovaSpace virtual engine is not ready yet." }
        isolatedStorage.ensureGame(pkg, 0)
        if (storage.hasPublicStorage()) storage.ensureGame(pkg)
        sp.edit().putStringSet("pkgs", read() + pkg).apply()
    }

    /** Removing a launcher entry deliberately preserves guest data. */
    fun remove(pkg: String) = sp.edit().putStringSet("pkgs", read() - pkg).apply()
    fun clear() = sp.edit().remove("pkgs").apply()
}

/** Contract used by the launcher; implementations must run apps inside a guest engine. */
interface EngineProvider {
    val badge: Int
    fun installHostApp(packageName: String): Boolean
    fun installApk(apkUri: Uri, packageName: String): Boolean
    fun launch(pkg: String): Boolean
}

typealias VirtualEngine = EngineProvider

/** The former direct-launch adapter is retained only for explicit fallback testing. */
class StubEngine(private val ctx: Context) : EngineProvider {
    override val badge = R.string.badge_linked
    override fun installHostApp(packageName: String): Boolean = false
    override fun installApk(apkUri: Uri, packageName: String): Boolean = false
    override fun launch(pkg: String): Boolean {
        val intent = ctx.packageManager.getLaunchIntentForPackage(pkg) ?: return false
        intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(intent)
        return true
    }
}
