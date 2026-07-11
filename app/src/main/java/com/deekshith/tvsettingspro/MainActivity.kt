package com.deekshith.tvsettingspro

import android.app.Activity
import android.content.Intent
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.GridView
import android.widget.TextView
import android.os.Bundle
import com.deekshith.tvsettingspro.service.AdBlockVpnService
import com.deekshith.tvsettingspro.ui.*

class MainActivity : Activity() {

    private data class Tile(val icon: String, val label: String, val cls: Class<*>)

    private val tiles = listOf(
        Tile("📶", "Wi-Fi",         WifiActivity::class.java),
        Tile("🖥", "Display\n& Sound", DisplaySoundActivity::class.java),
        Tile("📦", "Apps",          AppManagerActivity::class.java),
        Tile("ℹ", "System\nInfo",  SystemInfoActivity::class.java),
        Tile("🌐", "Network\nTest", NetworkTestActivity::class.java),
        Tile("⌨", "Terminal",      TerminalActivity::class.java),
        Tile("🔧", "Dev\nTools",    DeveloperToolsActivity::class.java),
        Tile("🛡", "Ad\nBlocker",   AdBlockerActivity::class.java)
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val grid = findViewById<GridView>(R.id.grid_menu)
        grid.adapter = TileAdapter()
        grid.setOnItemClickListener { _, _, pos, _ ->
            startActivity(Intent(this, tiles[pos].cls))
        }
        grid.setOnKeyListener { _, k, e ->
            if (e.action == KeyEvent.ACTION_DOWN && k == KeyEvent.KEYCODE_DPAD_CENTER) {
                val pos = grid.selectedItemPosition
                if (pos >= 0) startActivity(Intent(this, tiles[pos].cls))
                true
            } else false
        }
        grid.post { grid.requestFocus(); grid.setSelection(0) }
    }

    override fun onResume() {
        super.onResume()
        val wm = getSystemService(WIFI_SERVICE) as android.net.wifi.WifiManager
        val ssid = wm.connectionInfo?.ssid?.trim('"') ?: "—"
        val vpn  = if (AdBlockVpnService.isRunning.get()) " | Ad Blocker ON" else ""
        findViewById<TextView>(R.id.tv_subtitle).text = "WiFi: $ssid$vpn"
    }

    private class TileVH(val icon: TextView, val label: TextView)

    private inner class TileAdapter : BaseAdapter() {
        override fun getCount() = tiles.size
        override fun getItem(p: Int) = tiles[p]
        override fun getItemId(p: Int) = p.toLong()

        override fun getView(pos: Int, convert: View?, parent: ViewGroup): View {
            val view = convert ?: LayoutInflater.from(parent.context)
                .inflate(R.layout.item_menu_tile, parent, false)
                .also { it.tag = TileVH(it.findViewById(R.id.tv_icon), it.findViewById(R.id.tv_label)) }
            val tile = tiles[pos]
            (view.tag as TileVH).apply { icon.text = tile.icon; label.text = tile.label }
            return view
        }
    }
}
