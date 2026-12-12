package com.deekshith.tvsettingspro.ui

import android.app.AlertDialog
import android.os.Handler
import com.deekshith.tvsettingspro.util.AppScanner

/**
 * Auto-start manager.
 *
 * Lists every app that auto-starts at boot (registers BOOT_COMPLETED). On this
 * device the app's own uid cannot toggle another package's component state
 * (CHANGE_COMPONENT_ENABLED_STATE is signature-only, and even shell uid is
 * denied `pm disable-user`). The one reliable, reversible, no-root switch that
 * DOES work is `pm hide` / `pm unhide`:
 *   - `pm hide <pkg>`  -> app stops auto-starting and stops running (like off)
 *   - `pm unhide <pkg>`-> back to normal (on)
 * So each row gives the exact copyable command. This is honest about what the
 * platform allows rather than shipping a toggle that would silently fail.
 */
class AutoStartActivity : BaseSettingsActivity() {

    private val handler = Handler()
    private var apps: List<AppScanner.AutoStart> = emptyList()

    override fun screenTitle() = "Auto-start Manager"

    override fun onBuildContent() {
        buildList()
        setupRowClick()
        rescan()
    }

    override fun onResume() {
        super.onResume()
        rescan()
    }

    private fun rescan() {
        setToolbarInfo("Scanning…")
        Thread {
            val result = try { AppScanner.autoStartList(this) } catch (_: Exception) { emptyList() }
            handler.post { apps = result; buildList() }
        }.also { it.isDaemon = true }.start()
    }

    private fun buildList() {
        val items = mutableListOf<SettingsItem>()

        items += SettingsItem.Header("How this works")
        items += SettingsItem.Row(
            "Disable/enable the application",
            "reversible disable over ADB", "how")
        items += SettingsItem.Row("Re-scan", "", "rescan")

        val bloat = apps.filter { it.isBloat }
        val other = apps.filter { !it.isBloat }

        if (bloat.isNotEmpty()) {
            items += SettingsItem.Header("Auto-start bloat  (${bloat.size})")
            bloat.forEach { items += SettingsItem.Row("⚠ ${it.label}", "off/on", AutoTag(it)) }
        }
        items += SettingsItem.Header("Other auto-start apps  (${other.size})")
        if (other.isEmpty()) {
            items += SettingsItem.Row("(none)", "", null)
        } else {
            other.forEach { items += SettingsItem.Row(it.label, if (it.isSystem) "system" else "user", AutoTag(it)) }
        }

        adapter.update(items)
        setToolbarInfo("${apps.size} auto-start")
    }

    private data class AutoTag(val app: AppScanner.AutoStart)

    override fun onRowSelected(item: SettingsItem.Row, position: Int) {
        when (val tag = item.tag) {
            "how" -> showHow()
            "rescan" -> rescan()
            is AutoTag -> showToggle(tag.app)
        }
    }

    private fun showToggle(a: AppScanner.AutoStart) = managePackage(a.packageName, a.label, a.isSystem) { rescan() }

    private fun showHow() {
        AlertDialog.Builder(this).setTitle("Auto-start control")
            .setMessage("Disable stops an app from starting at boot, over ADB. Re-enable it from Debloat or FireTV Unlock, Restore.")
            .setPositiveButton("OK", null).show()
    }
}
