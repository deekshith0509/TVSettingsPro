package com.deekshith.tvsettingspro.ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.view.KeyEvent
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.deekshith.tvsettingspro.R
import com.deekshith.tvsettingspro.adb.AdbApp
import com.deekshith.tvsettingspro.adb.AdbShell

/**
 * ADB-powered terminal — runs commands as uid=2000(shell), not the app uid.
 * Falls back to plain shell if ADB is not connected.
 *
 * Quick commands use AdbShell convenience methods for elevated operations;
 * raw input uses the connected ADB shell stream directly.
 */
class AdbConsoleActivity : Activity() {

    private lateinit var tvOutput: TextView
    private lateinit var scroll: ScrollView
    private lateinit var quickBar: LinearLayout
    private val handler = Handler()
    private val sb = StringBuilder()
    private var focusedCmd = 0
    private val shell: AdbShell? get() = AdbApp.mgr(this).shell

    private val quickCmds: List<Pair<String, String>> = listOf(
        "id"              to "id",
        "ps"              to "ps",
        "top"             to "top -n 1",
        "df"              to "df",
        "netstat"         to "netstat -tuln",
        "logcat"          to "logcat -t 30 *:W",
        "pkg list"        to "pm list packages -3",
        "pkg system"      to "pm list packages -s",
        "adb_keys"        to "cat /data/misc/adb/adb_keys",
        "settings global" to "settings list global",
        "settings secure" to "settings list secure",
        "getprops"        to "getprop | grep -E '(version|model|sdk)'",
        "wm size"         to "wm size",
        "wm density"      to "wm density",
        "meminfo"         to "cat /proc/meminfo | head -15",
        "cpu"             to "cat /proc/cpuinfo | grep 'model name'",
        "uptime"          to "uptime",
        "ip"              to "ip addr",
        "No-sleep"        to "WRITE_SECURE grant",
        "0x anim"         to "ANIM_SCALE 0",
        "clear"           to "CLEAR"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_terminal)   // reuse terminal layout

        tvOutput = findViewById(R.id.tv_output)
        scroll   = findViewById(R.id.scroll_output)
        quickBar = findViewById(R.id.ll_quick_cmds)

        val dp4 = dp(4); val dp8 = dp(8)
        quickCmds.forEachIndexed { i, (label, _) ->
            quickBar.addView(TextView(this).apply {
                text = label; textSize = 13f
                setTextColor(0xFFFFFFFF.toInt())
                setPadding(dp8 * 2, dp4, dp8 * 2, dp4)
                setBackgroundResource(R.drawable.btn_selector)
                isFocusable = false
                tag = i
                layoutParams = LinearLayout.LayoutParams(-2, -1).also { lp ->
                    lp.setMargins(dp4, dp8, dp4, dp8)
                }
            })
        }

        highlight(0)

        // Header buttons
        findViewById<TextView>(R.id.btn_back).setOnClickListener { finish() }
        findViewById<TextView>(R.id.btn_clear).setOnClickListener { clear() }

        val connected = shell != null
        val header = "ADB Console  [${if (connected) "uid=2000(shell)" else "DISCONNECTED — using app shell"}]\n" +
            "$ "
        sb.append(header)
        tvOutput.text = sb

        if (!connected) {
            append("WARNING: ADB not connected. Commands run as app uid (limited).\n" +
                "Open  Harnessing Engine  to establish the ADB connection.\n$ ")
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        if (event.action == KeyEvent.ACTION_DOWN) handleKey(event.keyCode, event) || super.dispatchKeyEvent(event)
        else event.keyCode in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_CENTER || super.dispatchKeyEvent(event)

    private fun handleKey(keyCode: Int, event: KeyEvent): Boolean = when (keyCode) {
        KeyEvent.KEYCODE_BACK  -> { finish(); true }
        KeyEvent.KEYCODE_DPAD_LEFT  -> { if (focusedCmd > 0) highlight(focusedCmd - 1); true }
        KeyEvent.KEYCODE_DPAD_RIGHT -> { if (focusedCmd < quickCmds.size - 1) highlight(focusedCmd + 1); true }
        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> { runQuickCmd(focusedCmd); true }
        KeyEvent.KEYCODE_DPAD_UP   -> { scroll.smoothScrollBy(0, -200); true }
        KeyEvent.KEYCODE_DPAD_DOWN -> { scroll.smoothScrollBy(0, 200);  true }
        else -> false
    }

    private fun runQuickCmd(idx: Int) {
        val (label, cmd) = quickCmds[idx]
        when (cmd) {
            "CLEAR"  -> { clear(); return }
            "WRITE_SECURE grant" -> {
                runElevated("pm grant ${packageName} android.permission.WRITE_SECURE_SETTINGS", label)
                return
            }
            "ANIM_SCALE 0" -> {
                runElevated("settings put global window_animation_scale 0 && " +
                    "settings put global transition_animation_scale 0 && " +
                    "settings put global animator_duration_scale 0", label)
                return
            }
        }
        append("\n\$ $cmd\n")
        Thread({
            val out = try {
                shell?.exec(cmd, 20_000) ?: runLocal(cmd)
            } catch (e: Exception) { "Error: ${e.message}" }
            handler.post { append("$out\n\$ ") }
        }, "adb-cmd").also { it.isDaemon = true; it.start() }
    }

    private fun runElevated(cmd: String, label: String) {
        val sh = shell
        if (sh == null) {
            Toast.makeText(this, "ADB not connected", Toast.LENGTH_SHORT).show()
            return
        }
        append("\n\$ [ADB] $label\n")
        Thread({
            val out = try { sh.exec(cmd, 20_000) } catch (e: Exception) { "Error: ${e.message}" }
            handler.post { append("$out\n\$ ") }
        }, "adb-cmd").also { it.isDaemon = true; it.start() }
    }

    private fun runLocal(cmd: String): String = try {
        val p = Runtime.getRuntime().exec(arrayOf("sh", "-c", "$cmd 2>&1"))
        val o = p.inputStream.bufferedReader().readText().trim()
        val e = p.errorStream.bufferedReader().readText().trim()
        if (o.isNotBlank()) o else if (e.isNotBlank()) "[stderr] $e" else "(no output)"
    } catch (ex: Exception) { "Error: ${ex.message}" }

    private fun clear() {
        sb.clear(); sb.append("$ ")
        tvOutput.text = sb
    }

    private fun append(text: String) {
        sb.append(text)
        if (sb.length > 60_000) sb.delete(0, sb.length - 40_000)
        tvOutput.text = sb
        scroll.post { scroll.fullScroll(ScrollView.FOCUS_DOWN) }
    }

    private fun highlight(idx: Int) {
        (quickBar.getChildAt(focusedCmd) as? TextView)?.setBackgroundResource(R.drawable.btn_selector)
        focusedCmd = idx
        (quickBar.getChildAt(focusedCmd) as? TextView)?.setBackgroundColor(0xFF1565C0.toInt())
        quickBar.post {
            val child = quickBar.getChildAt(focusedCmd) ?: return@post
            (quickBar.parent as? android.widget.HorizontalScrollView)?.smoothScrollTo(child.left, 0)
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
