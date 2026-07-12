package com.deekshith.tvsettingspro.ui

import android.widget.Toast
import com.deekshith.tvsettingspro.util.SettingsEngine
import java.io.File

/**
 * Hardware monitor + HDMI-CEC control.
 *
 * Live readouts (CPU freq per core, temperature, backlight, HDMI output mode)
 * from sysfs, plus HDMI-CEC toggles that are actually writable on this device
 * through the Global settings table (needs the WRITE_SECURE_SETTINGS grant).
 *
 * CPU governor / frequency pinning is intentionally NOT offered: those sysfs
 * nodes are root-only on this device, so we only display them rather than fake
 * a control that would silently fail.
 */
class HardwareActivity : BaseSettingsActivity() {

    override fun screenTitle() = "Hardware & Display"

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
        val canWrite = SettingsEngine.canWriteSecure(this)

        // --- Live hardware readouts ---
        items += SettingsItem.Header("CPU")
        val cores = readCpuFreqs()
        cores.forEachIndexed { i, f -> items += SettingsItem.Row("Core $i", f) }
        items += SettingsItem.Row("Available freqs", readFile("/sys/devices/system/cpu/cpu0/cpufreq/scaling_available_frequencies")
            ?.trim()?.split(" ")?.joinToString(" ") { mhz(it) } ?: "—")
        items += SettingsItem.Row("Governor", readFile("/sys/devices/system/cpu/cpu0/cpufreq/scaling_governor")?.trim() ?: "—")

        items += SettingsItem.Header("Temperature")
        items += SettingsItem.Row("SoC temp", readTemp())

        items += SettingsItem.Header("Display")
        items += SettingsItem.Row("HDMI output mode", readFile("/sys/class/display/mode")?.trim() ?: "—")
        items += SettingsItem.Row("Backlight", readBacklight())

        // --- HDMI-CEC control (writable via Global settings + grant) ---
        items += SettingsItem.Header("HDMI-CEC  ${if (canWrite) "" else "(needs Power Tools grant)"}")
        items += cecRow("CEC control (One-Touch)", "hdmi_control_enabled")
        items += cecRow("ARC audio return", "hdmi_arc_control")
        items += cecRow("Auto-wake TV with device", "hdmi_control_auto_wakeup_enabled")
        items += cecRow("Auto-off devices with TV", "hdmi_control_auto_device_off_enabled")

        adapter.update(items)
        setToolbarInfo(cores.firstOrNull() ?: "")
    }

    private fun cecRow(label: String, key: String): SettingsItem.Row {
        val v = SettingsEngine.get(this, SettingsEngine.Table.GLOBAL, key)
        val on = v == "1"
        return SettingsItem.Row(label, if (v == null) "—" else if (on) "ON" else "OFF", CecTag(key))
    }

    private data class CecTag(val key: String)

    override fun onRowSelected(item: SettingsItem.Row, position: Int) {
        val tag = item.tag
        if (tag is CecTag) {
            if (!SettingsEngine.canWriteSecure(this)) {
                Toast.makeText(this, "Enable WRITE_SECURE_SETTINGS in Power Tools first", Toast.LENGTH_LONG).show()
                return
            }
            val cur = SettingsEngine.get(this, SettingsEngine.Table.GLOBAL, tag.key)
            val newVal = if (cur == "1") "0" else "1"
            val ok = SettingsEngine.put(this, SettingsEngine.Table.GLOBAL, tag.key, newVal)
            Toast.makeText(this, if (ok) "${tag.key} = $newVal" else "Write failed", Toast.LENGTH_SHORT).show()
            buildList()
        }
    }

    private fun readCpuFreqs(): List<String> {
        val out = mutableListOf<String>()
        var i = 0
        while (true) {
            val f = readFile("/sys/devices/system/cpu/cpu$i/cpufreq/scaling_cur_freq") ?: break
            out += mhz(f.trim())
            i++
            if (i > 16) break
        }
        return out
    }

    private fun readTemp(): String {
        val raw = readFile("/sys/class/thermal/thermal_zone0/temp")?.trim() ?: return "—"
        val milli = raw.toLongOrNull() ?: return raw
        // Values are usually milli-degrees C
        val c = if (milli > 1000) milli / 1000.0 else milli.toDouble()
        return "%.1f °C".format(c)
    }

    private fun readBacklight(): String {
        val dir = File("/sys/class/backlight").listFiles()?.firstOrNull() ?: return "—"
        val b = readFile("${dir.absolutePath}/brightness")?.trim() ?: return "—"
        val max = readFile("${dir.absolutePath}/max_brightness")?.trim() ?: "?"
        return "$b / $max"
    }

    private fun mhz(hz: String): String {
        val v = hz.toLongOrNull() ?: return hz
        return "${v / 1000} MHz"
    }

    private fun readFile(path: String): String? =
        try { File(path).takeIf { it.canRead() }?.readText() } catch (_: Exception) { null }
}
