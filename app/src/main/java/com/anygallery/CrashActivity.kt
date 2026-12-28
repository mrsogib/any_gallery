package com.anygallery

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * What: shows the error after a crash. How: runs in its own process (":crash", see the manifest) and uses
 * only plain Android views. Why: the owner has no computer to read logs, and this screen must still open
 * when the rest of the app cannot.
 */
class CrashActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val log = intent.getStringExtra("log") ?: "No details."
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(32, 96, 32, 96) }
        box.addView(Button(this).apply {
            text = "Copy error"
            setOnClickListener {
                (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("crash", log))
            }
        })
        box.addView(TextView(this).apply { text = log; textSize = 12f; setTextIsSelectable(true) })
        setContentView(ScrollView(this).apply { addView(box) })
    }
}
