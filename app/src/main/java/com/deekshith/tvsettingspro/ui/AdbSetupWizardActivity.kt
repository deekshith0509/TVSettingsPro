package com.deekshith.tvsettingspro.ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import com.deekshith.tvsettingspro.adb.AdbApp
import com.deekshith.tvsettingspro.adb.AdbConnectionManager
import com.deekshith.tvsettingspro.adb.CapabilityRegistry
import com.deekshith.tvsettingspro.util.NetworkUtils

/**
 * Guided one-time setup wizard: detects ADB state, enables it, connects, grants permissions.
 * No PC ever required — the app connects to its own adbd via localhost:5555.
 */
class AdbSetupWizardActivity : Activity(), AdbConnectionManager.Listener {

    private lateinit var tvTitle: TextView
    private lateinit var tvStatus: TextView
    private lateinit var tvDetail: TextView
    private lateinit var tvSteps: TextView
    private lateinit var progress: ProgressBar
    private lateinit var btnPrimary: TextView
    private lateinit var btnSecondary: TextView
    private lateinit var tvIp: TextView

    private val handler = Handler()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildLayout()

        val mgr = AdbApp.mgr(this)
        mgr.setListener(this)

        val ip = NetworkUtils.wifiIp(this)
        tvIp.text = "Device IP: $ip"

        // If already connected just show status
        if (mgr.state == AdbConnectionManager.State.CONNECTED) {
            onStateChanged(AdbConnectionManager.State.CONNECTED, "Already connected — ${mgr.shell?.whoami() ?: ""}")
        } else {
            mgr.connect()
        }
    }

    // ── State callbacks ───────────────────────────────────────────────────────

    override fun onStateChanged(state: AdbConnectionManager.State, detail: String) {
        tvDetail.text = detail
        progress.visibility = View.VISIBLE
        btnPrimary.visibility = View.GONE
        btnSecondary.visibility = View.GONE

        when (state) {
            AdbConnectionManager.State.DISCONNECTED -> {
                tvTitle.text = "ADB Engine"
                tvStatus.text = "Disconnected"
                setStatusColor(0xFF9E9E9E.toInt())
                progress.visibility = View.GONE
                showButton(btnPrimary, "Connect", 0xFF1565C0.toInt()) { AdbApp.mgr(this).connect() }
                showButton(btnSecondary, "Developer Options", 0xFF37474F.toInt()) { openDevOpts() }
            }
            AdbConnectionManager.State.DETECTING -> {
                tvTitle.text = "ADB Engine"
                tvStatus.text = "Detecting…"
                setStatusColor(0xFFFFB300.toInt())
            }
            AdbConnectionManager.State.ENABLING_ADB -> {
                tvStatus.text = "Enabling ADB…"
                setStatusColor(0xFFFFB300.toInt())
            }
            AdbConnectionManager.State.WAITING_ADBD -> {
                tvStatus.text = "Starting daemon…"
                setStatusColor(0xFFFFB300.toInt())
            }
            AdbConnectionManager.State.KILLING_CONFLICT -> {
                tvTitle.text = "Port Conflict"
                tvStatus.text = "Clearing port 5555…"
                setStatusColor(0xFFFF6F00.toInt())
                // Show retry button in case force-stop failed and user closed the app manually
                showButton(btnSecondary, "Retry", 0xFF37474F.toInt()) { AdbApp.mgr(this).retry() }
            }
            AdbConnectionManager.State.CONNECTING -> {
                tvStatus.text = "Connecting…"
                setStatusColor(0xFF42A5F5.toInt())
            }
            AdbConnectionManager.State.AUTH_PENDING -> {
                tvStatus.text = "Waiting for approval"
                setStatusColor(0xFFFFB300.toInt())
                tvTitle.text = "Approve on TV screen"
                progress.isIndeterminate = true
                showButton(btnSecondary, "Cancel", 0xFF4E342E.toInt()) { AdbApp.mgr(this).disconnect() }
            }
            AdbConnectionManager.State.CONNECTED -> {
                tvTitle.text = "ADB Connected"
                tvStatus.text = "CONNECTED"
                setStatusColor(0xFF4CAF50.toInt())
                progress.visibility = View.GONE
                showButton(btnPrimary, "Open ADB Console", 0xFF2E7D32.toInt()) {
                    startActivity(Intent(this, AdbConsoleActivity::class.java))
                }
                showButton(btnSecondary, "Done", 0xFF37474F.toInt()) { finish() }
                runPostSetup()
            }
            AdbConnectionManager.State.ERROR -> {
                tvTitle.text = "ADB Setup"
                tvStatus.text = "Setup needed"
                setStatusColor(0xFFF44336.toInt())
                progress.visibility = View.GONE
                showButton(btnPrimary, "Open Developer Options", 0xFF1565C0.toInt()) { openDevOpts() }
                showButton(btnSecondary, "Retry", 0xFF37474F.toInt()) { AdbApp.mgr(this).retry() }
            }
        }
    }

    // ── Post-connection capability setup (background) ─────────────────────────

    private fun runPostSetup() {
        val shell = AdbApp.mgr(this).shell ?: return
        Thread({
            val caps = CapabilityRegistry.setup(shell, this)
            handler.post {
                tvDetail.text = buildString {
                    append("Shell: ${caps.uid}\n")
                    append("Device: ${caps.deviceModel}  Android ${caps.androidVersion}\n\n")
                    append("Permissions granted:\n")
                    if (caps.writeSecure) append("  ✓ WRITE_SECURE_SETTINGS\n")
                    if (caps.setAnimScale) append("  ✓ SET_ANIMATION_SCALE\n")
                    if (caps.dumpPermission) append("  ✓ DUMP\n")
                    if (caps.readLogs) append("  ✓ READ_LOGS\n")
                    append("\nAll FireTV restrictions lifted. Full system control active.")
                }
            }
        }, "adb-setup").also { it.isDaemon = true; it.start() }
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private fun openDevOpts() {
        try { startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) }
        catch (_: Exception) { startActivity(Intent(Settings.ACTION_SETTINGS)) }
    }

    private fun setStatusColor(color: Int) = tvStatus.setTextColor(color)

    private fun showButton(btn: TextView, label: String, bg: Int, action: () -> Unit) {
        btn.text = label
        btn.setBackgroundColor(bg)
        btn.visibility = View.VISIBLE
        btn.setOnClickListener { action() }
        btn.requestFocus()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK) { finish(); return true }
        if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) {
            listOf(btnPrimary, btnSecondary).firstOrNull { it.isFocused && it.visibility == View.VISIBLE }
                ?.performClick()
            return true
        }
        if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT || keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
            val buttons = listOf(btnPrimary, btnSecondary).filter { it.visibility == View.VISIBLE }
            val cur = buttons.indexOfFirst { it.isFocused }
            if (cur >= 0) buttons[(cur + 1) % buttons.size].requestFocus()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onResume() {
        super.onResume()
        val mgr = AdbApp.mgr(this)
        // Returned from Developer Options: retry if adbd just started
        // Bug 4 fix: do NOT call retry() during KILLING_CONFLICT — the state machine handles it;
        // calling retry() there spawned a second runMachine thread racing with the first.
        if (mgr.state == AdbConnectionManager.State.ERROR && mgr.isAdbdRunning()) mgr.connect()
    }

    override fun onDestroy() {
        super.onDestroy()
        AdbApp.mgr(this).setListener(null)
    }

    // ── Build UI programmatically (no layout inflation needed) ────────────────

    private fun buildLayout() {
        val ctx = this
        val root = ScrollView(ctx).apply { setBackgroundColor(0xFF111111.toInt()) }
        val layout = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(40), dp(28), dp(40), dp(28))
        }
        root.addView(layout, LinearLayout.LayoutParams(-1, -1))

        // Header row
        val headerRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val backBtn = textView("  ◀  ", 15f, 0xFFFFFFFF.toInt()).apply {
            setBackgroundColor(0xFF1E1E1E.toInt())
            setPadding(dp(12), dp(10), dp(12), dp(10))
            isFocusable = true
            setOnClickListener { finish() }
        }
        headerRow.addView(backBtn)
        val headerTitle = textView("  Harnessing Engine", 20f, 0xFF2196F3.toInt()).apply {
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        headerRow.addView(headerTitle)
        tvIp = textView("", 12f, 0xFF78909C.toInt())
        headerRow.addView(tvIp)
        layout.addView(headerRow)
        layout.addView(divider())

        // Status section
        tvTitle = textView("ADB Harnessing Engine", 26f, 0xFFFFFFFF.toInt()).apply {
            setPadding(0, dp(20), 0, dp(4))
        }
        layout.addView(tvTitle)

        tvStatus = textView("Initializing…", 20f, 0xFFFFB300.toInt()).apply {
            setPadding(0, 0, 0, dp(8))
        }
        layout.addView(tvStatus)

        progress = ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal).apply {
            layoutParams = LinearLayout.LayoutParams(-1, dp(3)).apply { setMargins(0, 0, 0, dp(16)) }
            isIndeterminate = true
        }
        layout.addView(progress)

        tvDetail = textView("", 14f, 0xFFB0BEC5.toInt()).apply {
            setPadding(0, 0, 0, dp(16))
        }
        layout.addView(tvDetail)

        // Steps explanation
        tvSteps = textView(
            "How it works:\n" +
            "  1. App enables ADB via your WRITE_SECURE_SETTINGS grant (or guides you to Developer Options)\n" +
            "  2. App connects to its own ADB daemon at 127.0.0.1:5555\n" +
            "  3. One-time: approve \"Allow ADB debugging?\" dialog on screen\n" +
            "  4. App grants itself all declared permissions automatically\n" +
            "  5. Full FireTV system control — no PC ever required",
            12f, 0xFF546E7A.toInt()
        ).apply { setPadding(0, 0, 0, dp(24)) }
        layout.addView(tvSteps)

        // Buttons row
        val btnRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.START
        }
        btnPrimary = textView("", 14f, 0xFFFFFFFF.toInt()).apply {
            setPadding(dp(24), dp(14), dp(24), dp(14))
            isFocusable = true
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(-2, -2).apply { setMargins(0, 0, dp(16), 0) }
            visibility = View.GONE
        }
        btnSecondary = textView("", 14f, 0xFFFFFFFF.toInt()).apply {
            setPadding(dp(20), dp(14), dp(20), dp(14))
            isFocusable = true
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(-2, -2)
            visibility = View.GONE
        }
        btnRow.addView(btnPrimary)
        btnRow.addView(btnSecondary)
        layout.addView(btnRow)

        setContentView(root)
    }

    private fun textView(text: String, sp: Float, color: Int) =
        TextView(this).apply {
            this.text = text; textSize = sp; setTextColor(color)
        }

    private fun divider() = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(-1, dp(1)).apply { setMargins(0, dp(8), 0, dp(16)) }
        setBackgroundColor(0xFF2C2C2C.toInt())
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
