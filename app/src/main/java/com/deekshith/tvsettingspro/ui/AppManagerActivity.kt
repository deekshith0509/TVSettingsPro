package com.deekshith.tvsettingspro.ui

import android.app.Activity
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.*
import com.deekshith.tvsettingspro.R

class AppManagerActivity : Activity() {

    private lateinit var listApps: ListView
    private lateinit var btnLaunch: TextView
    private lateinit var btnDisable: TextView
    private lateinit var btnInfo: TextView
    private var allPackages: List<PackageInfo> = emptyList()
    private var displayedPackages: List<PackageInfo> = emptyList()
    private var filter = "user"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_app_manager)

        listApps = findViewById(R.id.list_apps)
        btnLaunch = findViewById(R.id.btn_launch)
        btnDisable = findViewById(R.id.btn_disable)
        btnInfo = findViewById(R.id.btn_info)

        setupButtons()
        loadApps()
    }

    private fun setupButtons() {
        btnKey(R.id.btn_back) { finish() }
        btnKey(R.id.btn_filter_user) { setFilter("user") }
        btnKey(R.id.btn_filter_system) { setFilter("system") }
        btnKey(R.id.btn_filter_all) { setFilter("all") }

        btnLaunch.setOnClickListener { launchSelected() }
        btnLaunch.setOnKeyListener { _, kc, ev ->
            if (ev.action == KeyEvent.ACTION_DOWN && kc == KeyEvent.KEYCODE_DPAD_CENTER) {
                launchSelected(); true
            } else false
        }

        btnDisable.setOnClickListener { showAppInfo() }
        btnDisable.setOnKeyListener { _, kc, ev ->
            if (ev.action == KeyEvent.ACTION_DOWN && kc == KeyEvent.KEYCODE_DPAD_CENTER) {
                showAppInfo(); true
            } else false
        }

        btnInfo.setOnClickListener { showAppInfo() }
        btnInfo.setOnKeyListener { _, kc, ev ->
            if (ev.action == KeyEvent.ACTION_DOWN && kc == KeyEvent.KEYCODE_DPAD_CENTER) {
                showAppInfo(); true
            } else false
        }
    }

    private fun btnKey(id: Int, action: () -> Unit) {
        val v = findViewById<View>(id)
        v.setOnClickListener { action() }
        v.setOnKeyListener { _, kc, ev ->
            if (ev.action == KeyEvent.ACTION_DOWN && kc == KeyEvent.KEYCODE_DPAD_CENTER) {
                action(); true
            } else false
        }
    }

    private fun loadApps() {
        allPackages = packageManager.getInstalledPackages(0)
            .sortedBy { it.applicationInfo.loadLabel(packageManager).toString().lowercase() }
        applyFilter()
    }

    private fun setFilter(f: String) {
        filter = f
        applyFilter()
    }

    private fun applyFilter() {
        displayedPackages = when (filter) {
            "user" -> allPackages.filter { (it.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM) == 0 }
            "system" -> allPackages.filter { (it.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 }
            else -> allPackages
        }
        listApps.adapter = AppAdapter()
    }

    private fun launchSelected() {
        val pos = listApps.checkedItemPosition.let { if (it == ListView.INVALID_POSITION) listApps.selectedItemPosition else it }
        val pkg = displayedPackages.getOrNull(pos) ?: run {
            Toast.makeText(this, "Select an app first", Toast.LENGTH_SHORT).show(); return
        }
        val intent = packageManager.getLaunchIntentForPackage(pkg.packageName)
        if (intent != null) startActivity(intent)
        else Toast.makeText(this, "No launcher for ${pkg.packageName}", Toast.LENGTH_SHORT).show()
    }

    private fun showAppInfo() {
        val pos = listApps.selectedItemPosition
        val pkg = displayedPackages.getOrNull(pos) ?: run {
            Toast.makeText(this, "Select an app first", Toast.LENGTH_SHORT).show(); return
        }
        val intent = android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
        intent.data = Uri.parse("package:${pkg.packageName}")
        startActivity(intent)
    }

    inner class AppAdapter : BaseAdapter() {
        override fun getCount() = displayedPackages.size
        override fun getItem(p: Int) = displayedPackages[p]
        override fun getItemId(p: Int) = p.toLong()
        override fun getView(pos: Int, convertView: View?, parent: ViewGroup): View {
            val v = convertView ?: layoutInflater.inflate(R.layout.item_app, parent, false)
            val pkg = displayedPackages[pos]
            v.findViewById<TextView>(R.id.tv_app_name).text =
                pkg.applicationInfo.loadLabel(packageManager).toString()
            v.findViewById<TextView>(R.id.tv_app_pkg).text = pkg.packageName
            val size = try {
                val f = android.content.pm.PackageManager::class.java
                    .getMethod("getPackageSizeInfo", String::class.java)
                "-"
            } catch (e: Exception) { "-" }
            v.findViewById<TextView>(R.id.tv_app_size).text = "v${pkg.versionName ?: "?"}"
            v.isFocusable = true
            v.setBackgroundResource(R.drawable.card_selector)
            return v
        }
    }
}
