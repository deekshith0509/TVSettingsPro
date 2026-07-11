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

    private fun loadApps() {
        val pm = packageManager
        val flags = PackageManager.GET_META_DATA
        val all = pm.getInstalledApplications(flags)

        val filtered = when (filter) {
            Filter.USER   -> all.filter { (it.flags and ApplicationInfo.FLAG_SYSTEM) == 0 }
            Filter.SYSTEM -> all.filter { (it.flags and ApplicationInfo.FLAG_SYSTEM) != 0 }
            Filter.ALL    -> all
        }.sortedBy { pm.getApplicationLabel(it).toString().lowercase() }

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
            val label = pm.getApplicationLabel(app).toString()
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
        val ver   = try { pm.getPackageInfo(pkg, 0).versionName } catch (_: Exception) { "?" }

        AlertDialog.Builder(this)
            .setTitle(label)
            .setMessage("Package: $pkg\nVersion: $ver")
            .setPositiveButton("Open") { _, _ ->
                val intent = pm.getLaunchIntentForPackage(pkg)
                if (intent != null) startActivity(intent)
                else Toast.makeText(this, "No launch intent", Toast.LENGTH_SHORT).show()
            }
            .setNeutralButton("Settings") { _, _ ->
                startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", pkg, null)))
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
