package com.deekshith.tvsettingspro.ui

import android.app.ActivityManager
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import com.deekshith.tvsettingspro.util.NetworkUtils
import java.io.BufferedReader
import java.io.FileReader

class SystemInfoActivity : BaseSettingsActivity() {

    override fun screenTitle() = "System Info"

    override fun onBuildContent() {
        val items = mutableListOf<SettingsItem>()

        // Device
        items += SettingsItem.Header("Device")
        items += SettingsItem.Row("Model",     Build.MODEL)
        items += SettingsItem.Row("Brand",     Build.BRAND)
        items += SettingsItem.Row("Manufacturer", Build.MANUFACTURER)
        items += SettingsItem.Row("Android",   Build.VERSION.RELEASE + "  (API ${Build.VERSION.SDK_INT})")
        items += SettingsItem.Row("Build",     Build.DISPLAY)
        items += SettingsItem.Row("CPU ABI",   supportedAbis())
        items += SettingsItem.Row("Platform",  NetworkUtils.getprop("ro.board.platform") ?: "—")
        items += SettingsItem.Row("Kernel",    System.getProperty("os.version") ?: "—")

        // CPU
        items += SettingsItem.Header("CPU")
        val cpuInfo = readCpuInfo()
        items += SettingsItem.Row("Hardware",  cpuInfo["Hardware"] ?: "—")
        items += SettingsItem.Row("Processor", cpuInfo["Processor"] ?: cpuInfo["model name"] ?: "—")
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

        // Network - all read live
        items += SettingsItem.Header("Network")
        val wm   = getSystemService(WIFI_SERVICE) as WifiManager
        val info = wm.connectionInfo
        items += SettingsItem.Row("SSID",    info?.ssid?.trim('"') ?: "Not connected")
        items += SettingsItem.Row("IP",      NetworkUtils.intToIp(info?.ipAddress ?: 0))
        items += SettingsItem.Row("Gateway", NetworkUtils.gateway(this) ?: "—")
        val dns = NetworkUtils.dnsServers(this)
        items += SettingsItem.Row("DNS",     if (dns.isEmpty()) "—" else dns.joinToString("  "))
        items += SettingsItem.Row("BSSID",   info?.bssid ?: "—")
        items += SettingsItem.Row("RSSI",    "${info?.rssi} dBm")
        items += SettingsItem.Row("Link",    "${info?.linkSpeed} Mbps")

        // Interfaces - enumerated dynamically
        items += SettingsItem.Header("Interfaces")
        val ifaces = NetworkUtils.interfaces()
        if (ifaces.isEmpty()) {
            items += SettingsItem.Row("(none active)", "")
        } else {
            ifaces.forEach { (name, ip, mac) ->
                items += SettingsItem.Row(name, ip)
                items += SettingsItem.Row("  MAC", mac)
            }
        }

        adapter.update(items)
        setToolbarInfo("Read-only")
    }

    @Suppress("DEPRECATION")
    private fun supportedAbis(): String {
        return if (Build.VERSION.SDK_INT >= 21)
            Build.SUPPORTED_ABIS.joinToString(", ")
        else Build.CPU_ABI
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
}

