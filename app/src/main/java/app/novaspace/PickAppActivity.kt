package app.novaspace

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.util.concurrent.Executors

class PickAppActivity : AppCompatActivity() {
    companion object { const val EXTRA_SELECTED_PKG = "selected_package_for_permissions" }

    private lateinit var adapter: PickAdapter
    private val io = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_pick)
        val store = AppStore(this)
        adapter = PickAdapter { selected ->
            io.execute {
                try {
                    (application as NovaApp).engineProvider.installHostApp(selected.pkg)
                    store.add(selected.pkg)
                    runOnUiThread {
                        setResult(RESULT_OK, Intent().putExtra(EXTRA_SELECTED_PKG, selected.pkg))
                        finish()
                    }
                } catch (error: Exception) {
                    (application as? NovaApp)?.recordDiagnostic(
                        "PICKER_GUEST_INSTALL_FAILED",
                        "package=${selected.pkg}",
                        error
                    )
                    runOnUiThread {
                        Toast.makeText(
                            this,
                            error.message ?: getString(R.string.launch_failed),
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        }

        val rv = findViewById<RecyclerView>(R.id.list)
        rv.layoutManager = LinearLayoutManager(this)
        rv.adapter = adapter
        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<EditText>(R.id.search).addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { adapter.filter(s?.toString().orEmpty()) }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })

        io.execute {
            val pm = packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val added = store.all().toSet()
            val list = pm.queryIntentActivities(intent, 0)
                .map { it.activityInfo.applicationInfo }
                .distinctBy { it.packageName }
                .filter { it.packageName != packageName && it.packageName !in added }
                .map { AppInfo(it.packageName, pm.getApplicationLabel(it).toString(), pm.getApplicationIcon(it)) }
                .sortedBy { it.label.lowercase() }
            runOnUiThread { adapter.setAll(list) }
        }
    }

    override fun onDestroy() { super.onDestroy(); io.shutdown() }
}

class PickAdapter(private val onPick: (AppInfo) -> Unit) : RecyclerView.Adapter<PickAdapter.VH>() {
    private var all: List<AppInfo> = emptyList()
    private var shown: List<AppInfo> = emptyList()

    fun setAll(l: List<AppInfo>) { all = l; shown = l; notifyDataSetChanged() }
    fun filter(q: String) {
        val s = q.trim().lowercase()
        shown = if (s.isEmpty()) all else all.filter { it.label.lowercase().contains(s) || it.pkg.contains(s) }
        notifyDataSetChanged()
    }

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val icon: ImageView = v.findViewById(R.id.icon)
        val name: TextView = v.findViewById(R.id.name)
        val pkg: TextView = v.findViewById(R.id.pkg)
    }

    override fun onCreateViewHolder(p: ViewGroup, t: Int) =
        VH(LayoutInflater.from(p.context).inflate(R.layout.item_pick_app, p, false))

    override fun onBindViewHolder(h: VH, i: Int) {
        val a = shown[i]
        h.icon.setImageDrawable(a.icon); h.name.text = a.label; h.pkg.text = a.pkg
        h.itemView.setOnClickListener { onPick(a) }
    }
    override fun getItemCount() = shown.size
}
