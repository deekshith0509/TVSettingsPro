package com.deekshith.tvsettingspro.ui

import android.app.Activity
import android.os.AsyncTask
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.widget.ScrollView
import android.widget.TextView
import com.deekshith.tvsettingspro.R
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.*

class NetworkTestActivity : Activity() {

    private lateinit var tvNetStatus: TextView
    private lateinit var tvOutput: TextView
    private lateinit var scrollOutput: ScrollView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_network_test)
        tvNetStatus = findViewById(R.id.tv_net_status)
        tvOutput = findViewById(R.id.tv_output)
        scrollOutput = tvOutput.parent.parent as? ScrollView ?: return

        btnKey(R.id.btn_back) { finish() }
        btnKey(R.id.btn_ping) { runPing(null) }
        btnKey(R.id.btn_ping8) { runPing("8.8.8.8") }
        btnKey(R.id.btn_dns_test) { runDnsTest() }
        btnKey(R.id.btn_speed) { runSpeedTest() }
        btnKey(R.id.btn_traceroute) { runTraceroute() }
        btnKey(R.id.btn_ports) { scanPorts() }

        refreshStatus()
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

    private fun refreshStatus() {
        val wm = applicationContext.getSystemService(WIFI_SERVICE) as android.net.wifi.WifiManager
        val info = wm.connectionInfo
        val ssid = info?.ssid?.replace("\"", "") ?: ""
        val rssi = info?.rssi ?: -100
        val dhcp = wm.dhcpInfo
        val ip = dhcp?.let { intToIp(it.ipAddress) } ?: "-"
        val gw = dhcp?.let { intToIp(it.gateway) } ?: "-"
        val dns1 = dhcp?.let { intToIp(it.dns1) } ?: "-"

        tvNetStatus.text = buildString {
            appendLine("SSID:    ${ssid.ifEmpty { "Not connected" }}")
            appendLine("RSSI:    ${rssi}dBm")
            appendLine("IP:      $ip")
            appendLine("Gateway: $gw")
            appendLine("DNS:     $dns1")
        }
    }

    private fun intToIp(ip: Int): String =
        "${ip and 0xFF}.${(ip shr 8) and 0xFF}.${(ip shr 16) and 0xFF}.${(ip shr 24) and 0xFF}"

    private fun runShell(cmd: String): String {
        return try {
            val p = Runtime.getRuntime().exec(cmd)
            val out = p.inputStream.bufferedReader().readText()
            val err = p.errorStream.bufferedReader().readText()
            p.waitFor()
            out + (if (err.isNotBlank()) "\nSTDERR: $err" else "")
        } catch (e: Exception) { "Error: ${e.message}" }
    }

    private fun runPing(target: String?) {
        val wm = applicationContext.getSystemService(WIFI_SERVICE) as android.net.wifi.WifiManager
        val gw = if (target != null) target else intToIp(wm.dhcpInfo?.gateway ?: 0)
        tvOutput.text = "Pinging $gw..."
        Thread {
            val result = runShell("ping -c 4 -W 2 $gw")
            runOnUiThread { tvOutput.text = result }
        }.start()
    }

    private fun runDnsTest() {
        tvOutput.text = "Testing DNS resolution..."
        Thread {
            val sb = StringBuilder()
            listOf(
                "google.com" to "Regular",
                "googlesyndication.com" to "Ad domain",
                "doubleclick.net" to "Ad domain",
                "8.8.8.8" to "IP (no DNS)"
            ).forEach { (host, label) ->
                try {
                    val start = System.currentTimeMillis()
                    val addr = InetAddress.getByName(host)
                    val elapsed = System.currentTimeMillis() - start
                    sb.appendLine("[$label] $host -> ${addr.hostAddress} (${elapsed}ms)")
                } catch (e: UnknownHostException) {
                    sb.appendLine("[$label] $host -> BLOCKED/NXDOMAIN")
                } catch (e: Exception) {
                    sb.appendLine("[$label] $host -> Error: ${e.message}")
                }
            }
            runOnUiThread { tvOutput.text = sb.toString() }
        }.start()
    }

    private fun runSpeedTest() {
        tvOutput.text = "Speed test: downloading 1MB from Cloudflare..."
        Thread {
            try {
                val start = System.currentTimeMillis()
                val url = URL("https://speed.cloudflare.com/__down?bytes=1000000")
                val conn = url.openConnection() as java.net.HttpURLConnection
                conn.connectTimeout = 5000
                conn.readTimeout = 15000
                val bytes = conn.inputStream.readBytes().size
                val elapsed = (System.currentTimeMillis() - start) / 1000.0
                val mbps = (bytes * 8.0 / (1024 * 1024)) / elapsed
                runOnUiThread { tvOutput.text = String.format("Downloaded %d bytes in %.1fs\nSpeed: %.1f Mbps", bytes, elapsed, mbps) }
            } catch (e: Exception) {
                runOnUiThread { tvOutput.text = "Speed test failed: ${e.message}" }
            }
        }.start()
    }

    private fun runTraceroute() {
        tvOutput.text = "Traceroute to 8.8.8.8..."
        Thread {
            val result = runShell("traceroute -m 10 -w 2 8.8.8.8")
            runOnUiThread { tvOutput.text = result }
        }.start()
    }

    private fun scanPorts() {
        val wm = applicationContext.getSystemService(WIFI_SERVICE) as android.net.wifi.WifiManager
        val gw = intToIp(wm.dhcpInfo?.gateway ?: 0)
        tvOutput.text = "Scanning ports on $gw..."
        Thread {
            val sb = StringBuilder("Open ports on $gw:\n")
            val commonPorts = listOf(21, 22, 23, 25, 53, 80, 443, 8080, 8443, 1194)
            for (port in commonPorts) {
                try {
                    val s = Socket()
                    s.connect(InetSocketAddress(gw, port), 300)
                    s.close()
                    sb.appendLine("  :$port OPEN")
                } catch (e: Exception) {}
            }
            if (sb.lines().count() <= 1) sb.appendLine("  No common ports open")
            runOnUiThread { tvOutput.text = sb.toString() }
        }.start()
    }
}
