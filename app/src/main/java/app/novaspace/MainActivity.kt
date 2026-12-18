package app.novaspace

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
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
import androidx.core.content.ContextCompat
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

    private val pick = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        refresh()
        val selectedPkg = result.data?.getStringExtra(PickAppActivity.EXTRA_SELECTED_PKG)
        if (result.resultCode == RESULT_OK && !selectedPkg.isNullOrBlank()) {
            showAddedAppPermissionPrompt(selectedPkg)
        }
    }
    private val choosePublicFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            try {
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                contentResolver.takePersistableUriPermission(uri, flags)
                store.storage.setPublicStorageTree(uri)
                Toast.makeText(this, "Public NovaSpace folder connected. Tap Add Game again.", Toast.LENGTH_LONG).show()
            } catch (error: Exception) {
                Toast.makeText(this, "Cannot use selected folder: ${error.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private var pendingInstallUri: Uri? = null
    private var awaitingInstallPermission = false
    private val chooseApk = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            reviewSelectedApk(uri)
        }
    }

    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) Toast.makeText(this, "Nova Space notifications enabled.", Toast.LENGTH_SHORT).show()
        else openOwnNotificationSettings()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        createNotificationChannel()
        store = AppStore(this)
        engine = StubEngine(this)
        prefs = getSharedPreferences("ui", MODE_PRIVATE)
        empty = findViewById(R.id.empty)
        adapter = ClonedAdapter(getString(engine.badge), ::launchApp, ::confirmRemove, ::showOptions)

        rv = findViewById(R.id.list)
        rv.adapter = adapter
        applyMode(prefs.getBoolean("grid", false))

        findViewById<View>(R.id.btnAdd).setOnClickListener {
            if (store.storage.hasPublicStorage()) {
                pick.launch(Intent(this, PickAppActivity::class.java))
            } else {
                AlertDialog.Builder(this)
                    .setTitle("Choose public storage")
                    .setMessage("Select or create a folder named NovaSpace in public Documents. NovaSpace will create files/Storage/0 inside it.")
                    .setPositiveButton("Choose folder") { _, _ -> choosePublicFolder.launch(null) }
                    .setNegativeButton(R.string.cancel, null)
                    .show()
            }
        }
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

    override fun onResume() {
        super.onResume()
        refresh()
        if (awaitingInstallPermission) {
            awaitingInstallPermission = false
            if (Build.VERSION.SDK_INT < 26 || packageManager.canRequestPackageInstalls()) {
                pendingInstallUri?.let { installSelectedApk(it) }
            } else {
                pendingInstallUri = null
                Toast.makeText(this, R.string.install_permission_denied, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun reviewSelectedApk(uri: Uri) {
        io.execute {
            try {
                val metadata = PackageInstallManager.inspect(this, uri)
                runOnUiThread {
                    AlertDialog.Builder(this)
                        .setTitle(getString(R.string.apk_review_title, metadata.label))
                        .setMessage(metadata.summary())
                        .setPositiveButton(R.string.install) { _, _ ->
                            pendingInstallUri = uri
                            if (Build.VERSION.SDK_INT >= 26 && !packageManager.canRequestPackageInstalls()) {
                                awaitingInstallPermission = true
                                val settings = Intent(
                                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                    Uri.parse("package:$packageName")
                                )
                                runCatching { startActivity(settings) }.onFailure {
                                    awaitingInstallPermission = false
                                    pendingInstallUri = null
                                    Toast.makeText(this, R.string.install_permission_denied, Toast.LENGTH_LONG).show()
                                }
                            } else {
                                installSelectedApk(uri)
                            }
                        }
                        .setNegativeButton(R.string.cancel, null)
                        .show()
                }
            } catch (error: Exception) {
                runOnUiThread {
                    Toast.makeText(this, getString(R.string.apk_inspection_failed, error.message ?: "unknown error"), Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun installSelectedApk(uri: Uri) {
        io.execute {
            try {
                val metadata = PackageInstallManager.inspect(this, uri)
                PackageInstallManager.install(this, uri, metadata)
                runOnUiThread {
                    pendingInstallUri = null
                    Toast.makeText(this, R.string.install_submitted, Toast.LENGTH_LONG).show()
                }
            } catch (error: Exception) {
                runOnUiThread {
                    pendingInstallUri = null
                    Toast.makeText(this, getString(R.string.apk_install_failed, error.message ?: "unknown error"), Toast.LENGTH_LONG).show()
                }
            }
        }
    }
    override fun onDestroy() { super.onDestroy(); io.shutdown() }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                NOTIFICATION_CHANNEL_ID,
                "Nova Space notifications",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply { description = "Notifications from Nova Space" }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun requestNotificationAccess() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            openOwnNotificationSettings()
        }
    }

    private fun openOwnNotificationSettings() {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
        }
        runCatching { startActivity(intent) }
            .onFailure { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) }
    }

    private fun showAddedAppPermissionPrompt(pkg: String) {
        runCatching {
            val ai = packageManager.getApplicationInfo(pkg, 0)
            AppInfo(pkg, packageManager.getApplicationLabel(ai).toString(), packageManager.getApplicationIcon(ai))
        }.onSuccess { app ->
            AlertDialog.Builder(this)
                .setTitle(app.label)
                .setMessage(R.string.permission_settings_hint)
                .setPositiveButton(R.string.app_permissions) { _, _ -> openGamePermissionSettings(app) }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }
    }

    private fun openGamePermissionSettings(a: AppInfo) {
        AlertDialog.Builder(this)
            .setTitle(a.label)
            .setMessage(R.string.permission_settings_hint)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${a.pkg}"))
                runCatching { startActivity(intent) }
                    .onFailure { Toast.makeText(this, R.string.launch_failed, Toast.LENGTH_SHORT).show() }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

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
        if (!engine.launch(pkg)) Toast.makeText(this, R.string.launch_failed, Toast.LENGTH_SHORT).show()
    }

    private fun confirmRemove(a: AppInfo) {
        AlertDialog.Builder(this)
            .setMessage(getString(R.string.confirm_remove, a.label))
            .setPositiveButton(R.string.remove) { _, _ -> store.remove(a.pkg); refresh() }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showOptions(a: AppInfo) {
        val options = arrayOf(
            getString(R.string.shortcut),
            getString(R.string.app_permissions),
            getString(R.string.remove),
            getString(R.string.package_information)
        )
        AlertDialog.Builder(this)
            .setTitle(a.label)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> pinShortcut(a)
                    1 -> openGamePermissionSettings(a)
                    2 -> confirmRemove(a)
                    3 -> showPackageInformation(a)
                }
            }.show()
    }

    private fun showPackageInformation(a: AppInfo) {
        io.execute {
            try {
                val details = PackageInstallManager.installedDetails(this, a.pkg)
                val message = buildString {
                    append("Package: ").append(details.packageName)
                    append("\\nVersion: ").append(details.versionName ?: "unknown")
                    append("\\nVersion code: ").append(details.versionCode)
                    append("\\nMinimum Android API: ").append(details.minSdk)
                    append("\\nTarget Android API: ").append(details.targetSdk)
                    append("\\nFirst installed: ").append(java.text.DateFormat.getDateTimeInstance().format(java.util.Date(details.firstInstallTime)))
                    append("\\nLast updated: ").append(java.text.DateFormat.getDateTimeInstance().format(java.util.Date(details.lastUpdateTime)))
                    append("\\nRequested permissions: ").append(details.requestedPermissions.size)
                    details.requestedPermissions.take(10).forEach { append("\\n• ").append(it) }
                    if (details.requestedPermissions.size > 10) append("\\n… and ").append(details.requestedPermissions.size - 10).append(" more")
                }
                runOnUiThread {
                    AlertDialog.Builder(this).setTitle(details.label).setMessage(message)
                        .setPositiveButton(android.R.string.ok, null).show()
                }
            } catch (error: Exception) {
                runOnUiThread {
                    Toast.makeText(this, error.message ?: "Could not read package information.", Toast.LENGTH_LONG).show()
                }
            }
        }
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

    private fun showMenu(anchor: View) {
        PopupMenu(this, anchor).apply {
            val grid = prefs.getBoolean("grid", false)
            menu.add(0, 0, 0, if (grid) R.string.menu_list else R.string.menu_grid)
            menu.add(0, 1, 1, R.string.menu_clear)
            menu.add(0, 2, 2, R.string.menu_about)
            menu.add(0, 3, 3, R.string.menu_notifications)
            menu.add(0, 4, 4, R.string.menu_install_apk)
            menu.add(0, 5, 5, "Choose public storage folder")
            setOnMenuItemClickListener {
                when (it.itemId) {
                    0 -> { prefs.edit().putBoolean("grid", !grid).apply(); applyMode(!grid) }
                    1 -> { store.clear(); refresh() }
                    2 -> AlertDialog.Builder(this@MainActivity).setTitle(R.string.app_name)
                        .setMessage(R.string.about_text).setPositiveButton(android.R.string.ok, null).show()
                    3 -> requestNotificationAccess()
                    4 -> chooseApk.launch(arrayOf("application/vnd.android.package-archive", "application/octet-stream"))
                    5 -> choosePublicFolder.launch(store.storage.publicStorageUri())
                }
                true
            }
            show()
        }
    }

    companion object {
        const val EXTRA_PKG = "launch_pkg"
        private const val NOTIFICATION_CHANNEL_ID = "novaspace_general"
    }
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
