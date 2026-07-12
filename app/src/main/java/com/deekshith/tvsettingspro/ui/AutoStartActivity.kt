package com.deekshith.tvsettingspro.ui

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Handler
import android.widget.Toast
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
            "Turn auto-start off/on",
            "uses reversible pm hide / unhide", "how")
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

    private fun showToggle(a: AppScanner.AutoStart) {
        val off = "adb shell pm hide ${a.packageName}"
        val on = "adb shell pm unhide ${a.packageName}"
        val remove = "adb shell pm uninstall --user 0 ${a.packageName}"
        AlertDialog.Builder(this)
            .setTitle(a.label)
            .setMessage("${a.packageName}\n\n" +
                "Stop auto-start (reversible, no root):\n$off\n\n" +
                "Re-enable:\n$on\n\n" +
                "Or remove entirely (also reversible):\n$remove")
            .setPositiveButton("Copy OFF cmd") { _, _ -> copy(off) }
            .setNeutralButton("Copy ON cmd") { _, _ -> copy(on) }
            .setNegativeButton("App info") { _, _ ->
                startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    android.net.Uri.fromParts("package", a.packageName, null)))
            }
            .show()
    }

    private fun showHow() {
        AlertDialog.Builder(this)
            .setTitle("Auto-start control")
            .setMessage(
                "Android blocks apps from toggling another app's startup without a " +
                "system signature, and this device isn't rooted. The reliable, " +
                "reversible switch that works over ADB is:\n\n" +
                "  pm hide <pkg>    → stops it auto-starting & running\n" +
                "  pm unhide <pkg>  → restores it\n\n" +
                "Pick an app to get its exact command. A hidden app uses zero CPU/RAM " +
                "and won't wake at boot, which is the biggest speed-up on this TV.")
            .setPositiveButton("OK", null)
            .show()
    }

    private fun copy(text: String) {
        val cb = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cb.setPrimaryClip(ClipData.newPlainText("adb", text))
        Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show()
    }
}
