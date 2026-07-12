package com.deekshith.tvsettingspro.ui

import android.app.AlertDialog
import android.os.Handler
import android.widget.Toast
import com.deekshith.tvsettingspro.util.PictureController

/**
 * System-wide picture controls (saturation / brightness / contrast).
 *
 * Drives the Amlogic video-enhancement hardware through the root system_control
 * service, so changes apply to ALL video output (YouTube/SmartTube, the built-in
 * player, HDMI) and persist. If the DroidLogic service isn't reachable, the
 * screen says so honestly instead of pretending.
 */
class PictureActivity : BaseSettingsActivity() {

    private val handler = Handler()

    override fun screenTitle() = "Picture / Colour"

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
        val writable = PictureController.isWritable(this)

        items += SettingsItem.Header("System-wide picture")
        if (!writable) {
            items += SettingsItem.Row("⚠ Not available on this TV", "why?", "why_blocked")
        }
        items += SettingsItem.Row("Saturation", "${PictureController.getPref(this, "saturation")}%  ${bar(PictureController.getPref(this, "saturation"))}", "saturation")
        items += SettingsItem.Row("Brightness", "${PictureController.getPref(this, "brightness")}%  ${bar(PictureController.getPref(this, "brightness"))}", "brightness")
        items += SettingsItem.Row("Contrast",   "${PictureController.getPref(this, "contrast")}%  ${bar(PictureController.getPref(this, "contrast"))}", "contrast")

        items += SettingsItem.Header("Presets")
        items += SettingsItem.Row("Vivid (high saturation)", "", "preset_vivid")
        items += SettingsItem.Row("Standard (neutral)", "", "preset_std")
        items += SettingsItem.Row("Reset all to neutral (50%)", "", "reset")

        items += SettingsItem.Header("Raw values (amvecm)")
        items += SettingsItem.Row("saturation_hue node", PictureController.readNode(this, PictureController.NODE_SATURATION) ?: "(blocked)", null)

        adapter.update(items)
        setToolbarInfo(if (writable) "hardware ✓" else "blocked (signature perm)")
    }

    private fun bar(percent: Int): String {
        val filled = (percent.coerceIn(0, 100) * 10 / 100)
        return "▕" + "█".repeat(filled) + "░".repeat(10 - filled) + "▏"
    }

    override fun onRowSelected(item: SettingsItem.Row, position: Int) {
        when (item.tag) {
            "why_blocked" -> AlertDialog.Builder(this)
                .setTitle("Why picture control is blocked")
                .setMessage("This TV's video picture engine (Amlogic amvecm) is controlled " +
                    "only by the DroidLogic system_control service, which enforces a " +
                    "SIGNATURE-level permission (droidlogic.permission.SYSTEM_CONTROL).\n\n" +
                    "Signature permissions can't be granted via ADB (unlike " +
                    "WRITE_SECURE_SETTINGS). Only apps signed with the TV maker's key, or " +
                    "root, can change saturation/brightness/contrast for video.\n\n" +
                    "The screen-wide colour option (Display filter) may still work - try it.")
                .setPositiveButton("OK", null)
                .show()
            "saturation" -> pick("saturation") { p -> PictureController.setSaturation(this, p) }
            "brightness" -> pick("brightness") { p -> PictureController.setBrightness(this, p) }
            "contrast"   -> pick("contrast")   { p -> PictureController.setContrast(this, p) }
            "preset_vivid" -> applyPreset(70, 50, 55)
            "preset_std"   -> applyPreset(50, 50, 50)
            "reset"        -> applyPreset(50, 50, 50)
        }
    }

    private fun pick(key: String, apply: (Int) -> Boolean) {
        if (!PictureController.isSupported(this)) {
            Toast.makeText(this, "Not supported on this device", Toast.LENGTH_SHORT).show(); return
        }
        val labels = arrayOf("0%", "10%", "20%", "30%", "40%", "50% (neutral)", "60%", "70%", "80%", "90%", "100%")
        val vals = intArrayOf(0, 10, 20, 30, 40, 50, 60, 70, 80, 90, 100)
        AlertDialog.Builder(this)
            .setTitle("Set ${key.replaceFirstChar { it.uppercase() }}")
            .setItems(labels) { _, i ->
                val p = vals[i]
                val ok = apply(p)
                PictureController.savePref(this, key, p)
                Toast.makeText(this, if (ok) "$key = $p%" else "Write failed", Toast.LENGTH_SHORT).show()
                buildList()
            }.show()
    }

    private fun applyPreset(sat: Int, bri: Int, con: Int) {
        if (!PictureController.isSupported(this)) {
            Toast.makeText(this, "Not supported on this device", Toast.LENGTH_SHORT).show(); return
        }
        PictureController.setSaturation(this, sat); PictureController.savePref(this, "saturation", sat)
        PictureController.setBrightness(this, bri); PictureController.savePref(this, "brightness", bri)
        PictureController.setContrast(this, con);   PictureController.savePref(this, "contrast", con)
        Toast.makeText(this, "Applied", Toast.LENGTH_SHORT).show()
        buildList()
    }
}
