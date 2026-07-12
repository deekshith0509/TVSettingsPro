package com.deekshith.tvsettingspro.ui

import android.app.ActivityManager
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Handler
import android.widget.Toast
import com.deekshith.tvsettingspro.util.AppScanner
import com.deekshith.tvsettingspro.util.SettingsEngine

/**
 * One-tap "Optimize this TV".
 *
 * Bundles the safe, measurable, reversible speed-ups for this weak Amlogic box:
 *   1. Animation scale -> 0x / off (needs WRITE_SECURE_SETTINGS; UI feels instant)
 *   2. Kill 3rd-party background processes (frees the 2 cores + RAM)
 *   3. Clear our cache (frees a little /data)
 * Then it surfaces the biggest remaining win it CANNOT do safely on its own:
 * removing boot-time auto-start bloat (Facebook / Prime), with copyable commands.
 *
 * Everything is measured before/after so the user sees real numbers, and every
 * step is reversible.
 */
class OptimizeActivity : BaseSettingsActivity() {

    private val handler = Handler()
    private var lastReport: String? = null

    override fun screenTitle() = "Optimize this TV"

    override fun onBuildContent() {
        buildList()
        setupRowClick()
    }

    override fun onResume() {
        super.onResume()
        buildList()
    }

    private fun buildList() {
        val items = mutableListOf<SettingsItem>()
        val granted = SettingsEngine.canWriteSecure(this)

        items += SettingsItem.Header("One-tap")
        items += SettingsItem.Row("⚡ Optimize now", "run all safe steps", "optimize")
        lastReport?.let { items += SettingsItem.Row("Last result", it, null) }

        items += SettingsItem.Header("What it does")
        items += SettingsItem.Row("1. Animations OFF (0x)",
            if (granted) currentAnim() else "needs grant", "anim")
        items += SettingsItem.Row("2. Free background apps", "kills 3rd-party procs", null)
        items += SettingsItem.Row("3. Clear cache", "frees storage", null)

        // Biggest remaining win: remove boot auto-start bloat.
        val autostart = AppScanner.autoStartApps(this).filter { !it.isSystem || AppScanner.isBloat(it.packageName) }
        items += SettingsItem.Header("Recommended: remove boot bloat (${autostart.size})")
        if (autostart.isEmpty()) {
            items += SettingsItem.Row("No auto-start bloat found", "clean", null)
        } else {
            autostart.forEach { f ->
                items += SettingsItem.Row(f.label, "auto-starts", AutoTag(f.packageName, f.label))
            }
        }

        adapter.update(items)
        setToolbarInfo(if (granted) "ready" else "grant for full effect")
    }

    private fun currentAnim(): String =
        (SettingsEngine.get(this, SettingsEngine.Table.GLOBAL, "window_animation_scale") ?: "1") + "x"

    private data class AutoTag(val pkg: String, val label: String)

    override fun onRowSelected(item: SettingsItem.Row, position: Int) {
        when (val tag = item.tag) {
            "optimize" -> runOptimize()
            "anim" -> setAnimations()
            is AutoTag -> showRemove(tag)
        }
    }

    private fun runOptimize() {
        val am = getSystemService(ACTIVITY_SERVICE) as ActivityManager
        val pm = packageManager
        val beforeRam = memAvailMb()

        val steps = StringBuilder()

        // 1. Animations
        if (SettingsEngine.canWriteSecure(this)) {
            listOf("window_animation_scale", "transition_animation_scale", "animator_duration_scale").forEach {
                SettingsEngine.put(this, SettingsEngine.Table.GLOBAL, it, "0")
            }
            steps.append("Animations off (0x); ")
        } else {
            steps.append("Animations skipped (no grant); ")
        }

        // 2. Kill 3rd-party background procs
        var killed = 0
        try {
            @Suppress("DEPRECATION")
            for (proc in am.runningAppProcesses ?: emptyList()) {
                for (pkg in proc.pkgList ?: emptyArray()) {
                    if (pkg == packageName) continue
                    val ai = try { pm.getApplicationInfo(pkg, 0) } catch (_: Exception) { continue }
                    if ((ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0) continue
                    try { am.killBackgroundProcesses(pkg); killed++ } catch (_: Exception) {}
                }
            }
        } catch (_: Exception) {}
        steps.append("$killed apps freed; ")

        // 3. Clear our cache
        try { cacheDir.deleteRecursively(); externalCacheDir?.deleteRecursively() } catch (_: Exception) {}
        steps.append("cache cleared")

        handler.postDelayed({
            val freed = (memAvailMb() - beforeRam).coerceAtLeast(0)
            lastReport = "+${freed}MB RAM • $steps"
            AlertDialog.Builder(this)
                .setTitle("Optimized ✓")
                .setMessage("$steps\n\nRAM freed: ~${freed} MB\n\nTip: for the biggest gain, remove " +
                    "boot-time bloat (Facebook / Prime) listed below - it stops them running from startup.")
                .setPositiveButton("OK", null)
                .show()
            buildList()
        }, 900)
    }

    private fun setAnimations() {
        if (!SettingsEngine.canWriteSecure(this)) {
            Toast.makeText(this, "Grant WRITE_SECURE_SETTINGS in Power Tools first", Toast.LENGTH_LONG).show()
            return
        }
        val labels = arrayOf("Off (fastest)", "0.5x", "1x (default)")
        val vals = arrayOf("0", "0.5", "1")
        AlertDialog.Builder(this)
            .setTitle("Animation scale")
            .setItems(labels) { _, i ->
                listOf("window_animation_scale", "transition_animation_scale", "animator_duration_scale").forEach {
                    SettingsEngine.put(this, SettingsEngine.Table.GLOBAL, it, vals[i])
                }
                Toast.makeText(this, "Animations: ${labels[i]}", Toast.LENGTH_SHORT).show()
                buildList()
            }.show()
    }

    private fun showRemove(tag: AutoTag) {
        val cmd = "adb shell pm uninstall --user 0 ${tag.pkg}"
        AlertDialog.Builder(this)
            .setTitle(tag.label)
            .setMessage("${tag.pkg}\n\nThis auto-starts at boot and runs in the background. " +
                "Remove it for the current user (no root, reversible):\n\n$cmd\n\n" +
                "Restore later with pm install -r of its /system APK, or a factory reset.")
            .setPositiveButton("Copy command") { _, _ ->
                val cb = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cb.setPrimaryClip(ClipData.newPlainText("adb", cmd))
                Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show()
            }
            .setNeutralButton("Auto-start manager") { _, _ ->
                startActivity(android.content.Intent(this, AutoStartActivity::class.java))
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun memAvailMb(): Long {
        val am = getSystemService(ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        return mi.availMem / 1048576L
    }
}
