package com.deekshith.tvsettingspro.ui

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.view.KeyEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.deekshith.tvsettingspro.R
import java.io.BufferedReader
import java.io.InputStreamReader

class TerminalActivity : Activity() {

    private lateinit var tvOutput: TextView
    private lateinit var scroll: ScrollView
    private lateinit var quickBar: LinearLayout
    private val handler = Handler()
    private val sb = StringBuilder("$ ")

    private val quickCmds = listOf(
        "ps"       to "ps",
        "top"      to "top -n 1",
        "df"       to "df",
        "ip addr"  to "ip addr",
        "ip route" to "ip route show",
        "wifi"     to "dumpsys wifi | head -20",
        "netstat"  to "netstat -tuln",
        "logcat"   to "logcat -t 30 *:W",
        "vpn"      to "logcat -d -t 50 AdBlockVpn:I *:S",
        "uptime"   to "uptime",
        "meminfo"  to "cat /proc/meminfo | head -10",
        "clear"    to ""
    )

    // Index of currently focused quick-cmd button
    private var focusedCmd = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_terminal)

        tvOutput = findViewById(R.id.tv_output)
        scroll   = findViewById(R.id.scroll_output)
        quickBar = findViewById(R.id.ll_quick_cmds)

        // Build quick command buttons — focusable=false, navigated by Activity
        val dp8 = (8 * resources.displayMetrics.density).toInt()
        val dp4 = (4 * resources.displayMetrics.density).toInt()
        quickCmds.forEachIndexed { i, (label, _) ->
            val btn = TextView(this).apply {
                text = label
                textSize = 13f
                setTextColor(0xFFFFFFFF.toInt())
                setPadding(dp8 * 2, dp4, dp8 * 2, dp4)
                setBackgroundResource(R.drawable.btn_selector)
                isFocusable = false   // Activity onKeyDown handles navigation
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.MATCH_PARENT
                ).also { it.setMargins(dp4, dp8, dp4, dp8) }
                tag = i
            }
            quickBar.addView(btn)
        }

        highlightCmd(0)
        tvOutput.text = sb

        // Clear button
        val btnClear = findViewById<TextView>(R.id.btn_clear)
        btnClear.setOnClickListener { clearOutput() }

        // Back button
        val btnBack = findViewById<TextView>(R.id.btn_back)
        btnBack.setOnClickListener { finish() }
    }

    // All remote D-pad input handled here
    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        if (event.action == KeyEvent.ACTION_DOWN) handleKey(event.keyCode) || super.dispatchKeyEvent(event)
        else event.keyCode in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_CENTER || super.dispatchKeyEvent(event)

    private fun handleKey(keyCode: Int): Boolean {
        return when (keyCode) {
            KeyEvent.KEYCODE_BACK -> { finish(); true }
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                if (focusedCmd > 0) highlightCmd(focusedCmd - 1)
                true
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (focusedCmd < quickCmds.size - 1) highlightCmd(focusedCmd + 1)
                true
            }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                if (quickCmds[focusedCmd].second.isEmpty()) clearOutput() else runCmd(quickCmds[focusedCmd].second)
                true
            }
            KeyEvent.KEYCODE_DPAD_UP -> {
                scroll.smoothScrollBy(0, -200)
                true
            }
            KeyEvent.KEYCODE_DPAD_DOWN -> {
                scroll.smoothScrollBy(0, 200)
                true
            }
            else -> false
        }
    }

    private fun highlightCmd(idx: Int) {
        // Dim previous
        (quickBar.getChildAt(focusedCmd) as? TextView)
            ?.setBackgroundResource(R.drawable.btn_selector)
        focusedCmd = idx
        // Highlight current
        (quickBar.getChildAt(focusedCmd) as? TextView)
            ?.setBackgroundColor(0xFF1565C0.toInt())
        // Scroll to keep it visible
        quickBar.post {
            val child = quickBar.getChildAt(focusedCmd) ?: return@post
            val hsv = quickBar.parent as? android.widget.HorizontalScrollView ?: return@post
            hsv.smoothScrollTo(child.left, 0)
        }
    }

    private fun clearOutput() {
        sb.clear(); sb.append("$ ")
        tvOutput.text = sb
    }

    private val MAX_CMD_OUTPUT = 50_000
    private val MAX_BUFFER = 100_000

    private fun runCmd(cmd: String) {
        sb.append("\n\$ $cmd\n")
        tvOutput.text = sb
        Thread {
            val result = try {
                val p = ProcessBuilder("sh", "-c", cmd).redirectErrorStream(true).start()
                val outputBuilder = StringBuilder()
                var truncated = false
                try {
                    p.inputStream.bufferedReader().use { reader ->
                        var line: String?
                        while (reader.readLine().also { line = it } != null) {
                            if (outputBuilder.length < MAX_CMD_OUTPUT) {
                                outputBuilder.append(line).append('\n')
                            } else {
                                truncated = true
                                break
                            }
                        }
                    }
                } finally {
                    runCatching { p.inputStream.close() }
                }
                val finished = p.waitFor(10, java.util.concurrent.TimeUnit.SECONDS)
                if (!finished) p.destroyForcibly()
                runCatching { p.destroy() }
                if (!finished) outputBuilder.append("\n[timed out after 10s]")
                if (truncated) outputBuilder.append("\n[output truncated at $MAX_CMD_OUTPUT chars]")
                outputBuilder.toString().trimEnd()
            } catch (e: Exception) { "ERROR: ${e.message}" }
            handler.post {
                sb.append(result)
                sb.append("\n\$ ")
                if (sb.length > MAX_BUFFER) {
                    sb.delete(0, sb.length - MAX_BUFFER + 20_000)
                    sb.insert(0, "[earlier output trimmed]\n")
                }
                tvOutput.text = sb
                scroll.post { scroll.fullScroll(ScrollView.FOCUS_DOWN) }
            }
        }.also { it.isDaemon = true }.start()
    }
}
