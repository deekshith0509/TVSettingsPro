package com.deekshith.tvsettingspro.ui

import android.app.Activity
import android.content.Intent
import android.media.AudioManager
import android.os.Bundle
import android.provider.Settings
import android.view.KeyEvent
import android.view.View
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import com.deekshith.tvsettingspro.R

class DisplaySoundActivity : Activity() {

    private lateinit var tvBrightnessVal: TextView
    private lateinit var seekBrightness: SeekBar
    private lateinit var swAutoBrightness: Switch
    private lateinit var tvTimeoutVal: TextView
    private lateinit var tvVolumeVal: TextView
    private lateinit var seekVolume: SeekBar
    private lateinit var swMute: Switch
    private lateinit var audioManager: AudioManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_display_sound)
        audioManager = getSystemService(AUDIO_SERVICE) as AudioManager

        tvBrightnessVal = findViewById(R.id.tv_brightness_val)
        seekBrightness = findViewById(R.id.seek_brightness)
        swAutoBrightness = findViewById(R.id.sw_auto_brightness)
        tvTimeoutVal = findViewById(R.id.tv_timeout_val)
        tvVolumeVal = findViewById(R.id.tv_volume_val)
        seekVolume = findViewById(R.id.seek_volume)
        swMute = findViewById(R.id.sw_mute)

        btnKey(R.id.btn_back) { finish() }
        setupBrightness()
        setupTimeout()
        setupVolume()
        loadCurrentValues()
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

    private fun setupBrightness() {
        swAutoBrightness.setOnCheckedChangeListener { _, isChecked ->
            val mode = if (isChecked) Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
                       else Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
            try {
                Settings.System.putInt(contentResolver,
                    Settings.System.SCREEN_BRIGHTNESS_MODE, mode)
            } catch (e: Exception) { toast("Cannot change brightness mode: ${e.message}") }
        }

        seekBrightness.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar, progress: Int, fromUser: Boolean) {
                tvBrightnessVal.text = "$progress"
                if (fromUser) {
                    try {
                        Settings.System.putInt(contentResolver,
                            Settings.System.SCREEN_BRIGHTNESS, progress)
                    } catch (e: Exception) { toast("Cannot set brightness") }
                }
            }
            override fun onStartTrackingTouch(sb: SeekBar) {}
            override fun onStopTrackingTouch(sb: SeekBar) {}
        })

        // Focus on row triggers seek adjustment via D-pad left/right
        val row = findViewById<View>(R.id.row_brightness)
        row.setOnKeyListener { _, kc, ev ->
            when {
                ev.action == KeyEvent.ACTION_DOWN && kc == KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    seekBrightness.progress = minOf(255, seekBrightness.progress + 10); true
                }
                ev.action == KeyEvent.ACTION_DOWN && kc == KeyEvent.KEYCODE_DPAD_LEFT -> {
                    seekBrightness.progress = maxOf(0, seekBrightness.progress - 10); true
                }
                else -> false
            }
        }
    }

    private fun setupTimeout() {
        fun setTo(ms: Int) {
            try {
                Settings.System.putInt(contentResolver, Settings.System.SCREEN_OFF_TIMEOUT, ms)
                updateTimeoutDisplay(ms)
            } catch (e: Exception) { toast("Cannot set timeout: ${e.message}") }
        }
        btnKey(R.id.btn_t1) { setTo(60_000) }
        btnKey(R.id.btn_t2) { setTo(300_000) }
        btnKey(R.id.btn_t3) { setTo(900_000) }
        btnKey(R.id.btn_t4) { setTo(Int.MAX_VALUE) }
    }

    private fun setupVolume() {
        seekVolume.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar, progress: Int, fromUser: Boolean) {
                tvVolumeVal.text = "$progress"
                if (fromUser) {
                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, progress, 0)
                }
            }
            override fun onStartTrackingTouch(sb: SeekBar) {}
            override fun onStopTrackingTouch(sb: SeekBar) {}
        })

        val rowVol = findViewById<View>(R.id.row_volume)
        rowVol.setOnKeyListener { _, kc, ev ->
            when {
                ev.action == KeyEvent.ACTION_DOWN && kc == KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    seekVolume.progress = minOf(seekVolume.max, seekVolume.progress + 1); true
                }
                ev.action == KeyEvent.ACTION_DOWN && kc == KeyEvent.KEYCODE_DPAD_LEFT -> {
                    seekVolume.progress = maxOf(0, seekVolume.progress - 1); true
                }
                else -> false
            }
        }

        val rowMute = findViewById<View>(R.id.row_mute)
        rowMute.setOnClickListener {
            swMute.isChecked = !swMute.isChecked
            audioManager.setStreamMute(AudioManager.STREAM_MUSIC, swMute.isChecked)
        }
        rowMute.setOnKeyListener { _, kc, ev ->
            if (ev.action == KeyEvent.ACTION_DOWN && kc == KeyEvent.KEYCODE_DPAD_CENTER) {
                swMute.isChecked = !swMute.isChecked
                audioManager.setStreamMute(AudioManager.STREAM_MUSIC, swMute.isChecked)
                true
            } else false
        }
    }

    private fun loadCurrentValues() {
        try {
            val brightness = Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
            seekBrightness.progress = brightness
            tvBrightnessVal.text = "$brightness"
        } catch (e: Exception) {}

        try {
            val autoBr = Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, 0)
            swAutoBrightness.isChecked = autoBr == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
        } catch (e: Exception) {}

        try {
            val timeout = Settings.System.getInt(contentResolver, Settings.System.SCREEN_OFF_TIMEOUT, 300000)
            updateTimeoutDisplay(timeout)
        } catch (e: Exception) {}

        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        seekVolume.max = maxVol
        seekVolume.progress = curVol
        tvVolumeVal.text = "$curVol"
    }

    private fun updateTimeoutDisplay(ms: Int) {
        tvTimeoutVal.text = when {
            ms >= Int.MAX_VALUE - 1000 -> "Never"
            ms >= 3600_000 -> "${ms / 3600_000}h"
            ms >= 60_000 -> "${ms / 60_000}m"
            else -> "${ms / 1000}s"
        }
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
}
