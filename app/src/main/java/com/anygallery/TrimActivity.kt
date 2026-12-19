package com.anygallery

import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.VideoView
import androidx.appcompat.app.AppCompatActivity
import java.io.File

/**
 * Basic video trimmer (owner rule: ONLY "keep the selection" or "discard the selection").
 * Drag the two handles to choose a part, pick Keep or Discard, press Save.
 * Saves a NEW video in Movies/AnyGallery; the original is untouched.
 */
class TrimActivity : AppCompatActivity() {

    private lateinit var uri: Uri
    private var durationMs = 0L
    private var keepInside = true

    private lateinit var video: VideoView
    private lateinit var bar: RangeBar
    private lateinit var info: TextView
    private lateinit var keepChip: TextView
    private lateinit var discardChip: TextView
    private val handler = Handler(Looper.getMainLooper())

    private fun startMs() = (bar.start * durationMs).toLong()
    private fun endMs() = (bar.end * durationMs).toLong()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        uri = Uri.parse(intent.getStringExtra("uri") ?: run { finish(); return })

        // Total length of the video.
        val r = MediaMetadataRetriever()
        durationMs = try {
            r.setDataSource(this, uri)
            r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (e: Exception) { 0L } finally { try { r.release() } catch (_: Exception) {} }
        if (durationMs <= 0) { toast("Cannot read this video."); finish(); return }

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(C.BG) }
        applyInsets(root)

        val top = TopBar(this, "Trim video") { finish() }
        top.setActions("Save" to { save() })
        root.addView(top, LinearLayout.LayoutParams(MATCH, WRAP))

        video = VideoView(this)
        video.setVideoURI(uri)
        video.setOnPreparedListener { video.seekTo(1) } // show the first picture
        val box = FrameLayout(this).apply { setBackgroundColor(0xFF000000.toInt()) }
        box.addView(video, FrameLayout.LayoutParams(MATCH, MATCH, Gravity.CENTER))
        root.addView(box, LinearLayout.LayoutParams(MATCH, 0, 1f))

        bar = RangeBar(this)
        bar.onChange = { movedStart ->
            video.seekTo((if (movedStart) startMs() else endMs()).toInt()) // show the picture at the handle
            refreshInfo()
        }
        root.addView(bar, LinearLayout.LayoutParams(MATCH, WRAP))

        info = TextView(this).apply { setTextColor(C.TEXT); textSize = 13f; gravity = Gravity.CENTER; setPadding(dp(12), dp(4), dp(12), dp(4)) }
        root.addView(info, LinearLayout.LayoutParams(MATCH, WRAP))

        val modes = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        keepChip = chip("Keep selection", true) { setMode(true) }
        discardChip = chip("Discard selection", false) { setMode(false) }
        modes.addView(keepChip, LinearLayout.LayoutParams(0, WRAP, 1f))
        modes.addView(discardChip, LinearLayout.LayoutParams(0, WRAP, 1f))
        root.addView(modes, LinearLayout.LayoutParams(MATCH, WRAP))

        root.addView(chip("\u25B6  Play selection", false) { playSelection() }, LinearLayout.LayoutParams(MATCH, WRAP))

        root.addView(TextView(this).apply {
            text = "Cuts snap to the nearest keyframe so quality is never lost."
            setTextColor(C.SUB); textSize = 11f; gravity = Gravity.CENTER; setPadding(dp(12), dp(6), dp(12), dp(10))
        })

        setContentView(root)
        setMode(true)
    }

    private fun setMode(keep: Boolean) {
        keepInside = keep
        // Re-colour the two chips to show which mode is active.
        val on = C.ACCENT
        keepChip.setBackgroundColor(if (keep) on else C.BAR); keepChip.setTextColor(if (keep) C.BG else C.TEXT)
        discardChip.setBackgroundColor(if (keep) C.BAR else on); discardChip.setTextColor(if (keep) C.TEXT else C.BG)
        refreshInfo()
    }

    private fun resultMs(): Long = if (keepInside) endMs() - startMs() else durationMs - (endMs() - startMs())

    private fun refreshInfo() {
        val range = "${formatTime(startMs())} \u2013 ${formatTime(endMs())}"
        info.text = (if (keepInside) "Keep $range" else "Discard $range") + "   \u2192   new video: ${formatTime(resultMs())}"
    }

    /** Plays only the chosen part, then pauses. */
    private fun playSelection() {
        video.seekTo(startMs().toInt())
        video.start()
        handler.post(object : Runnable {
            override fun run() {
                if (!video.isPlaying) return
                if (video.currentPosition >= endMs()) video.pause() else handler.postDelayed(this, 40)
            }
        })
    }

    private fun save() {
        if (resultMs() < 500) { toast("The new video would be too short."); return }
        video.pause()
        val startUs = startMs() * 1000
        val endUs = endMs() * 1000
        val keep = keepInside
        val busy = showBusy("Saving\u2026")
        Thread {
            val tmp = File(cacheDir, "trim_${System.currentTimeMillis()}.mp4")
            try {
                VideoTrimmer.trim(applicationContext, uri, tmp, startUs, endUs, keep)
                MediaSaver.save(applicationContext, true, "AnyGallery_${stamp()}.mp4", "video/mp4") { os ->
                    tmp.inputStream().use { it.copyTo(os) }
                }
                runOnUiThread { busy.dismiss(); toast("Saved a trimmed copy in Movies/AnyGallery"); finish() }
            } catch (t: Throwable) {
                runOnUiThread { busy.dismiss(); toast("Could not trim this video: ${t.message}") }
            } finally {
                tmp.delete()
            }
        }.start()
    }

    override fun onPause() {
        super.onPause()
        if (::video.isInitialized) video.pause()
    }
}
