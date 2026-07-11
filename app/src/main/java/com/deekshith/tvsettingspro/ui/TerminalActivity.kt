package com.deekshith.tvsettingspro.ui

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.view.KeyEvent
import android.view.View
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ScrollView
import android.widget.TextView
import com.deekshith.tvsettingspro.R

class TerminalActivity : Activity() {

    private lateinit var tvOutput: TextView
    private lateinit var etCommand: EditText
    private lateinit var scrollView: ScrollView
    private val outputBuffer = StringBuilder("TV Settings Pro Terminal\n$ ")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_terminal)
        tvOutput = findViewById(R.id.tv_output)
        etCommand = findViewById(R.id.et_command)
        scrollView = findViewById(R.id.scroll_output)

        btnKey(R.id.btn_back) { finish() }
        btnKey(R.id.btn_run) { runCommand() }
        btnKey(R.id.btn_clear) { clearOutput() }

        // Quick command buttons
        quickCmd(R.id.cmd_ps, "ps")
        quickCmd(R.id.cmd_top, "top -n1")
        quickCmd(R.id.cmd_df, "df -h")
        quickCmd(R.id.cmd_ip, "ip addr")
        quickCmd(R.id.cmd_netstat, "netstat -tn")
        quickCmd(R.id.cmd_logcat, "logcat -d -t 30")

        etCommand.setOnEditorActionListener { _, _, _ -> runCommand(); true }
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

    private fun quickCmd(id: Int, cmd: String) {
        val v = findViewById<TextView>(id)
        v.setOnClickListener { etCommand.setText(cmd); runCommand() }
        v.setOnKeyListener { _, kc, ev ->
            if (ev.action == KeyEvent.ACTION_DOWN && kc == KeyEvent.KEYCODE_DPAD_CENTER) {
                etCommand.setText(cmd); runCommand(); true
            } else false
        }
    }

    private fun runCommand() {
        val cmd = etCommand.text.toString().trim()
        if (cmd.isEmpty()) return
        etCommand.setText("")
        appendOutput("\n$ $cmd\n")

        Thread {
            val result = try {
                val proc = Runtime.getRuntime().exec(arrayOf("sh", "-c", cmd))
                proc.waitFor()
                val out = proc.inputStream.bufferedReader().readText()
                val err = proc.errorStream.bufferedReader().readText()
                out + (if (err.isNotBlank()) err else "")
            } catch (e: Exception) { "Error: ${e.message}\n" }

            runOnUiThread {
                appendOutput(result.ifEmpty { "(no output)\n" })
                appendOutput("$ ")
            }
        }.start()
    }

    private fun appendOutput(text: String) {
        outputBuffer.append(text)
        // Limit buffer size
        if (outputBuffer.length > 20000) {
            val cut = outputBuffer.indexOf('\n', outputBuffer.length - 15000)
            if (cut > 0) outputBuffer.delete(0, cut + 1)
        }
        tvOutput.text = outputBuffer
        scrollView.post { scrollView.fullScroll(ScrollView.FOCUS_DOWN) }
    }

    private fun clearOutput() {
        outputBuffer.clear()
        outputBuffer.append("$ ")
        tvOutput.text = outputBuffer
    }
}
