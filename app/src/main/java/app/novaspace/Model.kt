package app.novaspace

import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
import app.novaspace.storage.GameStorageManager

data class AppInfo(val pkg: String, val label: String, val icon: Drawable)

/** Keeps the list of added apps and provisions each app in the user-selected public storage tree. */
class AppStore(ctx: Context) {
    private val sp = ctx.getSharedPreferences("space_apps", Context.MODE_PRIVATE)
    val storage = GameStorageManager(ctx)

    private fun read(): Set<String> = HashSet(sp.getStringSet("pkgs", emptySet()) ?: emptySet())
    fun all(): List<String> = read().sorted()

    /** Create storage first; only persist the app in the list if provisioning succeeds. */
    fun add(pkg: String) {
        storage.ensureGame(pkg)
        sp.edit().putStringSet("pkgs", read() + pkg).apply()
    }

    /** Removing a launcher entry deliberately preserves game files to prevent data loss. */
    fun remove(pkg: String) = sp.edit().putStringSet("pkgs", read() - pkg).apply()
    fun clear() = sp.edit().remove("pkgs").apply()
}

/**
 * Engine abstraction. StubEngine just opens the real app.
 * Per-game directories are NovaSpace-owned storage, not guest filesystem redirection.
 */
interface VirtualEngine {
    val badge: Int
    fun launch(pkg: String): Boolean
}

class StubEngine(private val ctx: Context) : VirtualEngine {
    override val badge = R.string.badge_linked
    override fun launch(pkg: String): Boolean {
        val i = ctx.packageManager.getLaunchIntentForPackage(pkg) ?: return false
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(i)
        return true
    }
}
