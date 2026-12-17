package app.novaspace

import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {
    private lateinit var store: AppStore
    private lateinit var engine: VirtualEngine
    private lateinit var adapter: ClonedAdapter
    private lateinit var rv: RecyclerView
    private lateinit var empty: TextView
    private lateinit var prefs: SharedPreferences
    private val io = Executors.newSingleThreadExecutor()

    private val pick = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { refresh() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        store = AppStore(this)
        engine = RealVirtualEngine(this)
        prefs = getSharedPreferences("ui", MODE_PRIVATE)
        empty = findViewById(R.id.empty)
        adapter = ClonedAdapter(getString(engine.badge), ::launchApp, ::confirmRemove, ::showOptions)

        rv = findViewById(R.id.list)
        rv.adapter = adapter
        applyMode(prefs.getBoolean("grid", false))

        findViewById<View>(R.id.btnAdd).setOnClickListener { pick.launch(Intent(this, PickAppActivity::class.java)) }
        findViewById<View>(R.id.btnShareCrash).setOnClickListener { shareLatestCrashReport() }
        findViewById<View>(R.id.btnMenu).setOnClickListener { showMenu(it) }
        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(i: Intent?) {
        val pkg = i?.getStringExtra(EXTRA_PKG) ?: return
        i.removeExtra(EXTRA_PKG)
        launchApp(pkg)
    }

    override fun onResume() { super.onResume(); refresh() }
    override fun onDestroy() { super.onDestroy(); io.shutdown() }

    private fun applyMode(grid: Boolean) {
        adapter.grid = grid
        rv.layoutManager = if (grid) GridLayoutManager(this, 3) else LinearLayoutManager(this)
        adapter.notifyDataSetChanged()
    }

    private fun refresh() {
        io.execute {
            val pm = packageManager
            val items = store.all().mapNotNull { p ->
                try {
                    val ai = pm.getApplicationInfo(p, 0)
                    AppInfo(p, pm.getApplicationLabel(ai).toString(), pm.getApplicationIcon(ai))
                } catch (e: PackageManager.NameNotFoundException) { store.remove(p); null }
            }
            runOnUiThread {
                adapter.submit(items)
                empty.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
            }
        }
    }

    private fun launchApp(a: AppInfo) = launchApp(a.pkg)
    private fun launchApp(pkg: String) {
        Toast.makeText(this, R.string.virtual_install_starting, Toast.LENGTH_SHORT).show()
        io.execute {
            val ok = engine.launch(pkg)
            runOnUiThread {
                if (!isFinishing) {
                    if (!ok) Toast.makeText(this, R.string.launch_failed, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun confirmRemove(a: AppInfo) {
        AlertDialog.Builder(this)
            .setMessage(getString(R.string.confirm_remove, a.label))
            .setPositiveButton(R.string.remove) { _, _ -> store.remove(a.pkg); refresh() }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showOptions(a: AppInfo) {
        AlertDialog.Builder(this)
            .setTitle(a.label)
            .setItems(arrayOf(getString(R.string.shortcut), getString(R.string.remove))) { _, which ->
                if (which == 0) pinShortcut(a) else confirmRemove(a)
            }.show()
    }

    private fun pinShortcut(a: AppInfo) {
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(this)) {
            Toast.makeText(this, R.string.shortcut_unsupported, Toast.LENGTH_SHORT).show(); return
        }
        val i = Intent(this, MainActivity::class.java).setAction(Intent.ACTION_VIEW).putExtra(EXTRA_PKG, a.pkg)
        val s = ShortcutInfoCompat.Builder(this, "pin_" + a.pkg)
            .setShortLabel(a.label)
            .setIcon(IconCompat.createWithBitmap(a.icon.toBitmap(128, 128)))
            .setIntent(i).build()
        ShortcutManagerCompat.requestPinShortcut(this, s, null)
    }

    private fun shareLatestCrashReport() {
        val report = NovaCrashHandler.latestReport(this)
        if (report == null) {
            Toast.makeText(this, R.string.no_crash_report, Toast.LENGTH_SHORT).show()
            Log.i("NOVA", "Share crash report requested; no report exists")
            return
        }
        try {
            val uri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", report)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, getString(R.string.crash_report_subject))
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            Log.i("NOVA", "Sharing crash report file=" + report.name)
            startActivity(Intent.createChooser(send, getString(R.string.share_crash_report)))
        } catch (e: Exception) {
            Log.e("NOVA", "Unable to share crash report", e)
            Toast.makeText(this, R.string.share_crash_failed, Toast.LENGTH_LONG).show()
        }
    }

    private fun showMenu(anchor: View) {
        PopupMenu(this, anchor).apply {
            val grid = prefs.getBoolean("grid", false)
            menu.add(0, 0, 0, if (grid) R.string.menu_list else R.string.menu_grid)
            menu.add(0, 1, 1, R.string.menu_clear)
            menu.add(0, 2, 2, R.string.menu_about)
            setOnMenuItemClickListener {
                when (it.itemId) {
                    0 -> { prefs.edit().putBoolean("grid", !grid).apply(); applyMode(!grid) }
                    1 -> { store.clear(); refresh() }
                    else -> AlertDialog.Builder(this@MainActivity).setTitle(R.string.app_name)
                        .setMessage(R.string.about_text).setPositiveButton(android.R.string.ok, null).show()
                }
                true
            }
            show()
        }
    }

    companion object { const val EXTRA_PKG = "launch_pkg" }
}

class ClonedAdapter(
    private val badge: String,
    private val onLaunch: (AppInfo) -> Unit,
    private val onRemove: (AppInfo) -> Unit,
    private val onOptions: (AppInfo) -> Unit
) : RecyclerView.Adapter<ClonedAdapter.VH>() {
    var grid = false
    private var items: List<AppInfo> = emptyList()
    fun submit(l: List<AppInfo>) { items = l; notifyDataSetChanged() }

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val icon: ImageView = v.findViewById(R.id.icon)
        val name: TextView = v.findViewById(R.id.name)
        val pkg: TextView? = v.findViewById(R.id.pkg)
        val badge: TextView? = v.findViewById(R.id.badge)
        val launch: View? = v.findViewById(R.id.btnLaunch)
        val remove: View? = v.findViewById(R.id.btnRemove)
    }

    override fun getItemViewType(position: Int) = if (grid) 1 else 0

    override fun onCreateViewHolder(p: ViewGroup, t: Int): VH {
        val layout = if (t == 1) R.layout.item_grid_app else R.layout.item_cloned_app
        return VH(LayoutInflater.from(p.context).inflate(layout, p, false))
    }

    override fun onBindViewHolder(h: VH, i: Int) {
        val a = items[i]
        h.icon.setImageDrawable(a.icon); h.name.text = a.label
        h.pkg?.text = a.pkg; h.badge?.text = badge
        h.launch?.setOnClickListener { onLaunch(a) }
        h.remove?.setOnClickListener { onRemove(a) }
        if (grid) h.itemView.setOnClickListener { onLaunch(a) }
        h.itemView.setOnLongClickListener { onOptions(a); true }
    }
    override fun getItemCount() = items.size
}
