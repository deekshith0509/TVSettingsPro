package com.deekshith.tvsettingspro.ui

import android.app.AlertDialog
import android.os.Build
import android.os.Handler
import android.widget.Toast
import com.deekshith.tvsettingspro.util.AppScanner
import java.io.BufferedReader
import java.io.InputStreamReader

class DeveloperToolsActivity : BaseSettingsActivity() {

    private val handler = Handler()
    private var findings: List<AppScanner.Finding> = emptyList()
    private var scanError: String? = null

    override fun screenTitle() = "Developer Tools"

    override fun onBuildContent() {
        buildList()
        setupRowClick()
        // Kick off the dynamic scan in the background
        rescan()
    }

    private fun buildList() {
        val items = mutableListOf<SettingsItem>()

        items += SettingsItem.Header("System Info")
        items += SettingsItem.Row("Build fingerprint", Build.FINGERPRINT, "copy_fp")
        items += SettingsItem.Row("Android ID", getAndroidId(), "copy_aid")

        items += SettingsItem.Header("ADB")
        items += SettingsItem.Row("ADB status", getAdbStatus(), "adb_status")
        items += SettingsItem.Row("Enable USB Debugging", "", "adb_enable")

        items += SettingsItem.Header("Logcat")
        items += SettingsItem.Row("View last 50 lines",  "", "logcat_50")
        items += SettingsItem.Row("View AdBlocker log",  "", "logcat_vpn")
        items += SettingsItem.Row("Clear logcat",        "", "logcat_clear")

        // Dynamic security scan - results computed live from installed packages
        items += SettingsItem.Header("Security Scan  (${findings.size} flagged)")
        items += SettingsItem.Row("Re-scan installed apps", "tap", "rescan")
        when {
            scanError != null ->
                items += SettingsItem.Row("Scan error: $scanError", "re-scan to retry", null)
            findings.isEmpty() ->
                items += SettingsItem.Row("No suspicious apps found", "heuristic review only — not a guarantee", null)
            else -> {
                findings.forEach { f ->
                    val tag = if ((f.severity == AppScanner.Severity.HIGH)) "⚠" else "•"
                    items += SettingsItem.Row("$tag ${f.label}", f.severity.name, f)
                }
            }
        }

        items += SettingsItem.Header("Developer Options")
        items += SettingsItem.Row("Open system Developer Options", "", "dev_opts")
        items += SettingsItem.Row("Open system Settings",          "", "sys_settings")
        items += SettingsItem.Row("Send bug report",               "", "bugreport")

        adapter.update(items)
        setToolbarInfo("${findings.size} flagged")
    }

    private fun rescan() {
        scanError = null
        setToolbarInfo("Scanning…")
        Thread {
            val (result, error) = try {
                AppScanner.scan(this) to null
            } catch (e: Exception) {
                emptyList<AppScanner.Finding>() to e.message
            }
            handler.post {
                findings = result
                scanError = error
                buildList()
            }
        }.also { it.isDaemon = true }.start()
    }

    override fun onRowSelected(item: SettingsItem.Row, position: Int) {
        when (val tag = item.tag) {
            "copy_fp" -> {
                val cm = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                cm.setPrimaryClip(android.content.ClipData.newPlainText("fingerprint", android.os.Build.FINGERPRINT))
                Toast.makeText(this, "Fingerprint copied", Toast.LENGTH_SHORT).show()
            }
            "copy_aid" -> {
                val cm = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                cm.setPrimaryClip(android.content.ClipData.newPlainText("android_id", getAndroidId()))
                Toast.makeText(this, "Android ID copied", Toast.LENGTH_SHORT).show()
            }
            "adb_status" -> {
                val mgr = com.deekshith.tvsettingspro.adb.AdbApp.mgr(this)
                android.app.AlertDialog.Builder(this)
                    .setTitle("ADB Status")
                    .setMessage("State: ${mgr.state.name}\n${mgr.detail}")
                    .setPositiveButton("OK", null).show()
            }
            "logcat_50"    -> showLogcat("logcat -t 50")
            "logcat_vpn"   -> showLogcat("logcat -d -t 100 AdBlockVpn:I VpnControl:I *:S")
            "logcat_clear" -> { Runtime.getRuntime().exec("logcat -c"); Toast.makeText(this,"Cleared",Toast.LENGTH_SHORT).show() }
            "adb_enable"   -> startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
            "dev_opts"     -> startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
            "sys_settings" -> startActivity(android.content.Intent(android.provider.Settings.ACTION_SETTINGS))
            "bugreport"    -> Toast.makeText(this,"Use: adb bugreport", Toast.LENGTH_LONG).show()
            "rescan"       -> rescan()
            is AppScanner.Finding -> showFindingDialog(tag)
        }
    }

    private fun showFindingDialog(f: AppScanner.Finding) {
        val kind = if (f.isSystem) "System app" else "User app"
        val msg = buildString {
            append("Package: ${f.packageName}\n")
            append("Type: $kind\n")
            append("Severity: ${f.severity}\n")
            append("Confidence: ${f.confidence}\n")
            if (f.confidence == AppScanner.Confidence.HEURISTIC) {
                append("Note: Review suggested — heuristic match, not a malware verdict.\n")
            }
            append("\nWhy flagged:\n")
            f.reasons.forEach { append("  • $it\n") }
        }
        AlertDialog.Builder(this)
            .setTitle(f.label)
            .setMessage(msg)
            .setPositiveButton("Open App Settings") { _, _ ->
                startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    android.net.Uri.fromParts("package", f.packageName, null)))
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun showLogcat(cmd: String) {
        Thread {
            val out = try {
                val p = Runtime.getRuntime().exec(cmd)
                BufferedReader(InputStreamReader(p.inputStream)).readText().trim()
            } catch (e: Exception) { "Error: ${e.message}" }
            handler.post {
                AlertDialog.Builder(this)
                    .setTitle("Logcat")
                    .setMessage(out.takeLast(4000))
                    .setPositiveButton("OK", null)
                    .show()
            }
        }.also { it.isDaemon = true }.start()
    }

    private fun getAdbStatus() = com.deekshith.tvsettingspro.adb.AdbApp.mgr(this).state.name

    private fun getAndroidId(): String {
        return android.provider.Settings.Secure.getString(contentResolver,
            android.provider.Settings.Secure.ANDROID_ID) ?: "—"
    }
}
