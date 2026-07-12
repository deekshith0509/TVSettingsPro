package com.deekshith.tvsettingspro.ui

import android.os.Handler
import com.deekshith.tvsettingspro.util.NetworkUtils
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress

class NetworkTestActivity : BaseSettingsActivity() {

    private val handler = Handler()

    override fun screenTitle() = "Network Test"

    override fun onBuildContent() {
        buildMenu()
        setupRowClick()
    }

    private fun buildMenu() {
        val items = mutableListOf<SettingsItem>()

        // Live network context - detected dynamically, never hardcoded
        val gw = NetworkUtils.gateway(this) ?: "unknown"
        val dns = NetworkUtils.dnsServers(this)
        items += SettingsItem.Header("This Network")
        items += SettingsItem.Row("IP Address", NetworkUtils.wifiIp(this), null)
        items += SettingsItem.Row("Gateway", gw, null)
        items += SettingsItem.Row("Netmask", NetworkUtils.netmask(this) ?: "—", null)
        items += SettingsItem.Row("DNS", if (dns.isEmpty()) "—" else dns.joinToString("  "), null)

        items += SettingsItem.Header("Tests")
        items += SettingsItem.Row("Ping Gateway ($gw)",     "tap to run", "ping_gw")
        items += SettingsItem.Row("Ping 8.8.8.8",           "tap to run", "ping_dns")
        items += SettingsItem.Row("DNS lookup google.com",  "tap to run", "dns_google")
        items += SettingsItem.Row("DNS lookup youtube.com", "tap to run", "dns_yt")
        items += SettingsItem.Row("DNS lookup (ad domain)", "tap to run", "dns_ad")
        items += SettingsItem.Header("Commands")
        items += SettingsItem.Row("ip addr",     "tap to run", "cmd_ip")
        items += SettingsItem.Row("ip route",    "tap to run", "cmd_route")
        items += SettingsItem.Row("netstat",      "tap to run", "cmd_netstat")
        items += SettingsItem.Row("cat /proc/net/dev", "tap to run", "cmd_netdev")
        items += SettingsItem.Header("Results")
        items += SettingsItem.Row("(run a test above)", "", "result")
        adapter.update(items)
        setToolbarInfo("tap a row")
    }

    override fun onRowSelected(item: SettingsItem.Row, position: Int) {
        when (item.tag) {
            "ping_gw"     -> {
                val gw = NetworkUtils.gateway(this) ?: "8.8.8.8"
                runAsync("Ping gateway ($gw)") { shell("ping -c 4 -W 2 $gw") }
            }
            "ping_dns"    -> runAsync("Ping 8.8.8.8")  { shell("ping -c 4 -W 2 8.8.8.8") }
            "dns_google"  -> runAsync("DNS google.com") { resolve("google.com") }
            "dns_yt"      -> runAsync("DNS youtube.com") { resolve("youtube.com") }
            "dns_ad"      -> runAsync("DNS googlesyndication.com") { resolve("googlesyndication.com") }
            "cmd_ip"      -> runAsync("ip addr")   { shell("ip addr") }
            "cmd_route"   -> runAsync("ip route")  { shell("ip route show") }
            "cmd_netstat" -> runAsync("netstat")    { shell("netstat -tuln") }
            "cmd_netdev"  -> runAsync("net/dev")   { shell("cat /proc/net/dev") }
        }
    }

    private fun runAsync(title: String, block: () -> String) {
        adapter.setValue("(run a test above)", "Running…")
        setToolbarInfo("Running: $title")
        Thread {
            val result = try { block() } catch (e: Exception) { "ERROR: ${e.message}" }
            handler.post {
                // Replace result row with full output truncated for display
                val display = result.lines().take(30).joinToString("\n")
                adapter.setValue("(run a test above)", "")
                // Update using setValue won't work for multi-line; rebuild last section
                val newItems = adapter.let {
                    val list = (0 until it.count).map { i -> it.getItem(i) }.toMutableList()
                    val idx = list.indexOfLast { i -> i is SettingsItem.Header && (i as SettingsItem.Header).title == "Results" }
                    if (idx >= 0) {
                        list.subList(idx + 1, list.size).clear()
                        list += SettingsItem.Row(title, "", null)
                        display.lines().forEach { line -> list += SettingsItem.Row(line, "", null) }
                    }
                    list
                }
                adapter.update(newItems)
                setToolbarInfo("Done: $title")
                listView.post { listView.setSelection(adapter.count - 1) }
            }
        }.also { it.isDaemon = true }.start()
    }

    private fun shell(cmd: String): String {
        val p = Runtime.getRuntime().exec(cmd)
        return BufferedReader(InputStreamReader(p.inputStream)).readText().trim()
    }

    private fun resolve(host: String): String {
        return try {
            val addrs = InetAddress.getAllByName(host)
            "$host resolved to:\n" + addrs.joinToString("\n") { "  ${it.hostAddress}" }
        } catch (e: Exception) {
            "$host -> FAILED: ${e.message}"
        }
    }
}
