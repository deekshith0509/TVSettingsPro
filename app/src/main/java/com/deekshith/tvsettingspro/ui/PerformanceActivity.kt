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
        items += SettingsItem.Row("Boost now (free RAM)", "tap", "boost")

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
            is String -> confirmStop(tag)
        }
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
