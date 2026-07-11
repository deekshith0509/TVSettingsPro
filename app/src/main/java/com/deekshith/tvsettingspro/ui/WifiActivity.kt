package com.deekshith.tvsettingspro.ui

import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.wifi.WifiManager
import android.os.Handler
import android.widget.Toast

class WifiActivity : BaseSettingsActivity() {

    private lateinit var wm: WifiManager
    private val handler = Handler()
    private var scanResults: List<android.net.wifi.ScanResult> = emptyList()

    private val scanReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            scanResults = wm.scanResults ?: emptyList()
            refreshList()
        }
    }

    override fun screenTitle() = "Wi-Fi"

    override fun onBuildContent() {
        wm = getSystemService(WIFI_SERVICE) as WifiManager
        refreshList()
        setupRowClick()
    }

    override fun onResume() {
        super.onResume()
        registerReceiver(scanReceiver, IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION))
        wm.startScan()
    }

    override fun onPause() {
        super.onPause()
        try { unregisterReceiver(scanReceiver) } catch (_: Exception) {}
    }

    private fun refreshList() {
        val items = mutableListOf<SettingsItem>()
        val info = wm.connectionInfo

        // Current connection
        items += SettingsItem.Header("Current Connection")
        val ssid = info?.ssid?.trim('"') ?: "—"
        items += SettingsItem.Row("Status",  if (wm.isWifiEnabled) "Connected: $ssid" else "Wi-Fi OFF")
        items += SettingsItem.Row("IP",      int2ip(info?.ipAddress ?: 0))
        items += SettingsItem.Row("Signal",  "${info?.rssi} dBm  |  ${info?.linkSpeed} Mbps")

        // Actions
        items += SettingsItem.Header("Actions")
        items += SettingsItem.Row(if (wm.isWifiEnabled) "Turn Wi-Fi OFF" else "Turn Wi-Fi ON", "", "toggle")
        items += SettingsItem.Row("Scan for networks", "", "scan")
        items += SettingsItem.Row("Forget current network", "", "forget")

        // Nearby networks
        if (scanResults.isNotEmpty()) {
            items += SettingsItem.Header("Nearby Networks  (${scanResults.size})")
            scanResults.sortedByDescending { it.level }.forEach { r ->
                val bars = signalBars(r.level)
                val lock = if (r.capabilities.contains("WPA") || r.capabilities.contains("WEP")) "🔒" else "🔓"
                items += SettingsItem.Row("$bars $lock  ${r.SSID}", "${r.level} dBm", r)
            }
        } else {
            items += SettingsItem.Header("Nearby Networks")
            items += SettingsItem.Row("Press Scan to search…", "", null)
        }

        adapter.update(items)
        setToolbarInfo(if (wm.isWifiEnabled) "ON" else "OFF")
    }

    override fun onRowSelected(item: SettingsItem.Row, position: Int) {
        when (item.tag) {
            "toggle" -> {
                wm.isWifiEnabled = !wm.isWifiEnabled
                handler.postDelayed({ refreshList() }, 800)
            }
            "scan" -> {
                wm.startScan()
                Toast.makeText(this, "Scanning…", Toast.LENGTH_SHORT).show()
            }
            "forget" -> {
                val net = wm.connectionInfo?.networkId ?: -1
                if (net >= 0) { wm.removeNetwork(net); wm.saveConfiguration() }
                Toast.makeText(this, "Network removed", Toast.LENGTH_SHORT).show()
                handler.postDelayed({ refreshList() }, 500)
            }
            is android.net.wifi.ScanResult -> {
                showNetworkDialog(item.tag)
            }
        }
    }

    private fun showNetworkDialog(r: android.net.wifi.ScanResult) {
        AlertDialog.Builder(this)
            .setTitle(r.SSID)
            .setMessage("Signal: ${r.level} dBm\nSecurity: ${r.capabilities}\nFreq: ${r.frequency} MHz")
            .setPositiveButton("Connect") { _, _ ->
                Toast.makeText(this, "Use system Wi-Fi settings to connect to new networks", Toast.LENGTH_LONG).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun signalBars(rssi: Int) = when {
        rssi >= -55 -> "▂▄▆█"
        rssi >= -65 -> "▂▄▆_"
        rssi >= -75 -> "▂▄__"
        else        -> "▂___"
    }

    private fun int2ip(ip: Int): String {
        if (ip == 0) return "—"
        return "${ip and 0xFF}.${(ip shr 8) and 0xFF}.${(ip shr 16) and 0xFF}.${(ip shr 24) and 0xFF}"
    }
}
