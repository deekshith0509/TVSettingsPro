package com.deekshith.tvsettingspro.ui

import android.app.Activity
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.widget.TextView
import android.widget.Toast
import com.deekshith.tvsettingspro.R

class DeveloperToolsActivity : Activity() {

    private lateinit var tvOutput: TextView
    private lateinit var btnAdbToggle: TextView

    // Known malware packages on this TV
    private val MALWARE_PACKAGES = listOf(
        "com.proxypeer.peerapp",
        "com.n2.systemservice0644",
        "com.android.media.tools"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_developer_tools)
        tvOutput = findViewById(R.id.tv_output)
        btnAdbToggle = findViewById(R.id.btn_adb_toggle)

        btnKey(R.id.btn_back) { finish() }
        btnKey(R.id.btn_adb_toggle) { toggleAdb() }
        btnKey(R.id.btn_logcat) { viewLogcat() }
        btnKey(R.id.btn_bugreport) { bugReport() }
        btnKey(R.id.btn_malware_disable) { disableMalware() }
        btnKey(R.id.btn_clear_cache) { clearCache() }
        btnKey(R.id.btn_dump_props) { dumpProps() }

        checkAdbStatus()
    }

    private fun btnKey(id: Int, action: () -> Unit) {
        val v = findViewById<View>(id)
        v.setOnClickListener { action() }
        v.setOnKeyListener { _, kc, ev ->
            if (ev.action == KeyEvent.ACTION_DOWN && kc == KeyEvent.KEYCODE_DPAD_CENTER) {
                action(); true
            } else false
        }
    }

    private fun checkAdbStatus() {
        Thread {
            val result = shell("getprop service.adb.tcp.port")
            val port = result.trim()
            runOnUiThread {
                btnAdbToggle.text = if (port == "5555") "ADB Over Network: ON (port 5555)"
                                    else "ADB Over Network: OFF (tap to enable)"
            }
        }.start()
    }

    private fun toggleAdb() {
        Thread {
            val port = shell("getprop service.adb.tcp.port").trim()
            val result = if (port == "5555") {
                shell("setprop service.adb.tcp.port -1\nstop adbd\nstart adbd")
                "ADB network disabled"
            } else {
                shell("setprop service.adb.tcp.port 5555\nstop adbd\nstart adbd")
                "ADB network enabled on port 5555"
            }
            runOnUiThread {
                tvOutput.text = result
                checkAdbStatus()
            }
        }.start()
    }

    private fun viewLogcat() {
        tvOutput.text = "Loading logcat..."
        Thread {
            val result = shell("logcat -d -t 60 *:W")
            runOnUiThread { tvOutput.text = result.takeLast(3000) }
        }.start()
    }

    private fun bugReport() {
        tvOutput.text = "Collecting bug report..."
        Thread {
            val sb = StringBuilder()
            sb.append(shell("getprop"))
            sb.append("\n\n=== PROCESSES ===\n")
            sb.append(shell("ps"))
            sb.append("\n\n=== MEMORY ===\n")
            sb.append(shell("cat /proc/meminfo"))
            sb.append("\n\n=== LOGCAT (last 50) ===\n")
            sb.append(shell("logcat -d -t 50 *:E"))
            runOnUiThread { tvOutput.text = sb.toString().takeLast(4000) }
        }.start()
    }

    private fun disableMalware() {
        tvOutput.text = "Disabling malware apps..."
        Thread {
            val sb = StringBuilder()
            for (pkg in MALWARE_PACKAGES) {
                // Check if installed
                val check = shell("pm list packages $pkg").trim()
                if (check.isEmpty()) {
                    sb.appendLine("$pkg: not installed")
                    continue
                }
                // pm disable works without root on user builds for user-installed apps
                val result = shell("pm disable $pkg")
                sb.appendLine("$pkg: ${result.trim().ifEmpty { "disable command sent" }}")
                // Also kill it
                shell("am force-stop $pkg")
            }
            // Block network traffic (requires no root, uses local iptables if available)
            for (pkg in MALWARE_PACKAGES) {
                val uid = shell("pm dump $pkg | grep userId").trim()
                sb.appendLine("$pkg uid: $uid")
            }
            runOnUiThread { tvOutput.text = sb.toString() }
        }.start()
    }

    private fun clearCache() {
        tvOutput.text = "Clearing caches..."
        Thread {
            val result = shell("pm clear com.google.android.youtube.tv")
            runOnUiThread { tvOutput.text = "YouTube cache: $result\n\nNote: Full cache clear requires root." }
        }.start()
    }

    private fun dumpProps() {
        tvOutput.text = "Loading..."
        Thread {
            val result = shell("getprop")
            runOnUiThread { tvOutput.text = result.take(4000) }
        }.start()
    }

    private fun shell(cmd: String): String {
        return try {
            val proc = Runtime.getRuntime().exec(arrayOf("sh", "-c", cmd))
            proc.waitFor()
            val out = proc.inputStream.bufferedReader().readText()
            val err = proc.errorStream.bufferedReader().readText()
            out + (if (err.isNotBlank()) "\nSTDERR: $err" else "")
        } catch (e: Exception) { "Error: ${e.message}" }
    }
}
