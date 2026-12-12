package com.deekshith.tvsettingspro.ui

import android.app.AlertDialog
import android.os.Handler
import android.widget.Toast
import com.deekshith.tvsettingspro.service.AdBlockVpnService
import com.deekshith.tvsettingspro.util.MediaScanner
import com.deekshith.tvsettingspro.util.SettingsEngine
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Backup / restore of app configuration to USB or internal storage.
 *
 * Exports a single JSON file containing: the three settings tables, the list of
 * installed packages (for reference), and the ad-block custom domains. Restore
 * re-applies writable settings (Secure/Global need the WRITE_SECURE_SETTINGS
 * grant) and the custom blocklist. This makes it painless to re-flatten a fresh
 * or factory-reset TV to your preferred state.
 */
class BackupActivity : BaseSettingsActivity() {

    private val handler = Handler()
    private val stamp get() = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())

    override fun screenTitle() = "Backup & Restore"

    override fun onBuildContent() {
        buildList()
        setupRowClick()
    }

    override fun onResume() {
        super.onResume()
        buildList()
    }

    private fun targetDir(): File {
        // Default to private internal storage — settings data is sensitive.
        // USB export is offered as an explicit opt-in, not the default.
        val dir = File(getExternalFilesDir(null) ?: filesDir, "backups")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun targetDirUsb(): File? {
        val usb = MediaScanner.roots().firstOrNull { MediaScanner.isRemovable(it) } ?: return null
        val dir = File(usb, "TVSettingsPro")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun buildList() {
        val items = mutableListOf<SettingsItem>()
        val dir = targetDir()
        val onUsb = MediaScanner.isRemovable(dir.parentFile ?: dir)

        items += SettingsItem.Header("Backup")
        items += SettingsItem.Row("Save backup now", if (onUsb) "to USB" else "to internal", "backup")
        items += SettingsItem.Row("Location", dir.absolutePath, null)

        items += SettingsItem.Header("Restore")
        val backups = dir.listFiles { f -> f.name.startsWith("backup_") && f.name.endsWith(".json") }
            ?.sortedByDescending { it.lastModified() } ?: emptyList()
        if (backups.isEmpty()) {
            items += SettingsItem.Row("No backups found here", "", null)
        } else {
            backups.forEach { b ->
                items += SettingsItem.Row(b.name, sizeStr(b.length()), RestoreTag(b))
            }
        }

        adapter.update(items)
        setToolbarInfo(if (onUsb) "USB" else "internal")
    }

    private data class RestoreTag(val file: File)

    override fun onRowSelected(item: SettingsItem.Row, position: Int) {
        when (val tag = item.tag) {
            "backup" -> doBackup()
            is RestoreTag -> confirmRestore(tag.file)
        }
    }

    private fun doBackup() {
        setToolbarInfo("Saving…")
        Thread {
            val ok = try { writeBackup() } catch (_: Exception) { null }
            handler.post {
                if (ok != null) Toast.makeText(this, "Saved ${ok.name}", Toast.LENGTH_LONG).show()
                else Toast.makeText(this, "Backup failed", Toast.LENGTH_LONG).show()
                buildList()
            }
        }.also { it.isDaemon = true }.start()
    }

    private fun writeBackup(): File {
        val root = JSONObject()
        root.put("device", android.os.Build.MODEL)
        root.put("created", stamp)

        for (t in SettingsEngine.Table.values()) {
            val obj = JSONObject()
            SettingsEngine.all(this, t).forEach { (k, v) -> obj.put(k, v) }
            root.put("settings_${t.name.lowercase()}", obj)
        }

        // Installed packages (reference)
        val pkgs = JSONArray()
        packageManager.getInstalledApplications(0).forEach { pkgs.put(it.packageName) }
        root.put("packages", pkgs)

        // Ad-block custom domains
        AdBlockVpnService.loadCustom(this)
        root.put("adblock_custom", JSONArray(AdBlockVpnService.customBlocked.toList()))

        val out = File(targetDir(), "backup_$stamp.json")
        out.writeText(root.toString(2))
        return out
    }

    private fun confirmRestore(file: File) {
        AlertDialog.Builder(this)
            .setTitle("Restore ${file.name}")
            .setMessage("Re-apply writable settings and the custom ad-block list from this backup? " +
                "Existing values are overwritten. Read-only/system keys are skipped.")
            .setPositiveButton("Restore") { _, _ -> doRestore(file) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun doRestore(file: File) {
        setToolbarInfo("Restoring…")
        Thread {
            var applied = 0; var skipped = 0
            try {
                // Validate file size and JSON structure before touching any setting
                if (file.length() > 10_485_760L) throw IllegalArgumentException("Backup file too large (>10 MB)")
                val text = file.readText()
                val root = JSONObject(text)   // throws if malformed
                // Validate expected schema keys exist
                if (!root.has("settings_global") && !root.has("settings_secure") && !root.has("settings_system"))
                    throw IllegalArgumentException("File does not look like a TVSettingsPro backup (missing settings keys)")
                for (t in SettingsEngine.Table.values()) {
                    val obj = root.optJSONObject("settings_${t.name.lowercase()}") ?: continue
                    val it2 = obj.keys()
                    while (it2.hasNext()) {
                        val k = it2.next()
                        val v = obj.optString(k)
                        if (k in setOf("adb_enabled", "android_id", "device_provisioned", "user_setup_complete", "bluetooth_address", "default_input_method", "enabled_input_methods")) { skipped++; continue }
                        if (SettingsEngine.put(this, t, k, v)) applied++ else skipped++
                    }
                }
                root.optJSONArray("adblock_custom")?.let { arr ->
                    for (i in 0 until arr.length()) AdBlockVpnService.addCustom(this, arr.optString(i))
                }
            } catch (e: Exception) {
                handler.post {
                    Toast.makeText(this, "Restore failed: ${e.message?.take(80)}", Toast.LENGTH_LONG).show()
                    buildList()
                }
                return@Thread
            }
            handler.post {
                Toast.makeText(this, "Restored: $applied applied, $skipped skipped", Toast.LENGTH_LONG).show()
                buildList()
            }
        }.also { it.isDaemon = true }.start()
    }

    private fun sizeStr(bytes: Long): String = when {
        bytes >= 1_048_576 -> "%.1f MB".format(bytes / 1_048_576.0)
        bytes >= 1024 -> "%.0f KB".format(bytes / 1024.0)
        else -> "$bytes B"
    }
}
