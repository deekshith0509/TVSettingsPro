package com.deekshith.tvsettingspro

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ListView
import android.widget.TextView
import com.deekshith.tvsettingspro.adb.AdbApp
import com.deekshith.tvsettingspro.adb.AdbConnectionManager
import com.deekshith.tvsettingspro.service.AdBlockVpnService
import com.deekshith.tvsettingspro.ui.*

class MainActivity : Activity(), AdbConnectionManager.Listener {

    private data class Tile(
        val letter: String,
        val color: Int,
        val label: String,
        val cls: Class<*>
    )

    private val tiles = listOf(
        Tile("🔗", 0xFF0D47A1.toInt(), "Harnessing Engine", AdbSetupWizardActivity::class.java),
        Tile("🔥", 0xFFB71C1C.toInt(), "FireTV Unlock",     FireTvUnlockActivity::class.java),
        Tile(">A", 0xFF1B5E20.toInt(), "ADB Console",       AdbConsoleActivity::class.java),
        Tile("⚡", 0xFFF9A825.toInt(), "Optimize this TV",  OptimizeActivity::class.java),
        Tile("YT", 0xFFC62828.toInt(), "YouTube (ad-free)", YouTubeHubActivity::class.java),
        Tile("US", 0xFF00838F.toInt(), "USB Media",         MediaBrowserActivity::class.java),
        Tile("PG", 0xFFB71C1C.toInt(), "Privacy Guard",     AdBlockerActivity::class.java),
        Tile("W",  0xFF1565C0.toInt(), "Wi-Fi",             WifiActivity::class.java),
        Tile("D",  0xFF6A1B9A.toInt(), "Display & Sound",   DisplaySoundActivity::class.java),
        Tile("A",  0xFF2E7D32.toInt(), "Apps",              AppManagerActivity::class.java),
        Tile("DB", 0xFF5D4037.toInt(), "Debloat",           DebloatActivity::class.java),
        Tile("AS", 0xFF455A64.toInt(), "Auto-start Mgr",    AutoStartActivity::class.java),
        Tile("PW", 0xFF283593.toInt(), "Power Tools",       PowerToolsActivity::class.java),
        Tile("HW", 0xFF455A64.toInt(), "Hardware & Display",HardwareActivity::class.java),
        Tile("BK", 0xFF6D4C41.toInt(), "Backup & Restore",  BackupActivity::class.java),
        Tile("PB", 0xFF00695C.toInt(), "Performance",       PerformanceActivity::class.java),
        Tile("SI", 0xFF00838F.toInt(), "System Info",       SystemInfoActivity::class.java),
        Tile("NT", 0xFFE65100.toInt(), "Network Test",      NetworkTestActivity::class.java),
        Tile(">_", 0xFF37474F.toInt(), "Terminal",          TerminalActivity::class.java),
        Tile("DT", 0xFF4E342E.toInt(), "Dev Tools",         DeveloperToolsActivity::class.java)
    )

    private lateinit var listView: ListView
    private lateinit var tvAdbStatus: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        listView = findViewById(R.id.list_menu)
        tvAdbStatus = findViewById(R.id.tv_adb_status)
        listView.adapter = MenuAdapter()

        // Register as ADB state listener so the status bar stays live
        AdbApp.mgr(this).setListener(this)

        // Touch / click
        listView.setOnItemClickListener { _, _, pos, _ ->
            openTile(pos)
        }

        // Focus first item after layout
        listView.post {
            listView.requestFocusFromTouch()
            listView.setSelection(0)
            listView.requestFocus()
        }
    }

    // ── Primary D-pad handler — Activity.onKeyDown is the most reliable place
    // for TV remotes. It fires before any View's onKeyListener.
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                val pos = listView.selectedItemPosition
                if (pos >= 0 && pos < tiles.size) {
                    openTile(pos)
                    return true
                }
            }
            // Let DPAD_UP/DOWN fall through to ListView naturally
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onResume() {
        super.onResume()
        val wm = getSystemService(WIFI_SERVICE) as android.net.wifi.WifiManager
        val ssid = wm.connectionInfo?.ssid?.trim('"') ?: "—"
        val vpn  = if (AdBlockVpnService.isRunning.get()) "  |  AdBlock ON" else ""
        findViewById<TextView>(R.id.tv_subtitle).text = "WiFi: $ssid$vpn"
        updateAdbStatusBar()
        // Restore focus
        listView.requestFocus()
    }

    override fun onStateChanged(state: AdbConnectionManager.State, detail: String) {
        updateAdbStatusBar()
    }

    private fun updateAdbStatusBar() {
        val mgr = AdbApp.mgr(this)
        val (text, color) = when (mgr.state) {
            AdbConnectionManager.State.CONNECTED ->
                "ADB ● CONNECTED  |  Full system control active" to 0xFF4CAF50.toInt()
            AdbConnectionManager.State.CONNECTING,
            AdbConnectionManager.State.AUTH_PENDING ->
                "ADB ◌ Connecting…  (approve dialog if shown)" to 0xFFFFB300.toInt()
            AdbConnectionManager.State.DETECTING,
            AdbConnectionManager.State.ENABLING_ADB,
            AdbConnectionManager.State.WAITING_ADBD ->
                "ADB ◌ Setting up…" to 0xFFFFB300.toInt()
            AdbConnectionManager.State.KILLING_CONFLICT ->
                "ADB ⚠ Port conflict — clearing…" to 0xFFFF6F00.toInt()
            AdbConnectionManager.State.ERROR ->
                "ADB ○ Not connected  — tap Harnessing Engine to set up" to 0xFF78909C.toInt()
            AdbConnectionManager.State.DISCONNECTED ->
                "ADB ○ Disconnected  — tap Harnessing Engine" to 0xFF546E7A.toInt()
        }
        tvAdbStatus.text = text
        tvAdbStatus.setTextColor(color)
    }

    override fun onDestroy() {
        super.onDestroy()
        AdbApp.mgr(this).setListener(null)
    }

    private fun openTile(pos: Int) {
        startActivity(Intent(this, tiles[pos].cls))
    }

    private class MenuVH(val badge: TextView, val label: TextView)

    private inner class MenuAdapter : BaseAdapter() {
        override fun getCount() = tiles.size
        override fun getItem(p: Int) = tiles[p]
        override fun getItemId(p: Int) = p.toLong()

        override fun getView(pos: Int, convert: View?, parent: ViewGroup): View {
            val view = convert ?: LayoutInflater.from(this@MainActivity)
                .inflate(R.layout.item_menu_row, parent, false)
                .also { v -> v.tag = MenuVH(v.findViewById(R.id.tv_badge), v.findViewById(R.id.tv_label)) }
            val tile = tiles[pos]
            (view.tag as MenuVH).apply {
                badge.text = tile.letter
                badge.setBackgroundColor(tile.color)
                label.text = tile.label
            }
            return view
        }
    }
}
