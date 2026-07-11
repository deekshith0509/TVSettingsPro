package com.deekshith.tvsettingspro

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.deekshith.tvsettingspro.ui.*

class MainActivity : Activity() {

    data class MenuItem(val label: String, val icon: String, val cls: Class<*>)

    private val items = listOf(
        MenuItem("Wi-Fi", "📶", WifiActivity::class.java),
        MenuItem("Display\n& Sound", "🖥", DisplaySoundActivity::class.java),
        MenuItem("Apps", "📦", AppManagerActivity::class.java),
        MenuItem("System\nInfo", "ℹ", SystemInfoActivity::class.java),
        MenuItem("Network\nTest", "🌐", NetworkTestActivity::class.java),
        MenuItem("Terminal", "⌨", TerminalActivity::class.java),
        MenuItem("Developer\nTools", "🔧", DeveloperToolsActivity::class.java),
        MenuItem("Ad\nBlocker", "🛡", AdBlockerActivity::class.java)
    )

    private lateinit var grid: GridLayout
    private lateinit var tvSubtitle: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        grid = findViewById(R.id.grid_menu)
        tvSubtitle = findViewById(R.id.tv_subtitle)
        buildGrid()
    }

    override fun onResume() {
        super.onResume()
        updateSubtitle()
    }

    private fun updateSubtitle() {
        val wm = getSystemService(WIFI_SERVICE) as android.net.wifi.WifiManager
        val info = wm.connectionInfo
        val ssid = info?.ssid?.replace("\"", "") ?: "Not connected"
        val vpnOn = getSharedPreferences("tvsettings", MODE_PRIVATE)
            .getBoolean("vpn_enabled", false)
        val adStatus = if (vpnOn) "  🛡 Ad Blocker ON" else ""
        tvSubtitle.text = "Wi-Fi: $ssid$adStatus"
    }

    private fun buildGrid() {
        grid.removeAllViews()
        val cols = 4
        val totalW = resources.displayMetrics.widthPixels - (64 * resources.displayMetrics.density).toInt()
        val cellW = totalW / cols
        val cellH = (cellW * 0.85).toInt()
        val margin = (8 * resources.displayMetrics.density).toInt()

        for ((index, item) in items.withIndex()) {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                isFocusable = true
                isFocusableInTouchMode = false
                setBackgroundResource(R.drawable.card_selector)
                setPadding(16, 16, 16, 16)
                tag = index
            }

            val icon = TextView(this).apply {
                text = item.icon
                textSize = 32f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
            }

            val label = TextView(this).apply {
                text = item.label
                textSize = 14f
                gravity = Gravity.CENTER
                setTextColor(0xFFB0BEC5.toInt())
                setPadding(0, 8, 0, 0)
            }

            card.addView(icon)
            card.addView(label)

            val params = GridLayout.LayoutParams().apply {
                width = cellW
                height = cellH
                setMargins(margin, margin, margin, margin)
                columnSpec = GridLayout.spec(index % cols)
                rowSpec = GridLayout.spec(index / cols)
            }
            card.layoutParams = params

            card.setOnClickListener { startActivity(Intent(this, item.cls)) }
            card.setOnKeyListener { _, keyCode, event ->
                if (event.action == KeyEvent.ACTION_DOWN &&
                    keyCode == KeyEvent.KEYCODE_DPAD_CENTER) {
                    startActivity(Intent(this, item.cls))
                    true
                } else false
            }

            grid.addView(card)
        }

        // Set focus on first card after layout
        grid.post {
            grid.getChildAt(0)?.requestFocus()
        }
    }
}
