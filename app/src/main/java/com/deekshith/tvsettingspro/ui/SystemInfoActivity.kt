package com.deekshith.tvsettingspro.ui

import android.app.ActivityManager
import android.content.Intent
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import java.io.BufferedReader
import java.io.File
import java.io.FileReader

class SystemInfoActivity : BaseSettingsActivity() {

    override fun screenTitle() = "System Info"

    override fun onBuildContent() {
        val items = mutableListOf<SettingsItem>()

        // Device
        items += SettingsItem.Header("Device")
        items += SettingsItem.Row("Model",     Build.MODEL)
        items += SettingsItem.Row("Brand",     Build.BRAND)
        items += SettingsItem.Row("Android",   Build.VERSION.RELEASE + "  (API ${Build.VERSION.SDK_INT})")
        items += SettingsItem.Row("Build",     Build.DISPLAY)
        items += SettingsItem.Row("CPU ABI",   Build.CPU_ABI)

        // CPU
        items += SettingsItem.Header("CPU")
        val cpuInfo = readCpuInfo()
        items += SettingsItem.Row("Hardware",  cpuInfo["Hardware"] ?: "—")
        items += SettingsItem.Row("Processor", cpuInfo["Processor"] ?: "—")
        items += SettingsItem.Row("Cores",     Runtime.getRuntime().availableProcessors().toString())

        // Memory
        items += SettingsItem.Header("Memory")
        val am = getSystemService(ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val total = mi.totalMem / 1048576L
        val avail = mi.availMem / 1048576L
        val used  = total - avail
        items += SettingsItem.Row("Total RAM", "$total MB")
        items += SettingsItem.Row("Used  RAM", "$used MB")
        items += SettingsItem.Row("Free  RAM", "$avail MB")

        // Storage
        items += SettingsItem.Header("Storage")
        val data = StatFs(Environment.getDataDirectory().path)
        val dtotal = data.blockCountLong * data.blockSizeLong / 1073741824L
        val dfree  = data.availableBlocksLong * data.blockSizeLong / 1073741824L
        items += SettingsItem.Row("Data Total", "$dtotal GB")
        items += SettingsItem.Row("Data Free",  "$dfree GB")

        // Network
        items += SettingsItem.Header("Network")
        val wm   = getSystemService(WIFI_SERVICE) as WifiManager
        val info = wm.connectionInfo
        items += SettingsItem.Row("SSID",    info?.ssid?.trim('"') ?: "Not connected")
        items += SettingsItem.Row("IP",      int2ip(info?.ipAddress ?: 0))
        items += SettingsItem.Row("BSSID",   info?.bssid ?: "—")
        items += SettingsItem.Row("RSSI",    "${info?.rssi} dBm")
        items += SettingsItem.Row("Link",    "${info?.linkSpeed} Mbps")

        adapter.update(items)
        setToolbarInfo("Read-only")
    }

    private fun readCpuInfo(): Map<String, String> {
        val map = mutableMapOf<String, String>()
        try {
            BufferedReader(FileReader("/proc/cpuinfo")).use { r ->
                r.lineSequence().forEach { line ->
                    val parts = line.split(":", limit = 2)
                    if (parts.size == 2) map[parts[0].trim()] = parts[1].trim()
                }
            }
        } catch (_: Exception) {}
        return map
    }

    private fun int2ip(ip: Int): String {
        if (ip == 0) return "—"
        return "${ip and 0xFF}.${(ip shr 8) and 0xFF}.${(ip shr 16) and 0xFF}.${(ip shr 24) and 0xFF}"
    }
}
