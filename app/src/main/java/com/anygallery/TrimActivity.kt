package com.anygallery

import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.VideoView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import java.io.File

/**
 * Basic video trimmer (owner rule: ONLY "keep the selection" or "discard the selection").
 * Drag the two handles, fine-tune with the +/- 0.1 s buttons, pick Keep or Discard, press the tick.
 * The cut is EXACT to the millisecond (re-encoded). If a phone cannot do that for a video, it falls back to a
 * fast keyframe cut and says so. Saves a NEW video in Movies/AnyGallery; the original is untouched.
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

        val r = MediaMetadataRetriever()
        durationMs = try {
            r.setDataSource(this, uri)
            r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (e: Exception) { 0L } finally { try { r.release() } catch (_: Exception) {} }
        if (durationMs <= 0) { toast("Cannot read this video."); finish(); return }

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(C.BG) }
        applyInsets(root)

        val top = TopBar(this, "Trim video") { finish() }
        top.addIcon(Ic.CHECK, "Save", C.ACCENT) { save() }
        root.addView(top, LinearLayout.LayoutParams(MATCH, WRAP))

        video = VideoView(this)
        video.setVideoURI(uri)
        video.setOnPreparedListener { video.seekTo(1) }       // show the first picture
        val box = FrameLayout(this).apply { setBackgroundColor(0xFF000000.toInt()) }
        box.addView(video, FrameLayout.LayoutParams(MATCH, MATCH, Gravity.CENTER))
        root.addView(box, LinearLayout.LayoutParams(MATCH, 0, 1f))

        bar = RangeBar(this)
        bar.onChange = { movedStart ->
            video.seekTo((if (movedStart) startMs() else endMs()).toInt())
            refreshInfo()
        }
        root.addView(bar, LinearLayout.LayoutParams(MATCH, WRAP))

        // fine adjustment, 0.1 second per tap (millisecond accuracy matters for exact cuts)
        val nudgeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun n(label: String, start: Boolean, delta: Long) {
            nudgeRow.addView(chip(label, false) { nudge(start, delta) }.also { it.setBackgroundColor(C.BAR) },
                LinearLayout.LayoutParams(0, WRAP, 1f).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) })
        }
        n("Start \u22120.1", true, -100); n("Start +0.1", true, 100); n("End \u22120.1", false, -100); n("End +0.1", false, 100)
        root.addView(nudgeRow, LinearLayout.LayoutParams(MATCH, WRAP))

        info = TextView(this).apply { setTextColor(C.TEXT); textSize = 13f; gravity = Gravity.CENTER; setPadding(dp(12), dp(6), dp(12), dp(4)) }
        root.addView(info, LinearLayout.LayoutParams(MATCH, WRAP))

        val modes = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        keepChip = chip("Keep selection", true) { setMode(true) }
        discardChip = chip("Discard selection", false) { setMode(false) }
        modes.addView(keepChip, LinearLayout.LayoutParams(0, WRAP, 1f))
        modes.addView(discardChip, LinearLayout.LayoutParams(0, WRAP, 1f))
        root.addView(modes, LinearLayout.LayoutParams(MATCH, WRAP))
        root.addView(chip("\u25B6  Play selection", false) { playSelection() }.also { it.setBackgroundColor(C.BAR) }, LinearLayout.LayoutParams(MATCH, WRAP))
        root.addView(TextView(this).apply {
            text = "Exact cut (millisecond accurate). Saving can take a little while."
            setTextColor(C.SUB); textSize = 11f; gravity = Gravity.CENTER; setPadding(dp(12), dp(6), dp(12), dp(10))
        })

        setContentView(root)
        setMode(true)
    }

    private fun nudge(start: Boolean, deltaMs: Long) {
        val f = deltaMs.toFloat() / durationMs
        if (start) bar.start = (bar.start + f).coerceIn(0f, bar.end - 0.001f) else bar.end = (bar.end + f).coerceIn(bar.start + 0.001f, 1f)
        bar.invalidate()
        video.seekTo((if (start) startMs() else endMs()).toInt())
        refreshInfo()
    }

    private fun setMode(keep: Boolean) {
        keepInside = keep
        keepChip.setBackgroundColor(if (keep) C.ACCENT else C.BAR); keepChip.setTextColor(if (keep) C.BG else C.TEXT)
        discardChip.setBackgroundColor(if (keep) C.BAR else C.ACCENT); discardChip.setTextColor(if (keep) C.TEXT else C.ON_ACCENT)
        refreshInfo()
    }

    private fun resultMs(): Long = if (keepInside) endMs() - startMs() else durationMs - (endMs() - startMs())

    private fun refreshInfo() {
        val range = "${formatTimeMs(startMs())} \u2013 ${formatTimeMs(endMs())}"
        info.text = (if (keepInside) "Keep $range" else "Discard $range") + "   \u2192   new video: ${formatTime(resultMs())}"
    }

    /** Plays only the chosen part, then pauses. */
    private fun playSelection() {
        video.seekTo(startMs().toInt())
        video.start()
        handler.post(object : Runnable {
            override fun run() {
                if (!video.isPlaying) return
                if (video.currentPosition >= endMs()) video.pause() else handler.postDelayed(this, 30)
            }
        })
    }

    private fun save() {
        if (resultMs() < 500) { toast("The new video would be too short."); return }
        video.pause()
        val s = startMs(); val e = endMs(); val keep = keepInside
        val busy = showBusy("Cutting\u2026")
        val tmp = File(cacheDir, "trim_${System.currentTimeMillis()}.mp4")
        try {
            ExactTrimmer.trim(this, uri, tmp, s, e, durationMs, keep,
                done = { storeResult(tmp, busy, "Saved an exact copy in Movies/AnyGallery") },
                failed = { err -> fastCut(tmp, busy, s * 1000, e * 1000, keep, err) })
        } catch (t: Throwable) {
            fastCut(tmp, busy, s * 1000, e * 1000, keep, t)
        }
    }

    /** Fallback when exact cutting is not possible on this phone / video: lossless keyframe cut. */
    private fun fastCut(tmp: File, busy: AlertDialog, startUs: Long, endUs: Long, keep: Boolean, why: Throwable) {
        Thread {
            try {
                tmp.delete()
                VideoTrimmer.trim(applicationContext, uri, tmp, startUs, endUs, keep)
                runOnUiThread { storeResult(tmp, busy, "Exact cut was not possible here, so a fast keyframe cut was saved.") }
            } catch (t: Throwable) {
                runOnUiThread { busy.dismiss(); toast("Could not trim this video: ${why.message ?: t.message}"); tmp.delete() }
            }
        }.start()
    }

    private fun storeResult(tmp: File, busy: AlertDialog, message: String) {
        Thread {
            try {
                MediaSaver.save(applicationContext, true, "AnyGallery_${stamp()}.mp4", "video/mp4") { os -> tmp.inputStream().use { it.copyTo(os) } }
                runOnUiThread { busy.dismiss(); toast(message); finish() }
            } catch (t: Throwable) {
                runOnUiThread { busy.dismiss(); toast("Could not save: ${t.message}") }
            } finally { tmp.delete() }
        }.start()
    }

    override fun onPause() {
        super.onPause()
        if (::video.isInitialized) video.pause()
    }
}
