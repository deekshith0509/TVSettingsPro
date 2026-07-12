package com.deekshith.tvsettingspro.ui

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.os.Handler
import android.widget.Toast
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

    private val handler = Handler()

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
        val installedBloat = AppScanner.KNOWN_BLOAT.mapNotNull { pkg ->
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
            "User apps uninstall in-app; system apps use ADB (reversible)",
            "tap for details", "how")

        items += SettingsItem.Row("Restore any removed app", "adb command", "restore_help")

        adapter.update(items)
        setToolbarInfo("${installedBloat.size} to review")
    }

    override fun onRowSelected(item: SettingsItem.Row, position: Int) {
        when (val tag = item.tag) {
            is PkgRow -> showActions(tag)
            "how" -> showHow()
            "restore_help" -> showRestore()
        }
    }

    private fun showActions(row: PkgRow) {
        if (!row.system) {
            AlertDialog.Builder(this)
                .setTitle(row.label)
                .setMessage("${row.pkg}\n\nUser app - can be uninstalled directly.")
                .setPositiveButton("Uninstall") { _, _ ->
                    startActivity(Intent(Intent.ACTION_DELETE, Uri.fromParts("package", row.pkg, null)))
                    handler.postDelayed({ buildList() }, 1500)
                }
                .setNegativeButton("Cancel", null)
                .show()
        } else {
            val cmd = "adb shell pm uninstall --user 0 ${row.pkg}"
            val apkPath = try { packageManager.getApplicationInfo(row.pkg, 0).sourceDir } catch (_: Exception) { null }
            val restore = if (apkPath != null) "adb shell pm install -r $apkPath" else "factory reset"
            AlertDialog.Builder(this)
                .setTitle(row.label)
                .setMessage("${row.pkg}\n\nSystem app. Remove for the current user (no root, " +
                    "fully reversible) with:\n\n$cmd\n\nRestore later with:\n$restore")
                .setPositiveButton("Copy remove cmd") { _, _ -> copy(cmd) }
                .setNeutralButton("App info") { _, _ ->
                    startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", row.pkg, null)))
                }
                .setNegativeButton("Close", null)
                .show()
        }
    }

    private fun showHow() {
        AlertDialog.Builder(this)
            .setTitle("How debloat works")
            .setMessage(
                "This TV is Android 5.1.1 without root.\n\n" +
                "• USER apps: uninstalled directly via the system installer.\n\n" +
                "• SYSTEM apps: Android blocks in-app disabling, but the ADB " +
                "command\n    pm uninstall --user 0 <pkg>\nremoves them for user 0 " +
                "with no root. The APK stays in /system, so re-installing it with " +
                "pm install -r <apk-path> (or a factory reset) brings it back.")
            .setPositiveButton("OK", null)
            .show()
    }

    private fun showRestore() {
        val cmd = "adb shell pm install -r /system/app/<AppDir>/<App>.apk"
        AlertDialog.Builder(this)
            .setTitle("Restore a removed app")
            .setMessage("Reinstall a system app you removed for user 0:\n\n$cmd\n\n" +
                "The APK is still in /system (untouched). Find its path with:\n" +
                "adb shell ls /system/app /system/priv-app")
            .setPositiveButton("Copy") { _, _ -> copy(cmd) }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun copy(text: String) {
        val cb = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cb.setPrimaryClip(ClipData.newPlainText("adb", text))
        Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show()
    }
}
