package com.deekshith.tvsettingspro.ui

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import android.widget.VideoView
import java.io.File

/**
 * Built-in video/audio player for local + USB files.
 *
 * Uses the framework VideoView (hardware-accelerated MediaPlayer) so it stays
 * light on this 2-core / 486MB Amlogic box. Adds D-pad transport controls,
 * 10s seek, play/pause, and per-file resume (remembers last position).
 */
class VideoPlayerActivity : Activity() {

    companion object {
        const val EXTRA_PATH = "path"
        const val EXTRA_AUDIO = "audio"
        private const val PREF = "media_resume"
    }

    private lateinit var video: VideoView
    private lateinit var overlay: TextView
    private val handler = Handler()
    private var path: String = ""
    private var durationMs = 0
    private var playbackCompleted = false
    private var hideOverlay = Runnable { overlay.visibility = View.GONE }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val root = FrameLayout(this).apply { setBackgroundColor(0xFF000000.toInt()) }

        video = VideoView(this)
        val vlp = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ).also { it.gravity = Gravity.CENTER }
        root.addView(video, vlp)

        overlay = TextView(this).apply {
            setTextColor(0xFFFFFFFF.toInt())
            setBackgroundColor(0xAA000000.toInt())
            textSize = 18f
            val pad = (12 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
            visibility = View.GONE
        }
        root.addView(overlay, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT
        ).also { it.gravity = Gravity.TOP or Gravity.START })

        setContentView(root)

        path = intent.getStringExtra(EXTRA_PATH) ?: ""
        if (path.isEmpty() || !File(path).exists()) {
            Toast.makeText(this, "File not found", Toast.LENGTH_LONG).show(); finish(); return
        }

        video.setVideoPath(path)
        video.setOnPreparedListener { mp ->
            durationMs = video.duration
            mp.isLooping = false
            // Resume from last position if we have one and it's not near the end.
            val resume = getSharedPreferences(PREF, MODE_PRIVATE).getInt(path, 0)
            if (resume > 3000 && (durationMs <= 0 || resume < durationMs - 5000)) {
                video.seekTo(resume)
                flash("Resumed at ${fmt(resume)}")
            }
            video.start()
        }
        video.setOnCompletionListener {
            playbackCompleted = true
            clearResume()
            finish()
        }
        video.setOnErrorListener { _, what, extra ->
            Toast.makeText(this, "Cannot play (err $what/$extra). Codec may be unsupported.", Toast.LENGTH_LONG).show()
            finish()
            true
        }

        flash(File(path).name)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> { if (event.repeatCount == 0) togglePlay(); return true }
            KeyEvent.KEYCODE_MEDIA_PLAY -> { if (!video.isPlaying) { video.start(); flash("▶ Playing") }; return true }
            KeyEvent.KEYCODE_MEDIA_PAUSE -> { if (video.isPlaying) { video.pause(); flash("⏸ Paused") }; return true }
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_REWIND -> { seek(-10000); return true }
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> { seek(10000); return true }
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> { showStatus(); return true }
            KeyEvent.KEYCODE_BACK -> { saveResume(); finish(); return true }
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun togglePlay() {
        if (video.isPlaying) { video.pause(); flash("⏸ Paused") }
        else { video.start(); flash("▶ Playing") }
    }

    private fun seek(deltaMs: Int) {
        val target = (video.currentPosition + deltaMs).coerceIn(0, if (durationMs > 0) durationMs else Int.MAX_VALUE)
        video.seekTo(target)
        flash("${if (deltaMs > 0) "⏩" else "⏪"} ${fmt(target)} / ${fmt(durationMs)}")
    }

    private fun showStatus() {
        flash("${fmt(video.currentPosition)} / ${fmt(durationMs)}   ${if (video.isPlaying) "▶" else "⏸"}")
    }

    private fun flash(msg: String) {
        overlay.text = msg
        overlay.visibility = View.VISIBLE
        handler.removeCallbacks(hideOverlay)
        handler.postDelayed(hideOverlay, 2500)
    }

    private fun fmt(ms: Int): String {
        if (ms <= 0) return "0:00"
        val s = ms / 1000; val h = s / 3600; val m = (s % 3600) / 60; val sec = s % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
    }

    private fun saveResume() {
        if (playbackCompleted || path.isBlank()) return
        try {
            val position = video.currentPosition
            val editor = getSharedPreferences(PREF, MODE_PRIVATE).edit()
            if (position <= 3_000 || (durationMs > 0 && position >= durationMs - 5_000)) {
                editor.remove(path)
            } else {
                editor.putInt(path, position)
            }
            editor.apply()
        } catch (_: Exception) {
            // Playback may already have been released.
        }
    }

    private fun clearResume() {
        getSharedPreferences(PREF, MODE_PRIVATE).edit().remove(path).apply()
    }

    override fun onPause() {
        super.onPause()
        saveResume()
        if (video.isPlaying) video.pause()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        runCatching { video.stopPlayback() }
        super.onDestroy()
    }
}
