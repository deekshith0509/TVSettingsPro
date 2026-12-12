package com.deekshith.tvsettingspro.ui

import android.app.Activity
import android.os.Bundle
import android.view.KeyEvent
import android.widget.ListView
import android.widget.TextView
import com.deekshith.tvsettingspro.R

abstract class BaseSettingsActivity : Activity() {

    protected lateinit var listView: ListView
    protected lateinit var adapter: SettingsAdapter

    // Tracks whether Back button in toolbar is focused
    private var backFocused = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings_list)

        val btnBack = findViewById<TextView>(R.id.btn_back)
        btnBack.setOnClickListener { finish() }
        // Track focus so onKeyDown knows where we are
        btnBack.setOnFocusChangeListener { _, hasFocus -> backFocused = hasFocus }

        findViewById<TextView>(R.id.tv_title).text = screenTitle()

        listView = findViewById(R.id.list_settings)
        adapter  = SettingsAdapter(this)
        listView.adapter = adapter

        // Touch
        listView.setOnItemClickListener { _, _, pos, _ ->
            val item = adapter.getItem(pos)
            if (item is SettingsItem.Row) onRowSelected(item, pos)
        }

        onBuildContent()

        listView.post {
            listView.requestFocusFromTouch()
            listView.setSelection(firstRow())
            listView.requestFocus()
        }
    }

    private fun firstRow() = (0 until adapter.count).firstOrNull { adapter.isEnabled(it) } ?: 0

    override fun startActivity(intent: android.content.Intent) {
        try { super.startActivity(intent) } catch (_: Exception) { toast("Not available on this Fire TV") }
    }

    protected fun toast(msg: String) = android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_LONG).show()

    protected fun adb(cmd: String, done: () -> Unit = {}) {
        val shell = com.deekshith.tvsettingspro.adb.AdbApp.mgr(this).shell ?: return toast("ADB not connected")
        Thread {
            val r = shell.exec(cmd, 30_000)
            runOnUiThread {
                toast(if (r.isBlank()) "Done" else r.take(160))
                if (!isFinishing) done()
            }
        }.start()
    }

    protected fun managePackage(pkg: String, label: String, system: Boolean, done: () -> Unit) {
        val safe = !system || com.deekshith.tvsettingspro.adb.CapabilityRegistry.FIRETV_ALL_SAFE.any { it.pkg == pkg } || com.deekshith.tvsettingspro.util.AppScanner.isBloat(pkg)
        val d = android.app.AlertDialog.Builder(this).setTitle(label)
            .setMessage(if (safe) pkg else "$pkg\n\nNot on the Fire TV safe list, so disabling is blocked.")
            .setNeutralButton("Enable") { _, _ -> adb("pm enable --user 0 $pkg", done) }
            .setNegativeButton("App info") { _, _ -> startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", pkg, null))) }
        if (safe) d.setPositiveButton("Disable") { _, _ -> adb("pm disable-user --user 0 $pkg", done) }
        d.show()
    }

    // ── Activity-level key handler — fires for ALL remote keypresses ─────────
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_BACK -> {
                finish()
                return true
            }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                if (backFocused) {
                    finish()
                    return true
                }
                val pos = listView.selectedItemPosition
                if (pos >= 0) {
                    val item = adapter.getItem(pos)
                    if (item is SettingsItem.Row) {
                        onRowSelected(item, pos)
                        return true
                    }
                }
            }
            // DPAD_UP at top of list — move focus to Back button
            KeyEvent.KEYCODE_DPAD_UP -> {
                if (listView.selectedItemPosition <= firstRow() && !backFocused) {
                    findViewById<TextView>(R.id.btn_back)?.requestFocus()
                    return true
                }
            }
            // DPAD_DOWN from Back button — move focus back to list
            KeyEvent.KEYCODE_DPAD_DOWN -> {
                if (backFocused) {
                    listView.requestFocus()
                    listView.setSelection(firstRow())
                    backFocused = false
                    return true
                }
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    abstract fun screenTitle(): String
    abstract fun onBuildContent()
    open fun onRowSelected(item: SettingsItem.Row, position: Int) {}

    @Deprecated("Key handling is now in onKeyDown")
    protected fun setupRowClick() { /* no-op */ }

    protected fun setToolbarInfo(text: String) {
        runOnUiThread {
            findViewById<TextView>(R.id.tv_toolbar_info)?.text = text
        }
    }
}
