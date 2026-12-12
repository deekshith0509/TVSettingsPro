package com.deekshith.tvsettingspro.ui

import android.app.AlertDialog
import android.media.AudioManager
import android.provider.Settings
import android.widget.Toast

class DisplaySoundActivity : BaseSettingsActivity() {

    private lateinit var am: AudioManager

    override fun screenTitle() = "Display & Sound"

    override fun onBuildContent() {
        am = getSystemService(AUDIO_SERVICE) as AudioManager
        refreshList()
        setupRowClick()
    }

    private fun refreshList() {
        val items = mutableListOf<SettingsItem>()

        // Brightness
        val brightness = try {
            Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS)
        } catch (_: Exception) { -1 }
        items += SettingsItem.Header("Display")
        items += SettingsItem.Row("Brightness", if (brightness < 0) "—" else "$brightness / 255", "brightness")

        // Screen timeout
        val timeout = try {
            Settings.System.getInt(contentResolver, Settings.System.SCREEN_OFF_TIMEOUT) / 1000
        } catch (_: Exception) { -1 }
        items += SettingsItem.Row("Screen Timeout",
            if (timeout < 0) "—"
            else when {
                timeout < 60  -> "${timeout}s"
                timeout < 3600 -> "${timeout/60}m"
                else           -> "${timeout/3600}h"
            }, "timeout")

        // Rotation
        val rot = try {
            Settings.System.getInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION)
        } catch (_: Exception) { -1 }
        items += SettingsItem.Row("Auto-rotate", when(rot) { 1 -> "ON"; 0 -> "OFF"; else -> "—" }, "rotate")

        // Volume
        items += SettingsItem.Header("Sound")
        items += SettingsItem.Row("Media Volume",
            "${am.getStreamVolume(AudioManager.STREAM_MUSIC)} / ${am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)}",
            "vol_media")
        items += SettingsItem.Row("Alarm Volume",
            "${am.getStreamVolume(AudioManager.STREAM_ALARM)} / ${am.getStreamMaxVolume(AudioManager.STREAM_ALARM)}",
            "vol_alarm")
        items += SettingsItem.Row("Ringtone Volume",
            "${am.getStreamVolume(AudioManager.STREAM_RING)} / ${am.getStreamMaxVolume(AudioManager.STREAM_RING)}",
            "vol_ring")
        items += SettingsItem.Row("Mute / Unmute media", "", "mute")

        adapter.update(items)
    }

    override fun onRowSelected(item: SettingsItem.Row, position: Int) {
        when (item.tag) {
            "brightness" -> pickBrightness()
            "timeout"    -> pickTimeout()
            "rotate"     -> {
                val cur = try { Settings.System.getInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION) } catch (_: Exception) { 0 }
                if (!com.deekshith.tvsettingspro.util.SettingsEngine.put(this, com.deekshith.tvsettingspro.util.SettingsEngine.Table.SYSTEM, Settings.System.ACCELEROMETER_ROTATION, if (cur == 1) "0" else "1")) toast("Connect ADB once to grant WRITE_SETTINGS")
                refreshList()
            }
            "vol_media"  -> adjustVolume(AudioManager.STREAM_MUSIC)
            "vol_alarm"  -> adjustVolume(AudioManager.STREAM_ALARM)
            "vol_ring"   -> adjustVolume(AudioManager.STREAM_RING)
            "mute"       -> {
                try {
                    if (android.os.Build.VERSION.SDK_INT >= 23) {
                        am.adjustStreamVolume(
                            AudioManager.STREAM_MUSIC,
                            if (am.getStreamVolume(AudioManager.STREAM_MUSIC) > 0) AudioManager.ADJUST_MUTE else AudioManager.ADJUST_UNMUTE,
                            AudioManager.FLAG_SHOW_UI
                        )
                    } else {
                        @Suppress("DEPRECATION")
                        am.setStreamMute(AudioManager.STREAM_MUSIC, am.getStreamVolume(AudioManager.STREAM_MUSIC) > 0)
                    }
                } catch (e: Exception) {
                    Toast.makeText(this, "Audio operation failed: ${e.message}", Toast.LENGTH_SHORT).show()
                }
                refreshList()
            }
        }
    }

    private fun pickBrightness() {
        val vals = arrayOf("10%","20%","30%","40%","50%","60%","70%","80%","90%","100%")
        val levels = intArrayOf(25,51,77,102,128,153,179,204,230,255)
        AlertDialog.Builder(this)
            .setTitle("Set Brightness")
            .setItems(vals) { _, i ->
                try {
                    Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, levels[i])
                } catch (e: Exception) {
                    Toast.makeText(this, "Need WRITE_SETTINGS permission: ${e.message}", Toast.LENGTH_LONG).show()
                }
                refreshList()
            }.show()
    }

    private fun pickTimeout() {
        val labels = arrayOf("15s","30s","1m","2m","5m","10m","Never")
        val ms     = intArrayOf(15000,30000,60000,120000,300000,600000,Int.MAX_VALUE)
        AlertDialog.Builder(this)
            .setTitle("Screen Timeout")
            .setItems(labels) { _, i ->
                try { Settings.System.putInt(contentResolver, Settings.System.SCREEN_OFF_TIMEOUT, ms[i]) }
                catch (e: Exception) { Toast.makeText(this, "Need permission: ${e.message}", Toast.LENGTH_LONG).show() }
                refreshList()
            }.show()
    }

    private fun adjustVolume(stream: Int) {
        val max = try { am.getStreamMaxVolume(stream) } catch (e: Exception) {
            Toast.makeText(this, "Volume unavailable: ${e.message}", Toast.LENGTH_SHORT).show()
            return
        }
        val cur = try { am.getStreamVolume(stream) } catch (_: Exception) { 0 }
        val steps = (0..max).map { "$it" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Volume (current: $cur / $max)")
            .setItems(steps) { _, i ->
                try {
                    am.setStreamVolume(stream, i, AudioManager.FLAG_SHOW_UI)
                } catch (e: Exception) {
                    Toast.makeText(this, "Volume change failed: ${e.message}", Toast.LENGTH_SHORT).show()
                }
                refreshList()
            }.show()
    }
}
