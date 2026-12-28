package com.anygallery

import android.app.WallpaperManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView

/**
 * Shows Any Gallery in the phone's "Set wallpaper" menu (action SET_WALLPAPER).
 * Pick a photo from the grid; the system crop screen opens (or, if the phone has none,
 * we ask Home / Lock / Both and set it directly).
 */
class WallpaperPickActivity : AppCompatActivity() {

    private var items: List<MediaItem> = emptyList()
    private lateinit var recycler: RecyclerView

    private val permLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { load() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(C.BG) }
        applyInsets(root)
        root.addView(TopBar(this, "Set wallpaper") { finish() }, LinearLayout.LayoutParams(MATCH, WRAP))
        recycler = RecyclerView(this).apply {
            layoutManager = GridLayoutManager(this@WallpaperPickActivity, 3)
            adapter = Adapter()
        }
        root.addView(recycler, LinearLayout.LayoutParams(MATCH, 0, 1f))
        setContentView(root)
        if (Perms.hasRead(this)) load() else permLauncher.launch(Perms.readPermissions())
    }

    private fun load() {
        if (!Perms.hasRead(this)) { toast("Allow photo access to pick a wallpaper."); return }
        Thread {
            val list = MediaRepository.loadAll(applicationContext).filter { !it.isVideo }   // photos only, newest first
            runOnUiThread { items = list; recycler.adapter?.notifyDataSetChanged() }
        }.start()
    }

    private fun pick(item: MediaItem) {
        val wm = WallpaperManager.getInstance(this)
        try {
            startActivity(wm.getCropAndSetWallpaperIntent(item.uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
            finish()
        } catch (e: Exception) {
            chooseWhere(item)   // this phone has no system crop screen
        }
    }

    private fun chooseWhere(item: MediaItem) {
        // What: Android 6 has no separate lock-screen wallpaper. How: below API 24 set the wallpaper directly.
        // Why: the 4-argument setStream and FLAG_* are API 24 and would crash on Android 6.
        if (Build.VERSION.SDK_INT < 24) {
            setPicture(item) { WallpaperManager.getInstance(this).setStream(it) }
            return
        }
        val flags = intArrayOf(WallpaperManager.FLAG_SYSTEM, WallpaperManager.FLAG_LOCK, WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK)
        AlertDialog.Builder(this).setTitle("Set wallpaper")
            .setItems(arrayOf("Home screen", "Lock screen", "Home and lock screen")) { _, which ->
                // What: apply the chosen screen. How: only reached on API 24+ (guard above). Why: API 24 call.
                if (Build.VERSION.SDK_INT >= 24) setPicture(item) { WallpaperManager.getInstance(this).setStream(it, null, true, flags[which]) }
            }
            .setNegativeButton("Cancel", null).show()
    }

    /** What: shared "set wallpaper" work. How: background thread with a busy dialog. Why: both Android paths use it. */
    private fun setPicture(item: MediaItem, apply: (java.io.InputStream) -> Unit) {
        val busy = showBusy("Setting wallpaper\u2026")
        Thread {
            val ok = try {
                contentResolver.openInputStream(item.uri)?.use { apply(it) } != null
            } catch (e: Exception) { false }
            runOnUiThread { busy.dismiss(); if (ok) { toast("Wallpaper set."); finish() } else toast("Could not set the wallpaper.") }
        }.start()
    }

    private inner class Adapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount() = items.size
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val img = ImageView(this@WallpaperPickActivity).apply { scaleType = ImageView.ScaleType.CENTER_CROP; setBackgroundColor(C.BAR); setPadding(1, 1, 1, 1) }
            return object : RecyclerView.ViewHolder(img) {}
        }
        override fun onBindViewHolder(h: RecyclerView.ViewHolder, pos: Int) {
            val item = items[pos]
            val size = resources.displayMetrics.widthPixels / 3
            val img = h.itemView as ImageView
            img.layoutParams = RecyclerView.LayoutParams(MATCH, size)
            Thumbs.load(img, item.key) { ImageIO.thumb(applicationContext, item, size) }
            img.setOnClickListener { pick(item) }
        }
    }
}
