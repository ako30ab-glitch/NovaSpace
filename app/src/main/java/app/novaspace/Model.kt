package app.novaspace

import android.content.Context
import android.graphics.drawable.Drawable
import app.novaspace.storage.GameStorageManager

data class AppInfo(val pkg: String, val label: String, val icon: Drawable)

/** Keeps the launcher list and the optional user-selected shared-storage area. */
class AppStore(ctx: Context) {
    private val sp = ctx.getSharedPreferences("space_apps", Context.MODE_PRIVATE)
    val storage = GameStorageManager(ctx)

    private fun read(): Set<String> = HashSet(sp.getStringSet("pkgs", emptySet()) ?: emptySet())
    fun all(): List<String> = read().sorted()

    fun add(pkg: String) {
        storage.ensureGame(pkg)
        sp.edit().putStringSet("pkgs", read() + pkg).apply()
    }

    /** Removing a launcher entry deliberately preserves guest data. */
    fun remove(pkg: String) = sp.edit().putStringSet("pkgs", read() - pkg).apply()
    fun clear() = sp.edit().remove("pkgs").apply()
}

/** Contract used by the launcher; implementations must run apps inside a guest engine. */
interface EngineProvider {
    val badge: Int
    fun launch(pkg: String): Boolean
}

typealias VirtualEngine = EngineProvider

/** The former direct-launch adapter is retained only for explicit fallback testing. */
class StubEngine(private val ctx: Context) : EngineProvider {
    override val badge = R.string.badge_linked
    override fun launch(pkg: String): Boolean {
        val intent = ctx.packageManager.getLaunchIntentForPackage(pkg) ?: return false
        intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(intent)
        return true
    }
}
