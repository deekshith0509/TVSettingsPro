package com.deekshith.tvsettingspro.ui

import android.app.AlertDialog
import android.content.pm.ApplicationInfo
import com.deekshith.tvsettingspro.util.AppScanner

/**
 * Debloat / component manager.
 *
 * Verified capabilities on this device (Android 5.1.1, no root, shell uid):
 *   - USER apps: uninstall directly from the app (system installer dialog).
 *   - SYSTEM apps: cannot be disabled via CHANGE_COMPONENT_ENABLED_STATE (that
 *     is a signature perm), BUT `pm uninstall --user 0 <pkg>` IS permitted and
 *     removes them for the current user WITHOUT root and reversibly
 *     (`pm install-existing <pkg>` restores). So for system bloat we surface the
 *     exact copy-paste ADB command instead of pretending we can do it in-app.
 */
class DebloatActivity : BaseSettingsActivity() {

    override fun screenTitle() = "Debloat"

    override fun onBuildContent() {
        buildList()
        setupRowClick()
    }

    override fun onResume() {
        super.onResume()
        buildList()
    }

    private data class PkgRow(val pkg: String, val label: String, val system: Boolean)

    private fun buildList() {
        val pm = packageManager
        val items = mutableListOf<SettingsItem>()

        // Installed curated bloat
        val installedBloat = (AppScanner.KNOWN_BLOAT + com.deekshith.tvsettingspro.adb.CapabilityRegistry.FIRETV_ALL_SAFE.map { it.pkg }).mapNotNull { pkg ->
            try {
                val ai = pm.getApplicationInfo(pkg, 0)
                PkgRow(pkg, pm.getApplicationLabel(ai).toString(),
                    (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0)
            } catch (_: Exception) { null }
        }

        items += SettingsItem.Header("Recommended removals  (${installedBloat.size})")
        if (installedBloat.isEmpty()) {
            items += SettingsItem.Row("No known bloat installed", "clean", null)
        } else {
            installedBloat.forEach {
                items += SettingsItem.Row(it.label, if (it.system) "SYSTEM" else "USER", it)
            }
        }

        items += SettingsItem.Header("How removal works")
        items += SettingsItem.Row(
            "Disable or enable over ADB (reversible)",
            "tap for details", "how")


        adapter.update(items)
        setToolbarInfo("${installedBloat.size} to review")
    }

    override fun onRowSelected(item: SettingsItem.Row, position: Int) {
        when (val tag = item.tag) {
            is PkgRow -> showActions(tag)
            "how" -> showHow()
        }
    }

    private fun showActions(row: PkgRow) = managePackage(row.pkg, row.label, row.system) { buildList() }

    private fun showHow() {
        AlertDialog.Builder(this).setTitle("How debloat works")
            .setMessage("Packages are disabled for the current user over ADB. No root, fully reversible with Enable.")
            .setPositiveButton("OK", null).show()
    }
}
