package com.anygallery

import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView

/**
 * Trash screen. Tap an item -> Restore or Delete forever (asks to confirm).
 * There is intentionally NO "empty trash" button (owner: never delete everything at once).
 */
class TrashActivity : AppCompatActivity() {

    private lateinit var recycler: RecyclerView
    private lateinit var empty: TextView
    private val adapter = TrashAdapter()
    private var entries: List<TrashEntry> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(C.BG) }
        applyInsets(root)
        root.addView(TopBar(this, "Trash") { finish() }, LinearLayout.LayoutParams(MATCH, WRAP))
        root.addView(TextView(this).apply {
            text = "Items are removed automatically ${TrashManager.RETENTION_DAYS} days after they were moved here."
            setTextColor(C.SUB); textSize = 12f; setPadding(dp(16), dp(8), dp(16), dp(8))
        })
        val body = FrameLayout(this)
        recycler = RecyclerView(this).apply {
            layoutManager = GridLayoutManager(this@TrashActivity, 3)
            adapter = this@TrashActivity.adapter
        }
        empty = TextView(this).apply {
            text = "Trash is empty"; setTextColor(C.SUB); gravity = Gravity.CENTER; visibility = android.view.View.GONE
        }
        body.addView(recycler, FrameLayout.LayoutParams(MATCH, MATCH))
        body.addView(empty, FrameLayout.LayoutParams(MATCH, MATCH))
        root.addView(body, LinearLayout.LayoutParams(MATCH, 0, 1f))
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        Thread {
            val list = TrashManager.list(applicationContext)
            runOnUiThread { entries = list; adapter.notifyDataSetChanged(); empty.visibility = if (list.isEmpty()) android.view.View.VISIBLE else android.view.View.GONE }
        }.start()
    }

    private fun ask(e: TrashEntry) {
        AlertDialog.Builder(this)
            .setTitle(e.name)
            .setMessage("${TrashManager.daysLeft(e)} day(s) left before automatic removal.")
            .setPositiveButton("Restore") { _, _ ->
                Thread {
                    val ok = TrashManager.restore(applicationContext, e)
                    runOnUiThread { if (!ok) toast("Could not restore this item."); onResume() }
                }.start()
            }
            .setNegativeButton("Delete forever") { _, _ -> confirmForever(e) }
            .setNeutralButton("Cancel", null)
            .show()
    }

    private fun confirmForever(e: TrashEntry) {
        AlertDialog.Builder(this)
            .setMessage("Delete \"${e.name}\" forever? This cannot be undone.")
            .setPositiveButton("Delete forever") { _, _ ->
                Thread {
                    TrashManager.deleteForever(applicationContext, e)
                    runOnUiThread { onResume() }
                }.start()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private inner class Cell(val frame: FrameLayout, val img: ImageView, val label: TextView) : RecyclerView.ViewHolder(frame)

    private inner class TrashAdapter : RecyclerView.Adapter<Cell>() {
        override fun getItemCount() = entries.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Cell {
            val frame = FrameLayout(this@TrashActivity).apply { setPadding(1, 1, 1, 1) }
            val img = ImageView(this@TrashActivity).apply { scaleType = ImageView.ScaleType.CENTER_CROP; setBackgroundColor(C.BAR) }
            val label = TextView(this@TrashActivity).apply {
                setTextColor(C.TEXT); textSize = 11f; setBackgroundColor(0x99000000.toInt()); setPadding(dp(4), dp(2), dp(4), dp(2))
            }
            frame.addView(img, FrameLayout.LayoutParams(MATCH, MATCH))
            frame.addView(label, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM or Gravity.START))
            return Cell(frame, img, label)
        }

        override fun onBindViewHolder(h: Cell, pos: Int) {
            val e = entries[pos]
            val size = (resources.displayMetrics.widthPixels / 3)
            h.frame.layoutParams = RecyclerView.LayoutParams(MATCH, size)
            h.label.text = "${TrashManager.daysLeft(e)} d left"
            val path = TrashManager.fileFor(this@TrashActivity, e).absolutePath
            Thumbs.load(h.img, "trash-" + e.id) { ImageIO.thumbFromFile(path, e.isVideo, size) }
            h.frame.setOnClickListener { ask(e) }
        }
    }
}
