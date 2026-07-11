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
    private val handler = Handler()
    private val sb = StringBuilder()

    private val quickCmds = listOf(
        "ps" to "ps",
        "top" to "top -n 1",
        "df" to "df",
        "ip addr" to "ip addr",
        "ip route" to "ip route show",
        "wifi" to "dumpsys wifi | head -30",
        "netstat" to "netstat -tuln",
        "logcat" to "logcat -t 30 *:W",
        "vpn log" to "logcat -d -t 50 AdBlockVpn:I *:S",
        "uptime" to "uptime",
        "getprop" to "getprop ro.build.version.release",
        "meminfo" to "cat /proc/meminfo"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_terminal)

        tvOutput = findViewById(R.id.tv_output)
        scroll = findViewById(R.id.scroll_output)

        val btnBack = findViewById<TextView>(R.id.btn_back)
        btnBack.setOnClickListener { finish() }
        btnBack.setOnKeyListener { _, k, e ->
            if (e.action == KeyEvent.ACTION_DOWN && k == KeyEvent.KEYCODE_DPAD_CENTER) { finish(); true } else false
        }

        val btnClear = findViewById<TextView>(R.id.btn_clear)
        btnClear.setOnClickListener { sb.clear(); sb.append("$ "); tvOutput.text = sb }
        btnClear.setOnKeyListener { _, k, e ->
            if (e.action == KeyEvent.ACTION_DOWN && k == KeyEvent.KEYCODE_DPAD_CENTER) {
                sb.clear(); sb.append("$ "); tvOutput.text = sb; true
            } else false
        }

        // Build quick-command buttons
        val ll = findViewById<LinearLayout>(R.id.ll_quick_cmds)
        val dp8 = (8 * resources.displayMetrics.density).toInt()
        val dp4 = (4 * resources.displayMetrics.density).toInt()

        for ((label, cmd) in quickCmds) {
            val btn = TextView(this).apply {
                text = label
                textSize = 12f
                setTextColor(0xFFFFFFFF.toInt())
                setPadding(dp8 * 2, dp4, dp8 * 2, dp4)
                setBackgroundResource(R.drawable.btn_selector)
                isFocusable = true
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.MATCH_PARENT
                ).also { it.setMargins(dp4, dp8, dp4, dp8) }
                layoutParams = lp
            }
            btn.setOnClickListener { runCmd(cmd) }
            btn.setOnKeyListener { _, k, e ->
                if (e.action == KeyEvent.ACTION_DOWN && k == KeyEvent.KEYCODE_DPAD_CENTER) {
                    runCmd(cmd); true
                } else false
            }
            ll.addView(btn)
        }

        // Focus first quick command button
        ll.post { ll.getChildAt(0)?.requestFocus() }
    }

    private fun runCmd(cmd: String) {
        sb.append("\n$ $cmd\n")
        tvOutput.text = sb
        Toast.makeText(this, "Running: $cmd", Toast.LENGTH_SHORT).show()
        Thread {
            val result = try {
                val p = Runtime.getRuntime().exec(arrayOf("sh", "-c", cmd))
                val out = BufferedReader(InputStreamReader(p.inputStream)).readText()
                val err = BufferedReader(InputStreamReader(p.errorStream)).readText()
                (if (out.isNotBlank()) out else "") + (if (err.isNotBlank()) "\nSTDERR: $err" else "")
            } catch (e: Exception) { "ERROR: ${e.message}" }
            handler.post {
                sb.append(result.trim())
                sb.append("\n$ ")
                tvOutput.text = sb
                scroll.post { scroll.fullScroll(ScrollView.FOCUS_DOWN) }
            }
        }.also { it.isDaemon = true }.start()
    }
}
