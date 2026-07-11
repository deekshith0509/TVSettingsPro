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
            listView.setSelection(0)
            listView.requestFocus()
        }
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
                if (listView.selectedItemPosition <= 0 && !backFocused) {
                    findViewById<TextView>(R.id.btn_back)?.requestFocus()
                    return true
                }
            }
            // DPAD_DOWN from Back button — move focus back to list
            KeyEvent.KEYCODE_DPAD_DOWN -> {
                if (backFocused) {
                    listView.requestFocus()
                    listView.setSelection(0)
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
