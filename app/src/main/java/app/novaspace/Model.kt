package app.novaspace

import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable

data class AppInfo(val pkg: String, val label: String, val icon: Drawable)

/** Keeps the list of added apps. */
class AppStore(ctx: Context) {
    private val sp = ctx.getSharedPreferences("space_apps", Context.MODE_PRIVATE)
    private fun read(): Set<String> = HashSet(sp.getStringSet("pkgs", emptySet()) ?: emptySet())
    fun all(): List<String> = read().sorted()
    fun add(pkg: String) = sp.edit().putStringSet("pkgs", read() + pkg).apply()
    fun remove(pkg: String) = sp.edit().putStringSet("pkgs", read() - pkg).apply()
    fun clear() = sp.edit().remove("pkgs").apply()
}

/**
 * Engine abstraction. StubEngine just opens the real app.
 * To get real isolation, implement this interface on top of an open-source
 * virtualization library (see README.md).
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
