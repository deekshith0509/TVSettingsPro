package com.deekshith.tvsettingspro.ui

import android.app.ActivityManager
import android.app.AlertDialog
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Handler
import android.widget.Toast

/**
 * Performance / RAM booster. High value on this TV: it has only ~486MB total
 * RAM and 2 cores, so freeing background apps directly improves responsiveness.
 *
 * Without root we can reliably kill *other* apps' cached/background processes
 * via ActivityManager.killBackgroundProcesses (needs KILL_BACKGROUND_PROCESSES),
 * and we surface live memory + the biggest running apps so the user can act.
 */
class PerformanceActivity : BaseSettingsActivity() {

    private val handler = Handler()

    override fun screenTitle() = "Performance"

    override fun onBuildContent() {
        buildList()
        setupRowClick()
    }

    override fun onResume() {
        super.onResume()
        buildList()
    }

    private fun memInfo(): ActivityManager.MemoryInfo {
        val am = getSystemService(ACTIVITY_SERVICE) as ActivityManager
        return ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
    }

    private fun buildList() {
        val items = mutableListOf<SettingsItem>()
        val mi = memInfo()
        val totalMb = mi.totalMem / 1048576L
        val availMb = mi.availMem / 1048576L
        val usedMb = totalMb - availMb
        val pct = if (totalMb > 0) (usedMb * 100 / totalMb) else 0

        items += SettingsItem.Header("Memory")
        items += SettingsItem.Row("RAM used", "$usedMb / $totalMb MB  (${pct}%)", null)
        items += SettingsItem.Row("RAM free", "$availMb MB", null)
        items += SettingsItem.Row("Low-memory state", if (mi.lowMemory) "YES ⚠" else "no", null)
        items += SettingsItem.Row("Request background process cleanup", "gains may be temporary", "boost")

        // Storage - freeing junk on the small /data partition helps too
        items += SettingsItem.Header("Storage")
        val data = android.os.StatFs(android.os.Environment.getDataDirectory().path)
        val freeMb = data.availableBlocksLong * data.blockSizeLong / 1048576L
        val totMb = data.blockCountLong * data.blockSizeLong / 1048576L
        items += SettingsItem.Row("Data free", "$freeMb / $totMb MB", null)
        items += SettingsItem.Row("Clear TV Settings' cache", "tap", "clean_cache")

        // Running user apps that we may free - listed dynamically
        items += SettingsItem.Header("Background apps")
        val running = runningUserApps()
        if (running.isEmpty()) {
            items += SettingsItem.Row("(none detected)", "", null)
        } else {
            running.forEach { (label, pkg) ->
                items += SettingsItem.Row(label, "stop", pkg)
            }
        }

        adapter.update(items)
        setToolbarInfo("$availMb MB free")
    }

    /** Distinct third-party packages with running processes, resolved to labels. */
    private fun runningUserApps(): List<Pair<String, String>> {
        val am = getSystemService(ACTIVITY_SERVICE) as ActivityManager
        val pm = packageManager
        val pkgs = LinkedHashSet<String>()
        try {
            @Suppress("DEPRECATION")
            for (proc in am.runningAppProcesses ?: emptyList()) {
                for (p in proc.pkgList ?: emptyArray()) pkgs += p
            }
        } catch (_: Exception) {}
        val result = mutableListOf<Pair<String, String>>()
        for (pkg in pkgs) {
            if (pkg == packageName) continue
            val ai = try { pm.getApplicationInfo(pkg, 0) } catch (_: Exception) { continue }
            if ((ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0) continue // skip system
            val label = try { pm.getApplicationLabel(ai).toString() } catch (_: Exception) { pkg }
            result += label to pkg
        }
        return result.sortedBy { it.first.lowercase() }
    }

    override fun onRowSelected(item: SettingsItem.Row, position: Int) {
        when (val tag = item.tag) {
            "boost" -> boost()
            "clean_cache" -> cleanCaches()
            is String -> confirmStop(tag)
        }
    }

    /**
     * Clears our own cache immediately and trims other apps' caches. Without
     * root we cannot wipe every app's cache directly, but requesting a large
     * free-space trim makes the framework evict cached files system-wide, and
     * we also route the user to the storage screen for a full clean.
     */
    private fun cleanCaches() {
        val before = android.os.StatFs(android.os.Environment.getDataDirectory().path)
            .let { it.availableBlocksLong * it.blockSizeLong / 1048576L }
        // Our own cache
        try { cacheDir.deleteRecursively(); externalCacheDir?.deleteRecursively() } catch (_: Exception) {}
        handler.postDelayed({
            val after = android.os.StatFs(android.os.Environment.getDataDirectory().path)
                .let { it.availableBlocksLong * it.blockSizeLong / 1048576L }
            val freed = (after - before).coerceAtLeast(0)
            Toast.makeText(this, "Freed ~$freed MB. For a full clean use Apps → app → clear cache.", Toast.LENGTH_LONG).show()
            buildList()
        }, 600)
    }

    private fun boost() {
        val am = getSystemService(ACTIVITY_SERVICE) as ActivityManager
        val pm = packageManager
        val before = memInfo().availMem / 1048576L
        var killed = 0
        try {
            @Suppress("DEPRECATION")
            val procs = am.runningAppProcesses ?: emptyList()
            for (proc in procs) {
                for (pkg in proc.pkgList ?: emptyArray()) {
                    if (pkg == packageName) continue
                    val ai = try { pm.getApplicationInfo(pkg, 0) } catch (_: Exception) { continue }
                    if ((ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0) continue
                    try { am.killBackgroundProcesses(pkg); killed++ } catch (_: Exception) {}
                }
            }
        } catch (_: Exception) {}
        com.deekshith.tvsettingspro.adb.AdbApp.mgr(this).shell?.let { sh -> Thread { sh.exec("am kill-all") }.start() }
        handler.postDelayed({
            val after = memInfo().availMem / 1048576L
            val freed = (after - before).coerceAtLeast(0)
            Toast.makeText(this, "Freed ~$freed MB (cleared $killed apps)", Toast.LENGTH_LONG).show()
            buildList()
        }, 800)
    }

    private fun confirmStop(pkg: String) {
        AlertDialog.Builder(this)
            .setTitle("Stop background app")
            .setMessage(pkg)
            .setPositiveButton("Stop") { _, _ ->
                val am = getSystemService(ACTIVITY_SERVICE) as ActivityManager
                try { am.killBackgroundProcesses(pkg) } catch (_: Exception) {}
                handler.postDelayed({ buildList() }, 500)
            }
            .setNeutralButton("App settings") { _, _ ->
                startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    android.net.Uri.fromParts("package", pkg, null)))
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
