package com.deekshith.tvsettingspro.ui

import android.app.AlertDialog
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import com.deekshith.tvsettingspro.util.SettingsEngine

/**
 * Generic editor for the System / Secure / Global settings tables.
 *
 * Lists a curated set of high-value keys per table with their live values, lets
 * you edit any of them, and supports writing an arbitrary key. Writes to
 * Secure/Global require the one-time WRITE_SECURE_SETTINGS grant (see Power Tools).
 */
class SecureSettingsEditorActivity : BaseSettingsActivity() {

    private var table = SettingsEngine.Table.GLOBAL

    // Curated, genuinely useful keys per table on Android TV.
    private val keys = mapOf(
        SettingsEngine.Table.GLOBAL to listOf(
            "adb_enabled", "development_settings_enabled", "stay_on_while_plugged_in",
            "window_animation_scale", "transition_animation_scale", "animator_duration_scale",
            "wifi_sleep_policy", "airplane_mode_on", "auto_time", "auto_time_zone",
            "captive_portal_mode", "wifi_scan_always_enabled", "device_provisioned"
        ),
        SettingsEngine.Table.SECURE to listOf(
            "location_providers_allowed", "install_non_market_apps", "default_input_method",
            "accessibility_enabled", "immersive_mode_confirmations", "user_setup_complete",
            "skip_first_use_hints", "tv_input_custom_labels"
        ),
        SettingsEngine.Table.SYSTEM to listOf(
            "screen_brightness", "screen_brightness_mode", "screen_off_timeout",
            "accelerometer_rotation", "show_touches", "pointer_location", "haptic_feedback_enabled"
        )
    )

    override fun screenTitle() = "Settings Editor"

    override fun onBuildContent() {
        buildList()
        setupRowClick()
    }

    private fun buildList() {
        val items = mutableListOf<SettingsItem>()

        val writable = when (table) {
            SettingsEngine.Table.SYSTEM -> SettingsEngine.canWriteSystem(this)
            else -> SettingsEngine.canWriteSecure(this)
        }

        items += SettingsItem.Header("Table  (${if (writable) "writable" else "read-only"})")
        items += SettingsItem.Row("${sel(SettingsEngine.Table.GLOBAL)}Global", "", TableTag(SettingsEngine.Table.GLOBAL))
        items += SettingsItem.Row("${sel(SettingsEngine.Table.SECURE)}Secure", "", TableTag(SettingsEngine.Table.SECURE))
        items += SettingsItem.Row("${sel(SettingsEngine.Table.SYSTEM)}System", "", TableTag(SettingsEngine.Table.SYSTEM))

        items += SettingsItem.Row("+ Edit arbitrary key…", "", "custom_key")

        items += SettingsItem.Header("$table keys")
        keys[table]!!.forEach { key ->
            val v = SettingsEngine.get(this, table, key) ?: "—"
            items += SettingsItem.Row(key, v, KeyTag(key))
        }

        adapter.update(items)
        setToolbarInfo(table.name)
    }

    private fun sel(t: SettingsEngine.Table) = if (t == table) "▶ " else "  "

    private data class TableTag(val table: SettingsEngine.Table)
    private data class KeyTag(val key: String)

    override fun onRowSelected(item: SettingsItem.Row, position: Int) {
        when (val tag = item.tag) {
            is TableTag -> { table = tag.table; buildList() }
            is KeyTag -> editKey(tag.key)
            "custom_key" -> promptCustomKey()
        }
    }

    private fun editKey(key: String) {
        val cur = SettingsEngine.get(this, table, key) ?: ""
        val input = EditText(this).apply {
            setText(cur)
            inputType = InputType.TYPE_CLASS_TEXT
            setSelection(text.length)
        }
        AlertDialog.Builder(this)
            .setTitle(key)
            .setMessage("Table: $table\nCurrent: $cur")
            .setView(wrap(input))
            .setPositiveButton("Save") { _, _ ->
                val ok = SettingsEngine.put(this, table, key, input.text.toString())
                Toast.makeText(this, if (ok) "Saved" else "Failed (need grant?)", Toast.LENGTH_SHORT).show()
                buildList()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun promptCustomKey() {
        val keyInput = EditText(this).apply { hint = "key name" }
        val valInput = EditText(this).apply { hint = "value" }
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (16 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, 0)
            addView(keyInput); addView(valInput)
        }
        AlertDialog.Builder(this)
            .setTitle("Write $table key")
            .setView(layout)
            .setPositiveButton("Write") { _, _ ->
                val k = keyInput.text.toString().trim()
                if (k.isEmpty()) return@setPositiveButton
                val ok = SettingsEngine.put(this, table, k, valInput.text.toString())
                Toast.makeText(this, if (ok) "Wrote $k" else "Failed (need grant?)", Toast.LENGTH_SHORT).show()
                buildList()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun wrap(v: android.view.View): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (16 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, 0)
            addView(v)
        }
    }
}
