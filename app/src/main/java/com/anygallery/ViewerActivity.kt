package com.anygallery

import android.content.Intent
import android.graphics.drawable.BitmapDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2

/**
 * Full screen viewer: swipe left/right between items, pinch to zoom, tap to hide/show the bars.
 * Bottom bar: Share, Edit (photo) or Trim (video), Delete (-> Trash).
 * Tapping a video opens VideoActivity to play it.
 */
class ViewerActivity : AppCompatActivity() {

    private val items = ArrayList<MediaItem>()
    private lateinit var pager: ViewPager2
    private lateinit var topBar: TopBar
    private lateinit var bottomBar: LinearLayout
    private lateinit var editLabel: TextView
    private var chromeVisible = true

    private val deleteFlow = DeleteFlow(this) { gone -> onDeleted(gone) }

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
        topBar.setBackgroundColor(0xAA1E1E1E.toInt())
        root.addView(topBar, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.TOP))

        bottomBar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setBackgroundColor(0xAA1E1E1E.toInt()) }
        bottomBar.addView(barButton("Share", C.ACCENT) { current()?.let { ShareHelper.share(this, listOf(it)) } })
        editLabel = barButton("Edit", C.ACCENT) { editCurrent() }
        bottomBar.addView(editLabel)
        bottomBar.addView(barButton("Delete", C.DANGER) { current()?.let { deleteFlow.delete(listOf(it)) } })
        root.addView(bottomBar, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM))

        setContentView(root)
        updateBars()
    }

    private fun barButton(text: String, color: Int, onClick: () -> Unit): TextView =
        TextView(this).apply {
            this.text = text; textSize = 15f; setTextColor(color); gravity = Gravity.CENTER
            setPadding(0, dp(16), 0, dp(16))
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f)
        }

    private fun current(): MediaItem? = items.getOrNull(pager.currentItem)

    private fun updateBars() {
        val it = current() ?: return
        topBar.setTitleText(it.name)
        editLabel.text = if (it.isVideo) "Trim" else "Edit"
    }

    private fun toggleChrome() {
        chromeVisible = !chromeVisible
        val v = if (chromeVisible) View.VISIBLE else View.GONE
        topBar.visibility = v
        bottomBar.visibility = v
    }

    private fun editCurrent() {
        val it = current() ?: return
        val target = if (it.isVideo) TrimActivity::class.java else EditorActivity::class.java
        startActivity(Intent(this, target).putExtra("uri", it.key).putExtra("name", it.name).putExtra("mime", it.mime))
    }

    private fun onDeleted(gone: List<MediaItem>) {
        val keys = gone.map { it.key }.toSet()
        val pos = pager.currentItem
        items.removeAll { keys.contains(it.key) }
        if (items.isEmpty()) { finish(); return }
        pager.adapter?.notifyDataSetChanged()
        pager.setCurrentItem(pos.coerceIn(0, items.size - 1), false)
        updateBars()
    }

    private class Page(val frame: FrameLayout, val zoom: ZoomImageView, val play: TextView) : RecyclerView.ViewHolder(frame)

    private inner class PageAdapter : RecyclerView.Adapter<Page>() {
        override fun getItemCount() = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Page {
            val frame = FrameLayout(this@ViewerActivity).apply { layoutParams = ViewGroup.LayoutParams(MATCH, MATCH) }
            val zoom = ZoomImageView(this@ViewerActivity)
            val play = TextView(this@ViewerActivity).apply {
                text = "\u25B6"; textSize = 56f; setTextColor(0xFFFFFFFF.toInt()); gravity = Gravity.CENTER
                setShadowLayer(12f, 0f, 0f, 0xFF000000.toInt())
            }
            frame.addView(zoom, FrameLayout.LayoutParams(MATCH, MATCH))
            frame.addView(play, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.CENTER))
            return Page(frame, zoom, play)
        }

        override fun onBindViewHolder(h: Page, pos: Int) {
            val item = items[pos]
            val ctx = this@ViewerActivity
            val side = maxOf(resources.displayMetrics.widthPixels, resources.displayMetrics.heightPixels)
            h.zoom.setImageDrawable(null)
            if (item.isVideo) {
                h.zoom.zoomEnabled = false
                h.play.visibility = View.VISIBLE
                Thumbs.loadFull(h.zoom, item.key + "#v") {
                    ImageIO.thumb(ctx, item, 1080)?.let { BitmapDrawable(resources, it) }
                }
                h.zoom.onTap = {
                    startActivity(Intent(ctx, VideoActivity::class.java).putExtra("uri", item.key))
                }
            } else {
                h.zoom.zoomEnabled = true
                h.play.visibility = View.GONE
                // Show the small grid thumbnail instantly, then replace it with the sharp picture.
                Thumbs.cached(item.key)?.let { h.zoom.setImageBitmap(it) }
                Thumbs.loadFull(h.zoom, item.key + "#full") { ImageIO.loadFull(ctx, item.uri, (side * 1.5f).toInt()) }
                h.zoom.onTap = { toggleChrome() }
            }
        }
    }
}
