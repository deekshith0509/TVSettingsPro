package com.deekshith.tvsettingspro.ui

import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.os.StatFs
import android.view.KeyEvent
import android.view.View
import android.widget.TextView
import com.deekshith.tvsettingspro.R
import java.io.File
import java.io.RandomAccessFile

class SystemInfoActivity : Activity() {

    private lateinit var tvInfo: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_system_info)
        tvInfo = findViewById(R.id.tv_info_content)

        btnKey(R.id.btn_back) { finish() }
        btnKey(R.id.btn_refresh) { loadInfo() }
        loadInfo()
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

    private fun loadInfo() {
        val sb = StringBuilder()

        // Device
        sb.append("=== DEVICE ===\n")
        sb.append("Model:       ${Build.MODEL}\n")
        sb.append("Manufacturer:${Build.MANUFACTURER}\n")
        sb.append("Brand:       ${Build.BRAND}\n")
        sb.append("Board:       ${Build.BOARD}\n")
        sb.append("Android:     ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n")
        sb.append("Build ID:    ${Build.ID}\n")
        sb.append("Build type:  ${Build.TYPE}\n")
        sb.append("Fingerprint: ${Build.FINGERPRINT.take(60)}\n")
        sb.append("\n")

        // CPU
        sb.append("=== CPU ===\n")
        try {
            val cpuInfo = File("/proc/cpuinfo").readText()
            val hwLine = cpuInfo.lines().find { it.startsWith("Hardware") }
            val processorLines = cpuInfo.lines().filter { it.startsWith("processor") }
            sb.append("Cores:       ${processorLines.size}\n")
            if (hwLine != null) sb.append("$hwLine\n")
            val bogoLine = cpuInfo.lines().find { it.startsWith("BogoMIPS") }
            if (bogoLine != null) sb.append("$bogoLine\n")
        } catch (e: Exception) { sb.append("CPU info unavailable\n") }

        // CPU frequency
        try {
            val freq = File("/sys/devices/system/cpu/cpu0/cpufreq/cpuinfo_max_freq").readText().trim()
            val freqMhz = freq.toLong() / 1000
            sb.append("Max freq:    ${freqMhz}MHz\n")
        } catch (e: Exception) {}
        sb.append("\n")

        // Memory
        sb.append("=== MEMORY ===\n")
        try {
            val memInfo = File("/proc/meminfo").readLines()
            for (line in memInfo.take(5)) sb.append("$line\n")
        } catch (e: Exception) { sb.append("Memory info unavailable\n") }
        sb.append("\n")

        // Storage
        sb.append("=== STORAGE ===\n")
        listOf("/data", "/system", "/cache").forEach { path ->
            try {
                val stat = StatFs(path)
                val total = stat.blockCountLong * stat.blockSizeLong / (1024 * 1024)
                val free = stat.availableBlocksLong * stat.blockSizeLong / (1024 * 1024)
                sb.append("$path: ${free}MB free / ${total}MB total\n")
            } catch (e: Exception) {}
        }
        sb.append("\n")

        // Network
        sb.append("=== NETWORK ===\n")
        try {
            val result = Runtime.getRuntime().exec("ip addr").inputStream.bufferedReader().readText()
            result.lines()
                .filter { it.contains("inet ") && !it.contains("127.0.0") }
                .forEach { sb.append("  $it\n") }
        } catch (e: Exception) { sb.append("ip addr failed\n") }

        try {
            val dns = Runtime.getRuntime().exec(arrayOf("getprop", "net.dns1"))
                .inputStream.bufferedReader().readText().trim()
            sb.append("DNS1: $dns\n")
        } catch (e: Exception) {}
        sb.append("\n")

        // Uptime
        sb.append("=== UPTIME ===\n")
        try {
            val uptime = File("/proc/uptime").readText().trim().split(" ")[0].toDouble()
            val h = (uptime / 3600).toInt()
            val m = ((uptime % 3600) / 60).toInt()
            sb.append("Uptime: ${h}h ${m}m\n")
        } catch (e: Exception) {}

        tvInfo.text = sb.toString()
    }
}
