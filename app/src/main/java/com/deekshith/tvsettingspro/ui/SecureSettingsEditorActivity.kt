package com.deekshith.tvsettingspro.ui

import android.app.AlertDialog
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import com.deekshith.tvsettingspro.util.SettingsEngine

/**
 * Full editor for the System / Secure / Global settings tables.
 *
 * Enumerates EVERY key in the selected table live via ContentResolver (not a
 * curated subset), shows current values, supports search filtering, editing any
 * key, and writing an arbitrary new key. Secure/Global writes need the one-time
 * WRITE_SECURE_SETTINGS grant (see Power Tools); System needs WRITE_SETTINGS.
 */
class SecureSettingsEditorActivity : BaseSettingsActivity() {

    private var table = SettingsEngine.Table.GLOBAL
    private var filter = ""
    private var all: List<Pair<String, String>> = emptyList()

    override fun screenTitle() = "Settings Editor"

    override fun onBuildContent() {
        reload()
        setupRowClick()
    }

    private fun reload() {
        all = SettingsEngine.all(this, table)
        buildList()
    }

    private fun buildList() {
        val items = mutableListOf<SettingsItem>()

        val writable = when (table) {
            SettingsEngine.Table.SYSTEM -> SettingsEngine.canWriteSystem(this)
            else -> SettingsEngine.canWriteSecure(this)
        }

        items += SettingsItem.Header("Table  (${if (writable) "writable" else "read-only"})")
        items += SettingsItem.Row("${sel(SettingsEngine.Table.GLOBAL)}Global", "${countFor(SettingsEngine.Table.GLOBAL)}", TableTag(SettingsEngine.Table.GLOBAL))
        items += SettingsItem.Row("${sel(SettingsEngine.Table.SECURE)}Secure", "${countFor(SettingsEngine.Table.SECURE)}", TableTag(SettingsEngine.Table.SECURE))
        items += SettingsItem.Row("${sel(SettingsEngine.Table.SYSTEM)}System", "${countFor(SettingsEngine.Table.SYSTEM)}", TableTag(SettingsEngine.Table.SYSTEM))

        items += SettingsItem.Row("Search", if (filter.isEmpty()) "tap to filter" else "\"$filter\"", "search")
        items += SettingsItem.Row("+ Write new key…", "", "custom_key")

        val filtered = all.filter { filter.isEmpty() || it.first.contains(filter, ignoreCase = true) }
        items += SettingsItem.Header("$table  (${filtered.size}/${all.size} keys)")
        filtered.forEach { (k, v) ->
            items += SettingsItem.Row(k, v.ifEmpty { "—" }, KeyTag(k))
        }

        adapter.update(items)
        setToolbarInfo("${table.name}: ${all.size}")
    }

    private fun countFor(t: SettingsEngine.Table): Int =
        if (t == table) all.size else SettingsEngine.all(this, t).size

    private fun sel(t: SettingsEngine.Table) = if (t == table) "▶ " else "  "

    private data class TableTag(val table: SettingsEngine.Table)
    private data class KeyTag(val key: String)

    override fun onRowSelected(item: SettingsItem.Row, position: Int) {
        when (val tag = item.tag) {
            is TableTag -> { table = tag.table; filter = ""; reload() }
            is KeyTag -> editKey(tag.key)
            "custom_key" -> promptCustomKey()
            "search" -> promptSearch()
        }
    }

    private fun promptSearch() {
        val input = EditText(this).apply {
            setText(filter); hint = "filter keys"
            inputType = InputType.TYPE_CLASS_TEXT
            setSelection(text.length)
        }
        AlertDialog.Builder(this)
            .setTitle("Search keys")
            .setView(wrap(input))
            .setPositiveButton("Filter") { _, _ -> filter = input.text.toString().trim(); buildList() }
            .setNeutralButton("Clear") { _, _ -> filter = ""; buildList() }
            .setNegativeButton("Cancel", null)
            .show()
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
            .setMessage("Table: $table\nCurrent: ${cur.ifEmpty { "(empty)" }}")
            .setView(wrap(input))
            .setPositiveButton("Save") { _, _ ->
                val ok = SettingsEngine.put(this, table, key, input.text.toString())
                Toast.makeText(this, if (ok) "Saved $key" else "Failed (need grant?)", Toast.LENGTH_SHORT).show()
                reload()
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
                reload()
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
