package com.anygallery

import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.MediaController
import android.widget.VideoView
import androidx.appcompat.app.AppCompatActivity

/** Plays one video with the standard Android controls (play/pause, seek bar). */
class VideoActivity : AppCompatActivity() {
    private lateinit var video: VideoView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri = Uri.parse(intent.getStringExtra("uri") ?: run { finish(); return })

        val root = FrameLayout(this).apply { setBackgroundColor(0xFF000000.toInt()) }
        applyInsets(root)
        video = VideoView(this)
        val controller = MediaController(this)
        controller.setAnchorView(video)
        video.setMediaController(controller)
        video.setVideoURI(uri)
        video.setOnErrorListener { _, _, _ -> toast("This video cannot be played."); true }
        video.setOnPreparedListener { video.start() }
        // CENTER gravity lets VideoView keep the video's own aspect ratio (black bars, no stretching).
        root.addView(video, FrameLayout.LayoutParams(MATCH, MATCH, Gravity.CENTER))
        setContentView(root)
    }

    override fun onPause() {
        super.onPause()
        if (::video.isInitialized) video.pause()
    }
}
