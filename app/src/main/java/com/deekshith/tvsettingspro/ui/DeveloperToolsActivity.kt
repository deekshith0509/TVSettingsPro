package com.deekshith.tvsettingspro.ui

import android.app.AlertDialog
import android.os.Build
import android.os.Handler
import android.widget.Toast
import java.io.BufferedReader
import java.io.InputStreamReader

class DeveloperToolsActivity : BaseSettingsActivity() {

    private val handler = Handler()

    override fun screenTitle() = "Developer Tools"

    override fun onBuildContent() {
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

        items += SettingsItem.Header("Known Proxyware (this TV)")
        items += SettingsItem.Row("com.connectbytes.app",         checkPkg("com.connectbytes.app"),     "pkg_connectbytes")
        items += SettingsItem.Row("com.windscribe.vpn",           checkPkg("com.windscribe.vpn"),       "pkg_windscribe")
        items += SettingsItem.Row("com.asocks.app",               checkPkg("com.asocks.app"),           "pkg_asocks")

        items += SettingsItem.Header("Developer Options")
        items += SettingsItem.Row("Open system Developer Options", "", "dev_opts")
        items += SettingsItem.Row("Open system Settings",          "", "sys_settings")
        items += SettingsItem.Row("Send bug report",               "", "bugreport")

        adapter.update(items)
        setupRowClick()
    }

    override fun onRowSelected(item: SettingsItem.Row, position: Int) {
        when (item.tag as? String) {
            "logcat_50"    -> showLogcat("logcat -t 50")
            "logcat_vpn"   -> showLogcat("logcat -d -t 100 AdBlockVpn:I VpnControl:I *:S")
            "logcat_clear" -> { Runtime.getRuntime().exec("logcat -c"); Toast.makeText(this,"Cleared",Toast.LENGTH_SHORT).show() }
            "adb_enable"   -> startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
            "dev_opts"     -> startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
            "sys_settings" -> startActivity(android.content.Intent(android.provider.Settings.ACTION_SETTINGS))
            "bugreport"    -> Toast.makeText(this,"Use: adb bugreport", Toast.LENGTH_LONG).show()
            "pkg_connectbytes", "pkg_windscribe", "pkg_asocks" -> {
                val pkg = when(item.tag) {
                    "pkg_connectbytes" -> "com.connectbytes.app"
                    "pkg_windscribe"   -> "com.windscribe.vpn"
                    else               -> "com.asocks.app"
                }
                showPackageDialog(pkg)
            }
        }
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

    private fun showPackageDialog(pkg: String) {
        val installed = checkPkg(pkg) == "Installed"
        AlertDialog.Builder(this)
            .setTitle(pkg)
            .setMessage(if (installed) "This package is installed (proxyware).\nDisable it?" else "Not installed on this device.")
            .apply {
                if (installed) {
                    setPositiveButton("Open App Settings") { _, _ ->
                        startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            android.net.Uri.fromParts("package", pkg, null)))
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun getAdbStatus(): String {
        return try {
            val p = Runtime.getRuntime().exec("getprop init.svc.adbd")
            BufferedReader(InputStreamReader(p.inputStream)).readLine()?.trim() ?: "unknown"
        } catch (_: Exception) { "unknown" }
    }

    private fun getAndroidId(): String {
        return android.provider.Settings.Secure.getString(contentResolver,
            android.provider.Settings.Secure.ANDROID_ID) ?: "—"
    }

    private fun checkPkg(pkg: String): String {
        return try {
            packageManager.getApplicationInfo(pkg, 0)
            "Installed"
        } catch (_: Exception) { "Not installed" }
    }
}
