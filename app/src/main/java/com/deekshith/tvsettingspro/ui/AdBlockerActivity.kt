package com.deekshith.tvsettingspro.ui

import android.app.Activity
import android.content.Intent
import android.net.VpnService
import android.os.Bundle
import android.util.Log
import android.view.KeyEvent
import android.widget.LinearLayout
import android.widget.TextView
import com.deekshith.tvsettingspro.R
import com.deekshith.tvsettingspro.service.AdBlockVpnService

class AdBlockerActivity : Activity() {

    companion object {
        const val TAG = "AdBlockerActivity"
        const val VPN_REQUEST_CODE = 100
    }

    private lateinit var tvVpnStatus: TextView
    private lateinit var tvVpnDns: TextView
    private lateinit var btnVpnToggle: TextView
    private lateinit var tvBlockedLog: TextView
    private var selectedDns = "94.140.14.14"
    private var selectedDnsName = "AdGuard"

    private val updateRunnable = object : Runnable {
        override fun run() {
            updateVpnStatus()
            tvBlockedLog.postDelayed(this, 2000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_ad_blocker)

        tvVpnStatus = findViewById(R.id.tv_vpn_status)
        tvVpnDns = findViewById(R.id.tv_vpn_dns)
        btnVpnToggle = findViewById(R.id.btn_vpn_toggle)
        tvBlockedLog = findViewById(R.id.tv_blocked_log)

        val prefs = getSharedPreferences("tvsettings", MODE_PRIVATE)
        selectedDns = prefs.getString(AdBlockVpnService.PREF_DNS, "94.140.14.14") ?: "94.140.14.14"

        setupButtons()
        updateVpnStatus()
    }

    override fun onResume() {
        super.onResume()
        tvBlockedLog.post(updateRunnable)
    }

    override fun onPause() {
        super.onPause()
        tvBlockedLog.removeCallbacks(updateRunnable)
    }

    private fun setupButtons() {
        findViewById<TextView>(R.id.btn_back).apply {
            setOnClickListener { finish() }
            setOnKeyListener { _, keyCode, event ->
                if (event.action == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_CENTER) {
                    finish(); true
                } else false
            }
        }

        btnVpnToggle.setOnClickListener { toggleVpn() }
        btnVpnToggle.setOnKeyListener { _, keyCode, event ->
            if (event.action == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_CENTER) {
                toggleVpn(); true
            } else false
        }

        // DNS provider buttons - selecting one restarts VPN if running
        setupDnsButton(R.id.btn_dns_adguard, "AdGuard", "94.140.14.14")
        setupDnsButton(R.id.btn_dns_nextdns, "NextDNS", "45.90.28.0")
        setupDnsButton(R.id.btn_dns_cloudflare, "Cloudflare", "1.1.1.1")
    }

    private fun setupDnsButton(id: Int, name: String, dns: String) {
        val btn = findViewById<LinearLayout>(id)
        val action = {
            selectedDns = dns
            selectedDnsName = name
            getSharedPreferences("tvsettings", MODE_PRIVATE).edit()
                .putString(AdBlockVpnService.PREF_DNS, dns).apply()
            AdBlockVpnService.upstreamDns = dns
            tvVpnDns.text = "DNS: $name ($dns)"
            // Restart VPN if running to pick up new DNS
            if (AdBlockVpnService.isRunning.get()) {
                startService(Intent(this, AdBlockVpnService::class.java)
                    .setAction(AdBlockVpnService.ACTION_STOP))
                btnVpnToggle.postDelayed({ startVpn() }, 600)
            }
        }
        btn.setOnClickListener { action() }
        btn.setOnKeyListener { _, keyCode, event ->
            if (event.action == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_CENTER) {
                action(); true
            } else false
        }
    }

    private fun toggleVpn() {
        if (AdBlockVpnService.isRunning.get()) {
            // Must send ACTION_STOP via startService so onStartCommand receives it.
            // stopService() sends no intent and is ignored by our service logic.
            startService(Intent(this, AdBlockVpnService::class.java)
                .setAction(AdBlockVpnService.ACTION_STOP))
            btnVpnToggle.postDelayed({ updateVpnStatus() }, 500)
        } else {
            startVpn()
        }
    }

    private fun startVpn() {
        val intent = try {
            VpnService.prepare(this)
        } catch (e: Exception) {
            Log.w(TAG, "VpnService.prepare() threw: ${e.message}")
            null
        }
        if (intent != null) {
            // Need user permission - handle missing vpndialogs gracefully
            try {
                startActivityForResult(intent, VPN_REQUEST_CODE)
            } catch (e: android.content.ActivityNotFoundException) {
                // This TV has no VPN confirmation dialog package - try direct start
                Log.w(TAG, "VPN dialog not found, attempting direct start")
                doStartVpn()
            }
        } else {
            // Already permitted
            doStartVpn()
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == VPN_REQUEST_CODE && resultCode == RESULT_OK) {
            doStartVpn()
        } else if (requestCode == VPN_REQUEST_CODE) {
            tvVpnStatus.text = "Status: Permission denied"
        }
    }

    private fun doStartVpn() {
        val intent = Intent(this, AdBlockVpnService::class.java)
            .setAction(AdBlockVpnService.ACTION_START)
        startService(intent)
        // Give it a moment to start
        tvVpnStatus.postDelayed({ updateVpnStatus() }, 800)
    }

    private fun updateVpnStatus() {
        val running = AdBlockVpnService.isRunning.get()
        val prefs = getSharedPreferences("tvsettings", MODE_PRIVATE)
        val dns = prefs.getString(AdBlockVpnService.PREF_DNS, "94.140.14.14") ?: "94.140.14.14"

        if (running) {
            tvVpnStatus.text = "Status: ON - Blocking ads"
            tvVpnStatus.setTextColor(0xFF4CAF50.toInt())
            btnVpnToggle.text = "ON"
            btnVpnToggle.setBackgroundColor(0xFF4CAF50.toInt())
        } else {
            tvVpnStatus.text = "Status: OFF"
            tvVpnStatus.setTextColor(0xFFB0BEC5.toInt())
            btnVpnToggle.text = "OFF"
            btnVpnToggle.setBackgroundResource(R.drawable.btn_selector)
        }
        tvVpnDns.text = "DNS: $dns"

        // Update blocked log
        val log = synchronized(AdBlockVpnService.blockedQueries) {
            AdBlockVpnService.blockedQueries.take(20)
        }
        tvBlockedLog.text = if (log.isEmpty()) "No blocked queries yet"
                            else log.joinToString("\n")
    }
}
