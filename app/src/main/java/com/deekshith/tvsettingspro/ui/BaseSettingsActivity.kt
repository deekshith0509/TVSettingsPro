package com.deekshith.tvsettingspro.ui

import android.app.Activity
import android.os.Bundle
import android.view.KeyEvent
import android.widget.ListView
import android.widget.TextView
import com.deekshith.tvsettingspro.R

/**
 * Base for every list-based settings screen.
 * Subclasses set [title], build [adapter], then call [setupList].
 */
abstract class BaseSettingsActivity : Activity() {

    protected lateinit var listView: ListView
    protected lateinit var adapter: SettingsAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings_list)

        // Toolbar
        val btnBack = findViewById<TextView>(R.id.btn_back)
        btnBack.setOnClickListener { finish() }
        btnBack.setOnKeyListener { _, k, e ->
            if (e.action == KeyEvent.ACTION_DOWN && k == KeyEvent.KEYCODE_DPAD_CENTER) {
                finish(); true
            } else false
        }

        findViewById<TextView>(R.id.tv_title).text = screenTitle()

        listView = findViewById(R.id.list_settings)
        adapter = SettingsAdapter(this)
        listView.adapter = adapter

        onBuildContent()

        listView.post { listView.setSelection(0); listView.requestFocus() }
    }

    /** Return screen title shown in toolbar. */
    abstract fun screenTitle(): String

    /** Build and push items into [adapter] here. */
    abstract fun onBuildContent()

    /** Called by subclasses to handle row selection. */
    open fun onRowSelected(item: SettingsItem.Row, position: Int) {}

    protected fun setupRowClick() {
        listView.setOnItemClickListener { _, _, pos, _ ->
            val item = adapter.getItem(pos)
            if (item is SettingsItem.Row) onRowSelected(item, pos)
        }
        listView.setOnKeyListener { _, keyCode, event ->
            if (event.action == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_CENTER) {
                val pos = listView.selectedItemPosition
                if (pos >= 0) {
                    val item = adapter.getItem(pos)
                    if (item is SettingsItem.Row) onRowSelected(item, pos)
                }
                true
            } else false
        }
    }

    /** Convenience: update the optional right-side toolbar info text. */
    protected fun setToolbarInfo(text: String) {
        findViewById<TextView>(R.id.tv_toolbar_info)?.text = text
    }
}
