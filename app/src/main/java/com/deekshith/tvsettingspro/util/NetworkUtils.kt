package com.deekshith.tvsettingspro.util

import android.content.Context
import android.net.wifi.WifiManager
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.NetworkInterface

/**
 * Dynamic network inspection helpers.
 *
 * Nothing here is hardcoded to a specific LAN. Everything is read live from the
 * DHCP lease, the routing table, and the active interfaces so the app adapts to
 * whatever network the TV is actually on.
 */
object NetworkUtils {

    /** Convert a little-endian int IP (as returned by WifiInfo) to dotted string. */
    fun intToIp(ip: Int): String {
        if (ip == 0) return "—"
        return "${ip and 0xFF}.${(ip shr 8) and 0xFF}.${(ip shr 16) and 0xFF}.${(ip shr 24) and 0xFF}"
    }

    /** Current Wi-Fi IPv4 address, or "—" if unavailable. */
    fun wifiIp(ctx: Context): String {
        val wm = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        return intToIp(wm.connectionInfo?.ipAddress ?: 0)
    }

    /**
     * Default gateway address, detected dynamically.
     *
     * Priority: WifiManager DHCP info -> `ip route` default route -> null.
     */
    fun gateway(ctx: Context): String? {
        val wm = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        val gw = wm.dhcpInfo?.gateway ?: 0
        if (gw != 0) return intToIp(gw)
        // Fallback: parse routing table
        return parseDefaultGateway()
    }

    /** DHCP-provided netmask, e.g. 255.255.255.0. */
    fun netmask(ctx: Context): String? {
        val wm = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        val mask = wm.dhcpInfo?.netmask ?: 0
        return if (mask != 0) intToIp(mask) else null
    }

    /** DHCP server address. */
    fun dhcpServer(ctx: Context): String? {
        val wm = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        val s = wm.dhcpInfo?.serverAddress ?: 0
        return if (s != 0) intToIp(s) else null
    }

    /**
     * Active DNS servers, detected dynamically.
     *
     * Priority: WifiManager DHCP dns1/dns2 -> `getprop net.dns*` -> empty list.
     */
    fun dnsServers(ctx: Context): List<String> {
        val out = LinkedHashSet<String>()
        val wm = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        wm.dhcpInfo?.let { d ->
            if (d.dns1 != 0) out += intToIp(d.dns1)
            if (d.dns2 != 0) out += intToIp(d.dns2)
        }
        if (out.isEmpty()) {
            for (prop in listOf("net.dns1", "net.dns2", "net.dns3", "net.dns4")) {
                getprop(prop)?.takeIf { it.isNotBlank() }?.let { out += it }
            }
        }
        return out.toList()
    }

    /** Name of the primary active interface carrying an IPv4 address (wlan0/eth0/...). */
    fun activeInterface(): String? {
        try {
            for (nif in NetworkInterface.getNetworkInterfaces()) {
                if (!nif.isUp || nif.isLoopback) continue
                val hasV4 = nif.inetAddresses.toList().any { !it.isLoopbackAddress && it.address.size == 4 }
                if (hasV4) return nif.name
            }
        } catch (_: Exception) {}
        return null
    }

    /** All non-loopback interfaces with their IPv4 address and MAC. */
    fun interfaces(): List<Triple<String, String, String>> {
        val result = mutableListOf<Triple<String, String, String>>()
        try {
            for (nif in NetworkInterface.getNetworkInterfaces()) {
                if (nif.isLoopback) continue
                val v4 = nif.inetAddresses.toList()
                    .firstOrNull { !it.isLoopbackAddress && it.address.size == 4 }
                    ?.hostAddress ?: continue
                val mac = nif.hardwareAddress?.joinToString(":") { "%02x".format(it) } ?: "—"
                result += Triple(nif.name, v4, mac)
            }
        } catch (_: Exception) {}
        return result
    }

    /** Read a system property via getprop. */
    fun getprop(key: String): String? {
        return try {
            val p = Runtime.getRuntime().exec(arrayOf("getprop", key))
            BufferedReader(InputStreamReader(p.inputStream)).readLine()?.trim()
        } catch (_: Exception) { null }
    }

    /** True if the device currently has internet connectivity. Uses NetworkCapabilities on API 23+. */
    @Suppress("DEPRECATION")
    fun isConnected(ctx: Context): Boolean {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        return if (android.os.Build.VERSION.SDK_INT >= 23) {
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } else {
            cm.activeNetworkInfo?.isConnected == true
        }
    }

    /** Active transport type: "Wi-Fi", "Ethernet", "Cellular", "Offline", or "Unknown". */
    @Suppress("DEPRECATION")
    fun connectionType(ctx: Context): String {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        return if (android.os.Build.VERSION.SDK_INT >= 23) {
            val network = cm.activeNetwork ?: return "Offline"
            val caps = cm.getNetworkCapabilities(network) ?: return "Unknown"
            when {
                caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)     -> "Wi-Fi"
                caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
                caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular"
                else -> "Unknown"
            }
        } else {
            cm.activeNetworkInfo?.typeName ?: "Unknown"
        }
    }

    private fun parseDefaultGateway(): String? {
        return try {
            val p = Runtime.getRuntime().exec(arrayOf("sh", "-c", "ip route show"))
            BufferedReader(InputStreamReader(p.inputStream)).useLines { lines ->
                lines.firstOrNull { it.startsWith("default") }
                    ?.split(Regex("\\s+"))
                    ?.let { tok -> tok.getOrNull(tok.indexOf("via") + 1) }
            }
        } catch (_: Exception) { null }
    }
}
