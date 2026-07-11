package com.deekshith.tvsettingspro.ui

import android.app.Activity
import android.content.Context
import android.net.wifi.*
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.*
import com.deekshith.tvsettingspro.R

class WifiActivity : Activity() {

    private lateinit var tvStatus: TextView
    private lateinit var tvSsid: TextView
    private lateinit var tvIp: TextView
    private lateinit var tvSignal: TextView
    private lateinit var btnToggle: TextView
    private lateinit var listNetworks: ListView
    private var networks: List<ScanResult> = emptyList()
    private lateinit var wm: WifiManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_wifi)
        wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager

        tvStatus = findViewById(R.id.tv_wifi_status)
        tvSsid = findViewById(R.id.tv_wifi_ssid)
        tvIp = findViewById(R.id.tv_wifi_ip)
        tvSignal = findViewById(R.id.tv_wifi_signal)
        btnToggle = findViewById(R.id.btn_wifi_toggle)
        listNetworks = findViewById(R.id.list_networks)

        setupButtons()
        loadStatus()
        scan()
    }

    private fun setupButtons() {
        btnKey(R.id.btn_back) { finish() }

        btnToggle.setOnClickListener { toggleWifi() }
        btnToggle.setOnKeyListener { _, kc, ev ->
            if (ev.action == KeyEvent.ACTION_DOWN && kc == KeyEvent.KEYCODE_DPAD_CENTER) {
                toggleWifi(); true
            } else false
        }

        btnKey(R.id.btn_scan) { scan() }
        btnKey(R.id.btn_forget) { forgetSelected() }

        listNetworks.setOnItemClickListener { _, _, pos, _ ->
            val net = networks.getOrNull(pos) ?: return@setOnItemClickListener
            connectToNetwork(net)
        }
        listNetworks.onFocusChangeListener = View.OnFocusChangeListener { _, _ -> }
    }

    private fun btnKey(id: Int, action: () -> Unit) {
        val v = findViewById<View>(id)
        v.setOnClickListener { action() }
        v.setOnKeyListener { _, kc, ev ->
            if (ev.action == KeyEvent.ACTION_DOWN && kc == KeyEvent.KEYCODE_DPAD_CENTER) {
                action(); true
            } else false
        }
    }

    private fun loadStatus() {
        val enabled = wm.isWifiEnabled
        btnToggle.text = if (enabled) "Wi-Fi ON" else "Wi-Fi OFF"
        if (!enabled) {
            tvStatus.text = "Status: Disabled"
            return
        }
        val info = wm.connectionInfo
        val ssid = info?.ssid?.replace("\"", "") ?: ""
        tvStatus.text = if (ssid.isNotEmpty()) "Status: Connected" else "Status: Disconnected"
        tvSsid.text = "SSID: ${ssid.ifEmpty { "-" }}"
        val ip = wm.dhcpInfo?.let { intToIp(it.ipAddress) } ?: "-"
        tvIp.text = "IP: $ip"
        val rssi = info?.rssi ?: -100
        val level = WifiManager.calculateSignalLevel(rssi, 5)
        tvSignal.text = "Signal: ${rssi}dBm (${level}/4)"
    }

    private fun intToIp(ip: Int): String {
        return "${ip and 0xFF}.${(ip shr 8) and 0xFF}.${(ip shr 16) and 0xFF}.${(ip shr 24) and 0xFF}"
    }

    private fun toggleWifi() {
        val newState = !wm.isWifiEnabled
        wm.isWifiEnabled = newState
        btnToggle.postDelayed({
            loadStatus()
            if (newState) scan()
        }, 1000)
    }

    private fun scan() {
        if (!wm.isWifiEnabled) return
        wm.startScan()
        listNetworks.postDelayed({
            networks = wm.scanResults.sortedByDescending { it.level }
            listNetworks.adapter = WifiAdapter()
            loadStatus()
        }, 2000)
    }

    private fun connectToNetwork(net: ScanResult) {
        val conf = WifiConfiguration()
        conf.SSID = "\"${net.SSID}\""
        if (net.capabilities.contains("WEP")) {
            Toast.makeText(this, "WEP not supported", Toast.LENGTH_SHORT).show()
            return
        } else if (net.capabilities.contains("PSK")) {
            Toast.makeText(this, "Enter password in system settings for secured networks", Toast.LENGTH_LONG).show()
            return
        } else {
            // Open network
            conf.allowedKeyManagement.set(WifiConfiguration.KeyMgmt.NONE)
            val netId = wm.addNetwork(conf)
            if (netId != -1) {
                wm.disconnect()
                wm.enableNetwork(netId, true)
                wm.reconnect()
                Toast.makeText(this, "Connecting to ${net.SSID}...", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun forgetSelected() {
        val selected = listNetworks.selectedItemPosition
        if (selected < 0) { Toast.makeText(this, "Select a network first", Toast.LENGTH_SHORT).show(); return }
        val net = networks.getOrNull(selected) ?: return
        val configured = wm.configuredNetworks
        val conf = configured?.find { it.SSID == "\"${net.SSID}\"" }
        if (conf != null) {
            wm.removeNetwork(conf.networkId)
            wm.saveConfiguration()
            Toast.makeText(this, "Forgot ${net.SSID}", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, "Not a saved network", Toast.LENGTH_SHORT).show()
        }
    }

    inner class WifiAdapter : BaseAdapter() {
        override fun getCount() = networks.size
        override fun getItem(p: Int) = networks[p]
        override fun getItemId(p: Int) = p.toLong()
        override fun getView(pos: Int, convertView: View?, parent: ViewGroup): View {
            val v = convertView ?: layoutInflater.inflate(R.layout.item_wifi, parent, false)
            val net = networks[pos]
            v.findViewById<TextView>(R.id.tv_ssid).text = net.SSID
            val level = WifiManager.calculateSignalLevel(net.level, 5)
            v.findViewById<TextView>(R.id.tv_signal).text = "${net.level}dBm"
            v.findViewById<TextView>(R.id.tv_lock).text = if (net.capabilities.contains("WPA") || net.capabilities.contains("WEP")) "🔒" else "🔓"
            v.isFocusable = true
            v.isClickable = true
            v.setBackgroundResource(R.drawable.card_selector)
            return v
        }
    }
}
