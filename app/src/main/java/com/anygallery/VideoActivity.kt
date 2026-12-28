package com.anygallery

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.GestureDetector
import android.view.ScaleGestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.SeekBar
import android.widget.TextView
import android.widget.VideoView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlin.math.abs

/**
 * Video player with our own controls:
 *  - swipe up/down on the LEFT half = brightness, on the RIGHT half = volume
 *  - swipe left/right = seek, double-tap left / right = back / forward 10 s, double-tap middle = play/pause
 *  - speed button (0.25x ... 3x) works while playing
 *  - one tap shows / hides the controls
 * Plays full screen (system bars hidden).
 */
class VideoActivity : AppCompatActivity() {

    private lateinit var video: VideoView
    private lateinit var root: FrameLayout
    private lateinit var controls: LinearLayout
    private lateinit var topRow: LinearLayout
    private lateinit var seek: SeekBar
    private lateinit var timeText: TextView
    private lateinit var playBtn: ImageView
    private lateinit var speedBtn: TextView
    private lateinit var hud: LinearLayout
    private lateinit var hudIcon: ImageView
    private lateinit var hudText: TextView

    private var player: MediaPlayer? = null
    private var speed = 1f
    private var resumeAt = 0                     // where to continue after leaving the screen
    private var controlsVisible = true
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var audio: AudioManager
    private var maxVol = 1
    private var volF = 0f
    private var bright = 0.5f
    private var seekTarget = -1
    private var gestureMode = 0              // 0 none, 1 brightness, 2 volume, 3 seek
    private var seekStart = 0
    private val opts by lazy { Prefs(this) }     // Settings > Video player
    private var zoom = 1f                         // pinch zoom of the picture (1 = fit)
    private var holdActive = false                // press-and-hold fast-forward in progress
    private var speedBeforeHold = 1f

    private val ticker = object : Runnable {
        override fun run() {
            if (::video.isInitialized && player != null && seekTarget < 0) {
                seek.max = video.duration.coerceAtLeast(1)
                seek.progress = video.currentPosition
                timeText.text = "${formatTime(video.currentPosition.toLong())} / ${formatTime(video.duration.toLong())}"
            }
            handler.postDelayed(this, 300)
        }
    }
    private val hideTask = Runnable { setControls(false) }
    private val hudHide = Runnable { hud.visibility = View.GONE }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri = Uri.parse(intent.getStringExtra("uri") ?: run { finish(); return })
        audio = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        maxVol = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        volF = audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat()
        bright = try { android.provider.Settings.System.getInt(contentResolver, android.provider.Settings.System.SCREEN_BRIGHTNESS) / 255f } catch (e: Exception) { 0.5f }

        root = FrameLayout(this).apply { setBackgroundColor(0xFF000000.toInt()) }
        video = VideoView(this)
        root.addView(video, FrameLayout.LayoutParams(MATCH, MATCH, Gravity.CENTER))      // CENTER keeps the video's own shape
        resumeAt = savedInstanceState?.getInt("pos") ?: 0
        video.setVideoURI(uri)
        video.setOnPreparedListener { mp -> player = mp; if (resumeAt > 0) video.seekTo(resumeAt); video.start(); applySpeed(); updatePlayIcon() }
        video.setOnCompletionListener { updatePlayIcon(); setControls(true) }
        video.setOnErrorListener { _, _, _ -> toast("This video cannot be played."); true }

        // ---- top row: back, title, trim, speed
        topRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setBackgroundColor(0x99000000.toInt()) }
        topRow.addView(iconView(Ic.BACK, 0xFFFFFFFF.toInt(), 24, "Back") { finish() })
        topRow.addView(TextView(this).apply { text = intent.getStringExtra("name") ?: ""; setTextColor(0xFFFFFFFF.toInt()); maxLines = 1; textSize = 15f }, LinearLayout.LayoutParams(0, WRAP, 1f))
        topRow.addView(iconView(Ic.CUT, 0xFFFFFFFF.toInt(), 24, "Trim") {
            startActivity(Intent(this, TrimActivity::class.java).putExtra("uri", uri.toString()).putExtra("name", intent.getStringExtra("name")))
        })
        speedBtn = TextView(this).apply {
            text = "1x"; textSize = 15f; setTextColor(C.ACCENT); gravity = Gravity.CENTER; setPadding(dp(14), dp(10), dp(14), dp(10))
            setOnClickListener { speedMenu(it) }
        }
        topRow.addView(speedBtn)
        root.addView(topRow, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.TOP))

        // ---- bottom controls: play/pause, time, seek bar
        controls = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setBackgroundColor(0x99000000.toInt()) }
        playBtn = iconView(Ic.PAUSE, 0xFFFFFFFF.toInt(), 28, "Play / pause") { togglePlay() }
        controls.addView(playBtn)
        seek = SeekBar(this)
        seek.tintAccent()
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) { if (fromUser) video.seekTo(p) }
            override fun onStartTrackingTouch(s: SeekBar?) { handler.removeCallbacks(hideTask) }
            override fun onStopTrackingTouch(s: SeekBar?) { scheduleHide() }
        })
        controls.addView(seek, LinearLayout.LayoutParams(0, WRAP, 1f))
        timeText = TextView(this).apply { setTextColor(0xFFFFFFFF.toInt()); textSize = 12f; setPadding(dp(8), 0, dp(12), 0); text = "0:00 / 0:00" }
        controls.addView(timeText)
        root.addView(controls, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM))

        // ---- centre message for brightness / volume / seek
        hud = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; setBackgroundColor(0xAA000000.toInt()); setPadding(dp(18), dp(12), dp(18), dp(12)); visibility = View.GONE }
        hudIcon = ImageView(this)
        hudText = TextView(this).apply { setTextColor(0xFFFFFFFF.toInt()); textSize = 18f; setPadding(dp(10), 0, 0, 0) }
        hud.addView(hudIcon, LinearLayout.LayoutParams(dp(26), dp(26)))
        hud.addView(hudText)
        root.addView(hud, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.CENTER))

        installGestures()
        setContentView(root)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, root).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
        handler.post(ticker)
        scheduleHide()
    }

    // ---------------- playback ----------------

    private fun togglePlay() {
        if (video.isPlaying) video.pause() else { video.start(); applySpeed() }
        updatePlayIcon()
        scheduleHide()
    }

    private fun updatePlayIcon() { playBtn.setImageDrawable(IconDrawable(if (video.isPlaying) Ic.PAUSE else Ic.PLAY, 0xFFFFFFFF.toInt())) }

    /** Speed can only be set while playing (setting it on a paused player would start it). */
    private fun applySpeed() {
        val mp = player ?: return
        if (!video.isPlaying) return
        try { mp.playbackParams = PlaybackParams().setSpeed(speed) } catch (e: Exception) { toast("This video cannot change speed.") }
    }

    private fun speedMenu(anchor: View) {
        val speeds = floatArrayOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f, 3f)
        val m = PopupMenu(this, anchor)
        speeds.forEachIndexed { i, s -> m.menu.add(0, i, i, (if (s == speed) "\u2713 " else "") + "${s}x") }
        m.setOnMenuItemClickListener {
            speed = speeds[it.itemId]
            speedBtn.text = "${speed}x".replace(".0x", "x")
            applySpeed()
            true
        }
        m.show()
    }

    private fun setControls(show: Boolean) {
        controlsVisible = show
        val v = if (show) View.VISIBLE else View.GONE
        topRow.visibility = v; controls.visibility = v
        if (show) scheduleHide()
    }

    private fun scheduleHide() {
        handler.removeCallbacks(hideTask)
        if (video.isPlaying) handler.postDelayed(hideTask, 3500)
    }

    // ---------------- gestures ----------------

    private fun showHud(icon: Int, text: String) {
        hudIcon.setImageDrawable(IconDrawable(icon, 0xFFFFFFFF.toInt()))
        hudText.text = text
        hud.visibility = View.VISIBLE
        handler.removeCallbacks(hudHide)
        handler.postDelayed(hudHide, 900)
    }

    /** Pinch zoom of the picture (Settings > Pinch to zoom). Zoom 1 = fit; the picture is moved back to the centre at 1. */
    private val scaleDetector by lazy {
        ScaleGestureDetector(this, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(d: ScaleGestureDetector): Boolean {
                zoom = (zoom * d.scaleFactor).coerceIn(1f, 4f)
                video.scaleX = zoom; video.scaleY = zoom
                if (zoom <= 1.02f) { zoom = 1f; video.scaleX = 1f; video.scaleY = 1f; video.translationX = 0f; video.translationY = 0f }
                showHud(Ic.EYE, "${"%.1f".format(zoom)}x")
                return true
            }
        })
    }

    private fun installGestures() {
        val detector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean { gestureMode = 0; return true }

            override fun onSingleTapConfirmed(e: MotionEvent): Boolean { setControls(!controlsVisible); return true }

            override fun onDoubleTap(e: MotionEvent): Boolean {
                val third = root.width / 3f
                val sec = Prefs.skipSeconds[opts.videoSkip.coerceIn(0, Prefs.skipSeconds.size - 1)]     // Settings: 5 / 10 / 15 / 30 s
                when {
                    e.x < third -> { video.seekTo((video.currentPosition - sec * 1000).coerceAtLeast(0)); showHud(Ic.BACK, "\u2212$sec s") }
                    e.x > 2 * third -> { video.seekTo((video.currentPosition + sec * 1000).coerceAtMost(video.duration)); showHud(Ic.MOVE, "+$sec s") }
                    else -> togglePlay()
                }
                return true
            }

            override fun onLongPress(e: MotionEvent) {
                // hold = play faster until the finger lifts (Settings > Hold to fast-forward)
                if (!opts.videoHoldSpeed || !video.isPlaying || scaleDetector.isInProgress || gestureMode != 0) return
                holdActive = true
                speedBeforeHold = speed
                speed = Prefs.holdSpeeds[opts.videoHoldValue.coerceIn(0, Prefs.holdSpeeds.size - 1)]
                applySpeed()
                showHud(Ic.PLAY, "${speed.toInt()}x")
            }

            override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
                if (e1 == null || holdActive || scaleDetector.isInProgress) return false
                if (zoom > 1.02f) {                                       // zoomed in: dragging moves the picture
                    video.translationX = (video.translationX - dx).coerceIn(-(zoom - 1f) * root.width / 2f, (zoom - 1f) * root.width / 2f)
                    video.translationY = (video.translationY - dy).coerceIn(-(zoom - 1f) * root.height / 2f, (zoom - 1f) * root.height / 2f)
                    return true
                }
                if (!opts.videoSwipes) return false
                if (gestureMode == 0) {                                   // decide by the first movement
                    gestureMode = if (abs(dy) > abs(dx)) (if (e1.x < root.width / 2f) 1 else 2) else 3
                    if (gestureMode == 3) { seekStart = video.currentPosition; seekTarget = seekStart }
                }
                when (gestureMode) {
                    1 -> {                                                  // brightness
                        bright = (bright + dy / root.height * 1.3f).coerceIn(0.01f, 1f)
                        window.attributes = window.attributes.also { it.screenBrightness = bright }
                        showHud(Ic.SUN, "${(bright * 100).toInt()}%")
                    }
                    2 -> {                                                  // volume
                        volF = (volF + dy / root.height * maxVol * 1.3f).coerceIn(0f, maxVol.toFloat())
                        audio.setStreamVolume(AudioManager.STREAM_MUSIC, volF.toInt(), 0)
                        showHud(Ic.VOLUME, "${(volF / maxVol * 100).toInt()}%")
                    }
                    3 -> {                                                  // seek
                        val span = video.duration.coerceAtLeast(1)
                        seekTarget = (seekTarget - dx / root.width * span * 0.6f).toInt().coerceIn(0, span)
                        showHud(if (seekTarget >= seekStart) Ic.MOVE else Ic.BACK,
                            "${formatTime(seekTarget.toLong())}  (${if (seekTarget >= seekStart) "+" else "\u2212"}${abs(seekTarget - seekStart) / 1000} s)")
                    }
                }
                return true
            }
        })
        root.setOnTouchListener { _, e ->
            if (opts.videoPinchZoom) scaleDetector.onTouchEvent(e)
            detector.onTouchEvent(e)
            if ((e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) && holdActive) {
                holdActive = false; speed = speedBeforeHold; applySpeed()           // let go = back to normal speed
            }
            if ((e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) && gestureMode == 3 && seekTarget >= 0) {
                video.seekTo(seekTarget); seekTarget = -1
            }
            true
        }
    }

    override fun onPause() {
        super.onPause()
        // What: remember the position. Why: the video started again from 0 after Trim or another app.
        if (::video.isInitialized) { if (player != null) resumeAt = video.currentPosition; video.pause(); updatePlayIcon() }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("pos", resumeAt)
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacksAndMessages(null)
    }
}
