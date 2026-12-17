package app.novaspace

import android.content.Context
import android.graphics.drawable.Drawable

data class AppInfo(val pkg: String, val label: String, val icon: Drawable)

/** Keeps the list of guest apps selected by the user. */
class AppStore(ctx: Context) {
    private val sp = ctx.getSharedPreferences("space_apps", Context.MODE_PRIVATE)
    private fun read(): Set<String> = HashSet(sp.getStringSet("pkgs", emptySet()) ?: emptySet())
    fun all(): List<String> = read().sorted()
    fun add(pkg: String) = sp.edit().putStringSet("pkgs", read() + pkg).apply()
    fun remove(pkg: String) = sp.edit().putStringSet("pkgs", read() - pkg).apply()
    fun clear() = sp.edit().remove("pkgs").apply()
}

/** Guest-app execution is provided by the integrated VirtualApp engine. */
interface VirtualEngine {
    val badge: Int
    fun launch(pkg: String): Boolean
}
