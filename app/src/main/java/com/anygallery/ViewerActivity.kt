package com.anygallery

import android.content.Intent
import android.graphics.drawable.BitmapDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2

/**
 * Full screen viewer: swipe between items, pinch / double-tap to zoom, tap to hide the bars.
 * Top bar (icons): Back, Favourite, DELETE (top = hard to hit by accident), More (details, rename, copy, move, set as, slideshow).
 * Bottom bar (icons): Share, Edit (photo) or Trim (video), Details.
 */
class ViewerActivity : AppCompatActivity() {

    private val items = ArrayList<MediaItem>()
    private lateinit var pager: ViewPager2
    private lateinit var topBar: TopBar
    private lateinit var bottomBar: LinearLayout
    private lateinit var editIcon: ImageView
    private var chromeVisible = true
    private val handler = Handler(Looper.getMainLooper())
    private var slideshow = false
    private val slideTask = object : Runnable {
        override fun run() {
            if (!slideshow) return
            val next = (pager.currentItem + 1) % items.size
            pager.setCurrentItem(next, true)
            handler.postDelayed(this, 3000)
        }
    }

    private val deleteFlow = DeleteFlow(this) { gone -> removeItems(gone) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        items.addAll(ViewerSession.items)
        if (items.isEmpty()) { finish(); return }

        val root = FrameLayout(this).apply { setBackgroundColor(0xFF000000.toInt()) }
        applyInsets(root)

        pager = ViewPager2(this).apply {
            adapter = PageAdapter()
            offscreenPageLimit = 1
            setCurrentItem(intent.getIntExtra("pos", 0).coerceIn(0, items.size - 1), false)
            registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
                override fun onPageSelected(position: Int) { updateBars() }
            })
        }
        root.addView(pager, FrameLayout.LayoutParams(MATCH, MATCH))

        topBar = TopBar(this, "") { finish() }
        topBar.setBackgroundColor(0xB31E1E1E.toInt())
        root.addView(topBar, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.TOP))

        bottomBar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setBackgroundColor(0xB31E1E1E.toInt()) }
        bottomBar.addView(bar(Ic.SHARE, "Share") { current()?.let { ShareHelper.share(this, listOf(it)) } })
        editIcon = bar(Ic.EDIT, "Edit") { editCurrent() }
        bottomBar.addView(editIcon)
        bottomBar.addView(bar(Ic.INFO, "Details") { current()?.let { Dialogs.info(this, it) } })
        root.addView(bottomBar, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM))

        setContentView(root)
        updateBars()
    }

    override fun onDestroy() {
        super.onDestroy()
        slideshow = false
        handler.removeCallbacksAndMessages(null)
    }

    private fun bar(kind: Int, desc: String, onClick: () -> Unit): ImageView =
        iconView(kind, C.TEXT, 24, desc) { onClick() }.also { it.layoutParams = LinearLayout.LayoutParams(0, dp(52), 1f) }

    private fun current(): MediaItem? = items.getOrNull(pager.currentItem)

    /** Refreshes title and the icons that depend on the current item. */
    private fun updateBars() {
        val item = current() ?: return
        topBar.setTitleText(item.name)
        topBar.clearActions()
        val fav = Favs.isFav(this, item)
        topBar.addIcon(if (fav) Ic.HEART_FILL else Ic.HEART, "Favourite", if (fav) C.DANGER else C.TEXT) { Favs.toggle(this, item); updateBars() }
        topBar.addIcon(Ic.DELETE, "Delete", C.DANGER) { deleteFlow.delete(listOf(item)) }               // Delete is at the TOP
        topBar.addIcon(Ic.MORE, "More") { moreMenu(it) }
        editIcon.setImageDrawable(IconDrawable(if (item.isVideo) Ic.CUT else Ic.EDIT, C.TEXT))
        editIcon.contentDescription = if (item.isVideo) "Trim" else "Edit"
    }

    private fun moreMenu(anchor: View) {
        val m = PopupMenu(this, anchor)
        m.menu.add(0, 1, 0, "Rename")
        m.menu.add(0, 2, 1, "Copy to\u2026")
        m.menu.add(0, 3, 2, "Move to\u2026")
        if (current()?.isVideo == false) m.menu.add(0, 4, 3, "Set as\u2026")
        m.menu.add(0, 5, 4, if (slideshow) "Stop slideshow" else "Slideshow")
        m.setOnMenuItemClickListener {
            val item = current()
            when (it.itemId) {
                1 -> item?.let { i -> Dialogs.prompt(this, "Rename", i.name, "Rename") { n ->
                    Thread {
                        val ok = FileOps.rename(applicationContext, i, n)
                        runOnUiThread { if (ok) { toast("Renamed."); finish() } else toast("Could not rename (name may exist).") }
                    }.start()
                } }
                2 -> item?.let { transfer(it, false) }
                3 -> item?.let { transfer(it, true) }
                4 -> item?.let { i ->
                    val intent = Intent(Intent.ACTION_ATTACH_DATA).setDataAndType(i.uri, i.mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    intent.putExtra("mimeType", i.mime)
                    startActivity(Intent.createChooser(intent, "Set as"))
                }
                5 -> toggleSlideshow()
            }
            true
        }
        m.show()
    }

    private fun transfer(item: MediaItem, move: Boolean) {
        if (!Perms.hasDirectAccess(this)) { toast("Allow \"All files access\" in Settings to copy or move."); return }
        val buckets = MediaRepository.buckets(items, Prefs(this).customFolders)
        Dialogs.pickFolder(this, buckets, if (move) "Move to" else "Copy to") { dir ->
            Thread {
                val n = FileOps.transfer(applicationContext, listOf(item), dir, move)
                runOnUiThread {
                    toast(if (n > 0) "${if (move) "Moved" else "Copied"} to ${dir.name}" else "Nothing was ${if (move) "moved" else "copied"}.")
                    if (move && n > 0) removeItems(listOf(item))
                }
            }.start()
        }
    }

    private fun toggleSlideshow() {
        slideshow = !slideshow
        if (slideshow) {
            chromeVisible = true; toggleChrome()                 // hide bars
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            handler.postDelayed(slideTask, 3000)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            handler.removeCallbacks(slideTask)
        }
    }

    private fun toggleChrome() {
        chromeVisible = !chromeVisible
        val v = if (chromeVisible) View.VISIBLE else View.GONE
        topBar.visibility = v
        bottomBar.visibility = v
    }

    private fun editCurrent() {
        val item = current() ?: return
        val target = if (item.isVideo) TrimActivity::class.java else EditorActivity::class.java
        startActivity(Intent(this, target).putExtra("uri", item.key).putExtra("name", item.name).putExtra("mime", item.mime).putExtra("path", item.path))
    }

    private fun removeItems(gone: List<MediaItem>) {
        val keys = gone.map { it.key }.toSet()
        val pos = pager.currentItem
        items.removeAll { keys.contains(it.key) }
        if (items.isEmpty()) { finish(); return }
        pager.adapter?.notifyDataSetChanged()
        pager.setCurrentItem(pos.coerceIn(0, items.size - 1), false)
        updateBars()
    }

    private class Page(val frame: FrameLayout, val zoom: ZoomImageView, val play: ImageView) : RecyclerView.ViewHolder(frame)

    private inner class PageAdapter : RecyclerView.Adapter<Page>() {
        override fun getItemCount() = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Page {
            val ctx = this@ViewerActivity
            val frame = FrameLayout(ctx).apply { layoutParams = ViewGroup.LayoutParams(MATCH, MATCH) }
            val zoom = ZoomImageView(ctx)
            val play = ImageView(ctx).apply { setImageDrawable(IconDrawable(Ic.PLAY, 0xFFFFFFFF.toInt())); setBackgroundColor(0x66000000.toInt()); setPadding(dp(16), dp(16), dp(16), dp(16)) }
            frame.addView(zoom, FrameLayout.LayoutParams(MATCH, MATCH))
            frame.addView(play, FrameLayout.LayoutParams(dp(72), dp(72), Gravity.CENTER))
            return Page(frame, zoom, play)
        }

        override fun onBindViewHolder(h: Page, pos: Int) {
            val item = items[pos]
            val ctx = this@ViewerActivity
            val side = maxOf(resources.displayMetrics.widthPixels, resources.displayMetrics.heightPixels)
            h.zoom.setImageDrawable(null)
            // gestures chosen in Settings > Photo viewer
            val opts = Prefs(ctx)
            h.zoom.doubleTapZoom = opts.doubleTapZoom
            h.zoom.onSwipeUp = if (opts.swipeUpDetails) ({ Dialogs.info(ctx, item) }) else null
            h.zoom.onSwipeDown = if (opts.swipeDownClose) ({ finish() }) else null
            if (item.isVideo) {
                h.zoom.zoomEnabled = false
                h.play.visibility = View.VISIBLE
                Thumbs.loadFull(h.zoom, item.key + "#v") { ImageIO.thumb(ctx, item, 1080)?.let { BitmapDrawable(resources, it) } }
                h.zoom.onTap = {
                    startActivity(Intent(ctx, VideoActivity::class.java).putExtra("uri", item.key).putExtra("name", item.name).putExtra("mime", item.mime))
                }
            } else {
                h.zoom.zoomEnabled = true
                h.play.visibility = View.GONE
                Thumbs.cached(item.key)?.let { h.zoom.setImageBitmap(it) }      // instant low-res picture, replaced by the sharp one
                Thumbs.loadFull(h.zoom, item.key + "#full") { ImageIO.loadFull(ctx, item.uri, (side * 1.5f).toInt()) }
                h.zoom.onTap = { toggleChrome() }
            }
        }
    }
}
