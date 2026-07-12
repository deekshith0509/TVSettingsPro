package com.deekshith.tvsettingspro.ui

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Handler
import android.widget.Toast
import com.deekshith.tvsettingspro.util.SettingsEngine

/**
 * Power Tools = the elevated toolbox.
 *
 * On this Android 5.1.1 box (SELinux disabled) a one-time, reversible ADB grant
 * of WRITE_SECURE_SETTINGS unlocks system-wide control with no root. This screen
 *   1. shows whether that grant is present,
 *   2. gives the exact copy-paste ADB command to enable it,
 *   3. exposes high-value secure/global toggles that need it.
 */
class PowerToolsActivity : BaseSettingsActivity() {

    private val handler = Handler()
    private val pkg get() = packageName

    override fun screenTitle() = "Power Tools"

    override fun onBuildContent() {
        buildList()
        setupRowClick()
    }

    override fun onResume() {
        super.onResume()
        buildList()
    }

    private fun secureOn() = SettingsEngine.canWriteSecure(this)

    private fun buildList() {
        val items = mutableListOf<SettingsItem>()
        val granted = secureOn()

        items += SettingsItem.Header("Elevated Access")
        items += SettingsItem.Row(
            "WRITE_SECURE_SETTINGS",
            if (granted) "GRANTED ✓" else "NOT granted",
            "grant_info"
        )
        if (!granted) {
            items += SettingsItem.Row(
                "How to unlock (one-time)",
                "tap for ADB command",
                "grant_how"
            )
        }

        // These require the grant; show live values so it's obvious they work.
        items += SettingsItem.Header("System Toggles  ${if (granted) "" else "(needs grant)"}")
        items += SettingsItem.Row("Never sleep (display timeout)", neverSleepLabel(), "never_sleep")
        items += toggleRow("ADB debugging", SettingsEngine.Table.GLOBAL, "adb_enabled", "t_adb")
        items += toggleRow("Stay awake while charging", SettingsEngine.Table.GLOBAL, "stay_on_while_plugged_in", "t_stayawake", onValue = "7")
        items += toggleRow("HDMI-CEC control", SettingsEngine.Table.GLOBAL, "hdmi_control_enabled", "t_cec")
        items += toggleRow("Show touches", SettingsEngine.Table.SYSTEM, "show_touches", "t_touches")
        items += toggleRow("Pointer location overlay", SettingsEngine.Table.SYSTEM, "pointer_location", "t_pointer")
        items += SettingsItem.Row("Animation scale", animScaleLabel(), "anim_scale")

        items += SettingsItem.Header("Advanced")
        items += SettingsItem.Row("Secure Settings editor", "read/write any key", "editor")
        items += SettingsItem.Row("Enable ADB over Wi-Fi (port 5555)", "", "adb_wifi")

        adapter.update(items)
        setToolbarInfo(if (granted) "unlocked" else "locked")
    }

    private fun neverSleepLabel(): String {
        val v = SettingsEngine.get(this, SettingsEngine.Table.SYSTEM, "screen_off_timeout")?.toLongOrNull() ?: -1
        return when {
            v < 0 -> "—"
            v >= Int.MAX_VALUE.toLong() -> "NEVER"
            v >= 3600000 -> "${v / 3600000}h"
            v >= 60000 -> "${v / 60000}m"
            else -> "${v / 1000}s"
        }
    }

    private fun toggleRow(
        label: String, table: SettingsEngine.Table, key: String, tag: String, onValue: String = "1"
    ): SettingsItem.Row {
        val cur = SettingsEngine.get(this, table, key)
        val on = cur == onValue || (onValue == "1" && cur != null && cur != "0" && cur.toIntOrNull() ?: 0 > 0)
        return SettingsItem.Row(label, if (cur == null) "—" else if (on) "ON" else "OFF", ToggleSpec(table, key, tag, onValue))
    }

    private data class ToggleSpec(val table: SettingsEngine.Table, val key: String, val tag: String, val onValue: String)

    private fun animScaleLabel(): String {
        val v = SettingsEngine.get(this, SettingsEngine.Table.GLOBAL, "window_animation_scale") ?: "—"
        return "${v}x"
    }

    override fun onRowSelected(item: SettingsItem.Row, position: Int) {
        when (val tag = item.tag) {
            "grant_info", "grant_how" -> showGrantCommand()
            "editor" -> startActivity(android.content.Intent(this, SecureSettingsEditorActivity::class.java))
            "anim_scale" -> pickAnimScale()
            "adb_wifi" -> enableAdbWifi()
            "never_sleep" -> pickSleepTimeout()
            is ToggleSpec -> doToggle(tag)
        }
    }

    private fun pickSleepTimeout() {
        val labels = arrayOf("Never (recommended)", "30 min", "10 min", "5 min", "1 min", "30 sec")
        val ms = longArrayOf(Int.MAX_VALUE.toLong(), 1800000, 600000, 300000, 60000, 30000)
        AlertDialog.Builder(this)
            .setTitle("Display sleep timeout")
            .setItems(labels) { _, i ->
                // screen_off_timeout is a System-table int; WRITE_SETTINGS covers it.
                val ok = SettingsEngine.put(this, SettingsEngine.Table.SYSTEM, "screen_off_timeout", ms[i].toString())
                Toast.makeText(this, if (ok) "Sleep: ${labels[i]}" else "Failed (need WRITE_SETTINGS)", Toast.LENGTH_SHORT).show()
                buildList()
            }.show()
    }

    private fun doToggle(spec: ToggleSpec) {
        if (!secureOn() && spec.table != SettingsEngine.Table.SYSTEM) {
            showGrantCommand(); return
        }
        val cur = SettingsEngine.get(this, spec.table, spec.key)
        val isOn = cur == spec.onValue
        val newVal = if (isOn) "0" else spec.onValue
        val ok = SettingsEngine.put(this, spec.table, spec.key, newVal)
        if (!ok) Toast.makeText(this, "Write failed (need grant?)", Toast.LENGTH_SHORT).show()
        buildList()
    }

    private fun pickAnimScale() {
        if (!secureOn()) { showGrantCommand(); return }
        val labels = arrayOf("Off (0x)", "0.5x", "1x", "1.5x", "2x")
        val vals = arrayOf(0f, 0.5f, 1f, 1.5f, 2f)
        AlertDialog.Builder(this)
            .setTitle("Animation scale (all 3)")
            .setItems(labels) { _, i ->
                com.deekshith.tvsettingspro.util.AnimationController.setAll(this, vals[i])
                Toast.makeText(this, "Animations: ${labels[i]}", Toast.LENGTH_SHORT).show()
                buildList()
            }.show()
    }

    private fun enableAdbWifi() {
        if (!secureOn()) { showGrantCommand(); return }
        // adb_enabled + tcp port. Port prop needs adbd restart; we set what we can.
        SettingsEngine.put(this, SettingsEngine.Table.GLOBAL, "adb_enabled", "1")
        AlertDialog.Builder(this)
            .setTitle("ADB over Wi-Fi")
            .setMessage("ADB debugging enabled.\n\nTo expose it on the network run once:\n\n" +
                "adb tcpip 5555\n\nThen connect from your PC:\n\nadb connect <TV-IP>:5555")
            .setPositiveButton("OK", null)
            .show()
        buildList()
    }

    private fun showGrantCommand() {
        val cmd = "adb shell pm grant $pkg android.permission.WRITE_SECURE_SETTINGS"
        val granted = secureOn()
        val msg = if (granted)
            "Elevated access is active. This device (Android 5.1.1, SELinux off) keeps the grant after reboot.\n\nCommand used:\n$cmd"
        else
            "Run this once from a PC with ADB (reversible, no root):\n\n$cmd\n\n" +
            "Then return here. The grant persists across reboots on this device.\n\n" +
            "To revoke later:\nadb shell pm revoke $pkg android.permission.WRITE_SECURE_SETTINGS"
        AlertDialog.Builder(this)
            .setTitle("Elevated access")
            .setMessage(msg)
            .setPositiveButton("Copy command") { _, _ ->
                val cb = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cb.setPrimaryClip(ClipData.newPlainText("adb", cmd))
                Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Close", null)
            .show()
    }
}
