package com.deekshith.tvsettingspro.ui

import android.app.AlertDialog
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Handler
import android.widget.Toast

class AppManagerActivity : BaseSettingsActivity() {

    private enum class Filter { USER, SYSTEM, ALL }
    private var filter = Filter.USER
    private val handler = Handler()

    override fun screenTitle() = "App Manager"

    override fun onBuildContent() {
        loadApps()
        setupRowClick()
    }

    override fun onResume() {
        super.onResume()
        loadApps()
    }

    private fun loadApps() {
        val pm = packageManager
        val flags = PackageManager.GET_META_DATA
        val all = pm.getInstalledApplications(flags)

        val filtered = when (filter) {
            Filter.USER   -> all.filter { (it.flags and ApplicationInfo.FLAG_SYSTEM) == 0 }
            Filter.SYSTEM -> all.filter { (it.flags and ApplicationInfo.FLAG_SYSTEM) != 0 }
            Filter.ALL    -> all
        }.sortedBy { runCatching { pm.getApplicationLabel(it).toString().lowercase() }.getOrDefault(it.packageName) }

        val items = mutableListOf<SettingsItem>()

        // Filter toggles as rows
        items += SettingsItem.Header("Show")
        items += SettingsItem.Row(
            if (filter == Filter.USER) "▶ User apps (${filtered.size})" else "  User apps",
            "", "filter_user")
        items += SettingsItem.Row(
            if (filter == Filter.SYSTEM) "▶ System apps (${filtered.size})" else "  System apps",
            "", "filter_sys")
        items += SettingsItem.Row(
            if (filter == Filter.ALL) "▶ All apps (${filtered.size})" else "  All apps",
            "", "filter_all")

        items += SettingsItem.Header("Applications  (${filtered.size})")
        for (app in filtered) {
            val label = try { pm.getApplicationLabel(app).toString() } catch (_: Exception) { app.packageName }
            val sys = if ((app.flags and ApplicationInfo.FLAG_SYSTEM) != 0) "SYS" else "USR"
            items += SettingsItem.Row(label, sys, app)
        }

        adapter.update(items)
        setToolbarInfo("${filtered.size} apps")
    }

    override fun onRowSelected(item: SettingsItem.Row, position: Int) {
        when (item.tag) {
            "filter_user" -> { filter = Filter.USER;   loadApps() }
            "filter_sys"  -> { filter = Filter.SYSTEM; loadApps() }
            "filter_all"  -> { filter = Filter.ALL;    loadApps() }
            is ApplicationInfo -> showAppDialog(item.tag)
        }
    }

    private fun showAppDialog(app: ApplicationInfo) {
        val pm = packageManager
        val label = pm.getApplicationLabel(app).toString()
        val pkg   = app.packageName
        val pi    = try { pm.getPackageInfo(pkg, 0) } catch (_: Exception) { null }
        val ver   = pi?.versionName ?: "?"
        val sys   = (app.flags and ApplicationInfo.FLAG_SYSTEM) != 0
        val apkSize = try { java.io.File(app.sourceDir).length() / 1048576L } catch (_: Exception) { -1L }
        val enabled = app.enabled

        val msg = buildString {
            append("Package: $pkg\n")
            append("Version: $ver\n")
            append("Type: ${if (sys) "System" else "User"}\n")
            append("APK size: ${if (apkSize < 0) "?" else "$apkSize MB"}\n")
            append("Enabled: $enabled")
        }

        AlertDialog.Builder(this)
            .setTitle(label)
            .setMessage(msg)
            .setPositiveButton("Open") { _, _ ->
                val intent = pm.getLaunchIntentForPackage(pkg)
                if (intent != null) startActivity(intent)
                else Toast.makeText(this, "No launch intent", Toast.LENGTH_SHORT).show()
            }
            .setNeutralButton("Settings") { _, _ ->
                startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", pkg, null)))
            }
            .setNegativeButton(if (sys) "Force stop" else "Uninstall") { _, _ ->
                if (sys) forceStop(pkg, label) else uninstall(pkg)
            }
            .show()
    }

    /**
     * Uninstall a user app via the system package installer (no root needed).
     * The user confirms in the system dialog, then we reload on return.
     */
    private fun uninstall(pkg: String) {
        try {
            val intent = Intent(Intent.ACTION_DELETE, Uri.fromParts("package", pkg, null))
            startActivity(intent)
            handler.postDelayed({ loadApps() }, 1500)
        } catch (e: Exception) {
            Toast.makeText(this, "Uninstall failed: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    /**
     * Force-stop an app. Without root the framework restricts killBackgroundProcesses
     * to our own UID's cached processes, so we also route the user to app details
     * where the system Force Stop button lives.
     */
    private fun forceStop(pkg: String, label: String) {
        try {
            val am = getSystemService(ACTIVITY_SERVICE) as android.app.ActivityManager
            am.killBackgroundProcesses(pkg)
            Toast.makeText(this, "Requested stop of $label", Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {}
        // System force-stop button (works for system apps too, user confirms)
        startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", pkg, null)))
    }
}
