package com.deekshith.tvsettingspro.ui

import android.content.Intent
import android.net.VpnService
import android.os.Handler
import android.util.Log
import android.view.KeyEvent
import android.widget.Toast
import com.deekshith.tvsettingspro.service.AdBlockVpnService

class AdBlockerActivity : BaseSettingsActivity() {

    private val handler = Handler()
    private val refreshRunnable = object : Runnable {
        override fun run() { refreshStatus(); handler.postDelayed(this, 2000) }
    }

    companion object { const val VPN_REQ = 100 }

    override fun screenTitle() = "Privacy Guard"

    override fun onBuildContent() {
        buildList()
        setupRowClick()
    }

    override fun onResume() {
        super.onResume()
        handler.post(refreshRunnable)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(refreshRunnable)
    }

    private fun buildList() {
        val running = AdBlockVpnService.isRunning.get()
        val prefs = getSharedPreferences("tvsettings", MODE_PRIVATE)
        val dns = prefs.getString(AdBlockVpnService.PREF_DNS, "94.140.14.14") ?: "94.140.14.14"
        AdBlockVpnService.loadCustom(this)

        val items = mutableListOf<SettingsItem>()

        items += SettingsItem.Header("Status")
        items += SettingsItem.Row(
            "Privacy Guard",
            if (running) "ON — blocking trackers & proxyware" else "OFF",
            "toggle"
        )
        items += SettingsItem.Row(
            "What it does",
            "Blocks ad/tracker/proxyware domains network-wide. YouTube ads: use SmartTube.",
            null
        )
        items += SettingsItem.Row("DNS Server", dns, null)
        items += SettingsItem.Row("Block rules", "${AdBlockVpnService.ruleCount()} domains", null)
        items += SettingsItem.Row("Blocked this session", "${AdBlockVpnService.totalBlocked.get()}", null)

        items += SettingsItem.Header("DNS Provider")
        items += SettingsItem.Row(
            "${if (dns == "94.140.14.14") "▶ " else "  "}AdGuard DNS",
            "94.140.14.14", "dns_adguard")
        items += SettingsItem.Row(
            "${if (dns == "45.90.28.0") "▶ " else "  "}NextDNS (no-ads)",
            "45.90.28.0", "dns_nextdns")
        items += SettingsItem.Row(
            "${if (dns == "1.1.1.1") "▶ " else "  "}Cloudflare DNS",
            "1.1.1.1", "dns_cloudflare")
        items += SettingsItem.Row(
            "${if (dns == "8.8.8.8") "▶ " else "  "}Google DNS",
            "8.8.8.8", "dns_google")

        // Custom user domains - added/removed live
        items += SettingsItem.Header("Custom Blocked Domains")
        items += SettingsItem.Row("+ Add domain to block", "", "add_domain")
        val custom = AdBlockVpnService.customBlocked.toList().sorted()
        if (custom.isEmpty()) {
            items += SettingsItem.Row("(none added)", "", null)
        } else {
            custom.forEach { d -> items += SettingsItem.Row(d, "remove", CustomDomain(d)) }
        }

        items += SettingsItem.Header("Blocked Domains Log")
        val log = synchronized(AdBlockVpnService.blockedQueries) {
            AdBlockVpnService.blockedQueries.take(25).toList()
        }
        if (log.isEmpty()) {
            items += SettingsItem.Row("No blocked queries yet", "", null)
        } else {
            log.forEach { entry ->
                items += SettingsItem.Row(entry.domain, "BLOCKED [${entry.rule}]", null)
            }
        }

        adapter.update(items)
        setToolbarInfo(if (running) "ON" else "OFF")
    }

    private data class CustomDomain(val domain: String)

    private fun refreshStatus() {
        buildList()
    }

    override fun onRowSelected(item: SettingsItem.Row, position: Int) {
        when (val tag = item.tag) {
            "toggle" -> toggleVpn()
            "dns_adguard"   -> setDns("94.140.14.14")
            "dns_nextdns"   -> setDns("45.90.28.0")
            "dns_cloudflare"-> setDns("1.1.1.1")
            "dns_google"    -> setDns("8.8.8.8")
            "add_domain"    -> promptAddDomain()
            is CustomDomain -> confirmRemoveDomain(tag.domain)
        }
    }

    private fun promptAddDomain() {
        val input = android.widget.EditText(this).apply {
            hint = "e.g. ads.example.com"
            inputType = android.text.InputType.TYPE_TEXT_VARIATION_URI
        }
        android.app.AlertDialog.Builder(this)
            .setTitle("Block a domain")
            .setView(input)
            .setPositiveButton("Add") { _, _ ->
                val d = input.text.toString().trim()
                if (d.isNotEmpty()) {
                    AdBlockVpnService.addCustom(this, d)
                    Toast.makeText(this, "Blocking $d", Toast.LENGTH_SHORT).show()
                    // restart VPN so the new rule takes effect immediately
                    if (AdBlockVpnService.isRunning.get()) {
                        startService(Intent(this, AdBlockVpnService::class.java).setAction(AdBlockVpnService.ACTION_STOP))
                        handler.postDelayed({ doStartVpn() }, 700)
                    }
                    buildList()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun confirmRemoveDomain(domain: String) {
        android.app.AlertDialog.Builder(this)
            .setTitle("Remove rule")
            .setMessage("Stop blocking $domain?")
            .setPositiveButton("Remove") { _, _ ->
                AdBlockVpnService.removeCustom(this, domain)
                if (AdBlockVpnService.isRunning.get()) {
                    startService(Intent(this, AdBlockVpnService::class.java).setAction(AdBlockVpnService.ACTION_STOP))
                    handler.postDelayed({ doStartVpn() }, 700)
                }
                buildList()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun toggleVpn() {
        if (AdBlockVpnService.isRunning.get()) {
            startService(Intent(this, AdBlockVpnService::class.java)
                .setAction(AdBlockVpnService.ACTION_STOP))
            handler.postDelayed({ buildList() }, 600)
        } else {
            startVpn()
        }
    }

    private fun startVpn() {
        val intent = try { VpnService.prepare(this) } catch (e: Exception) { null }
        if (intent != null) {
            try { startActivityForResult(intent, VPN_REQ) }
            catch (e: android.content.ActivityNotFoundException) { doStartVpn() }
        } else {
            doStartVpn()
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == VPN_REQ && resultCode == RESULT_OK) doStartVpn()
    }

    private fun doStartVpn() {
        startService(Intent(this, AdBlockVpnService::class.java)
            .setAction(AdBlockVpnService.ACTION_START))
        handler.postDelayed({ buildList() }, 1000)
    }

    private fun setDns(dns: String) {
        getSharedPreferences("tvsettings", MODE_PRIVATE).edit()
            .putString(AdBlockVpnService.PREF_DNS, dns).apply()
        AdBlockVpnService.upstreamDns = dns
        if (AdBlockVpnService.isRunning.get()) {
            startService(Intent(this, AdBlockVpnService::class.java)
                .setAction(AdBlockVpnService.ACTION_STOP))
            handler.postDelayed({ doStartVpn() }, 700)
        } else {
            buildList()
        }
        Toast.makeText(this, "DNS: $dns", Toast.LENGTH_SHORT).show()
    }
}
