package com.deekshith.tvsettingspro.ui

import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.wifi.WifiConfiguration
import android.net.wifi.WifiManager
import android.os.Handler
import android.text.InputType
import android.widget.EditText
import android.widget.Toast
import com.deekshith.tvsettingspro.util.NetworkUtils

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
        // ACCESS_FINE_LOCATION is required to receive scan results on API 23+
        if (android.os.Build.VERSION.SDK_INT >= 23 &&
            checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION), 1)
        } else {
            @Suppress("DEPRECATION") wm.startScan()
        }
    }

    override fun onRequestPermissionsResult(reqCode: Int, perms: Array<String>, grants: IntArray) {
        if (reqCode == 1 && grants.isNotEmpty() &&
            grants[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            @Suppress("DEPRECATION") wm.startScan()
        } else {
            Toast.makeText(this, "Location permission required for Wi-Fi scanning", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onPause() {
        super.onPause()
        try { unregisterReceiver(scanReceiver) } catch (_: Exception) {}
    }

    private fun refreshList() {
        val items = mutableListOf<SettingsItem>()
        val info = wm.connectionInfo

        // Current connection - all values read live from DHCP / WifiInfo
        items += SettingsItem.Header("Current Connection")
        val ssid = info?.ssid?.trim('"') ?: "—"
        items += SettingsItem.Row("Status",  if (wm.isWifiEnabled) "Connected: $ssid" else "Wi-Fi OFF")
        items += SettingsItem.Row("IP",      NetworkUtils.intToIp(info?.ipAddress ?: 0))
        items += SettingsItem.Row("Gateway", NetworkUtils.gateway(this) ?: "—")
        items += SettingsItem.Row("Netmask", NetworkUtils.netmask(this) ?: "—")
        val dns = NetworkUtils.dnsServers(this)
        items += SettingsItem.Row("DNS",     if (dns.isEmpty()) "—" else dns.joinToString("  "))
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
                val lock = if (isSecured(r)) "🔒" else "🔓"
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
                if (android.os.Build.VERSION.SDK_INT >= 29) adb("svc wifi ${if (wm.isWifiEnabled) "disable" else "enable"}") { handler.postDelayed({ refreshList() }, 1500) }
                else {
                    @Suppress("DEPRECATION")
                    wm.isWifiEnabled = !wm.isWifiEnabled
                    handler.postDelayed({ refreshList() }, 800)
                }
            }
            "scan" -> {
                wm.startScan()
                Toast.makeText(this, "Scanning…", Toast.LENGTH_SHORT).show()
            }
            "forget" -> {
                val net = wm.connectionInfo?.networkId ?: -1
                val ok = net >= 0 && wm.removeNetwork(net).also { wm.saveConfiguration() }
                if (!ok) startActivity(android.content.Intent(android.provider.Settings.ACTION_WIFI_SETTINGS))
                else toast("Network removed")
                handler.postDelayed({ refreshList() }, 500)
            }
            is android.net.wifi.ScanResult -> {
                showNetworkDialog(item.tag)
            }
        }
    }

    private fun showNetworkDialog(r: android.net.wifi.ScanResult) {
        val secured = isSecured(r)
        val builder = AlertDialog.Builder(this)
            .setTitle(r.SSID)
            .setMessage("Signal: ${r.level} dBm\nSecurity: ${r.capabilities}\nFreq: ${r.frequency} MHz")
            .setNegativeButton("Cancel", null)

        if (secured) {
            builder.setPositiveButton("Connect…") { _, _ -> promptPasswordAndConnect(r) }
        } else {
            builder.setPositiveButton("Connect") { _, _ -> connect(r, null) }
        }
        builder.show()
    }

    private fun promptPasswordAndConnect(r: android.net.wifi.ScanResult) {
        val input = EditText(this).apply {
            hint = "Password"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        AlertDialog.Builder(this)
            .setTitle("Connect to ${r.SSID}")
            .setView(input)
            .setPositiveButton("Connect") { _, _ -> connect(r, input.text.toString()) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    /**
     * Programmatic Wi-Fi connect. Works on API 22 (this TV) via the classic
     * WifiConfiguration + enableNetwork path. On API 29+ this path is
     * deprecated and silently ignored, so we tell the user to use system UI.
     */
    private fun connect(r: android.net.wifi.ScanResult, password: String?) {
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            startActivity(android.content.Intent(android.provider.Settings.ACTION_WIFI_SETTINGS))
            return
        }
        try {
            if (!wm.isWifiEnabled) wm.isWifiEnabled = true

            val conf = WifiConfiguration()
            conf.SSID = "\"${r.SSID}\""
            val caps = r.capabilities.uppercase()
            when {
                caps.contains("WPA") || caps.contains("WPA2") || caps.contains("PSK") -> {
                    conf.preSharedKey = "\"${password ?: ""}\""
                }
                caps.contains("WEP") -> {
                    conf.wepKeys[0] = "\"${password ?: ""}\""
                    conf.wepTxKeyIndex = 0
                    conf.allowedKeyManagement.set(WifiConfiguration.KeyMgmt.NONE)
                    conf.allowedGroupCiphers.set(WifiConfiguration.GroupCipher.WEP40)
                }
                else -> {
                    conf.allowedKeyManagement.set(WifiConfiguration.KeyMgmt.NONE)
                }
            }

            // Reuse an existing config for this SSID if present
            @Suppress("DEPRECATION")
            val existing = wm.configuredNetworks?.firstOrNull { it.SSID == conf.SSID }
            val netId = if (existing != null) {
                conf.networkId = existing.networkId
                wm.updateNetwork(conf)
            } else {
                wm.addNetwork(conf)
            }

            if (netId == -1) {
                Toast.makeText(this, "Failed to add network config", Toast.LENGTH_LONG).show()
                return
            }
            wm.disconnect()
            wm.enableNetwork(netId, true)
            wm.reconnect()
            wm.saveConfiguration()
            Toast.makeText(this, "Connecting to ${r.SSID}…", Toast.LENGTH_SHORT).show()
            handler.postDelayed({ refreshList() }, 3000)
        } catch (e: Exception) {
            Toast.makeText(this, "Connect error: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun isSecured(r: android.net.wifi.ScanResult): Boolean {
        val c = r.capabilities.uppercase()
        return c.contains("WPA") || c.contains("WEP") || c.contains("PSK")
    }

    private fun signalBars(rssi: Int) = when {
        rssi >= -55 -> "▂▄▆█"
        rssi >= -65 -> "▂▄▆_"
        rssi >= -75 -> "▂▄__"
        else        -> "▂___"
    }
}
