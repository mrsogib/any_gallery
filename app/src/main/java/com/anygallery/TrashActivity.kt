package com.anygallery

import android.os.Bundle
import android.text.format.Formatter
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView

/**
 * Trash screen.
 *  - Tap an item: a clear list: Restore / Delete forever (delete asks to confirm).
 *  - Long-press: select several, then Restore OR Delete forever (icons at the top, delete asks to confirm with the count).
 * There is intentionally NO "empty trash" button (owner: never delete everything at once).
 */
class TrashActivity : AppCompatActivity() {

    private lateinit var topBar: TopBar
    private lateinit var recycler: RecyclerView
    private lateinit var empty: TextView
    private val adapter = TrashAdapter()
    private lateinit var prefs: Prefs
    private var entries: List<TrashEntry> = emptyList()
    private val selected = LinkedHashSet<String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(C.BG) }
        applyInsets(root)
        topBar = TopBar(this, "Trash") { if (selected.isNotEmpty()) { selected.clear(); refreshBar(); adapter.notifyDataSetChanged() } else finish() }
        root.addView(topBar, LinearLayout.LayoutParams(MATCH, WRAP))
        root.addView(TextView(this).apply {
            text = "Items are removed automatically ${TrashManager.RETENTION_DAYS} days after they were moved here."
            setTextColor(C.SUB); textSize = 12f; setPadding(dp(16), dp(8), dp(16), dp(8))
        })
        val body = FrameLayout(this)
        recycler = RecyclerView(this).apply { layoutManager = GridLayoutManager(this@TrashActivity, 3); adapter = this@TrashActivity.adapter }
        empty = TextView(this).apply { text = "Trash is empty"; setTextColor(C.SUB); gravity = Gravity.CENTER; visibility = View.GONE }
        body.addView(recycler, FrameLayout.LayoutParams(MATCH, MATCH))
        body.addView(empty, FrameLayout.LayoutParams(MATCH, MATCH))
        root.addView(body, LinearLayout.LayoutParams(MATCH, 0, 1f))
        setContentView(root)
        refreshBar()
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { if (selected.isNotEmpty()) { selected.clear(); refreshBar(); adapter.notifyDataSetChanged() } else finish() }
        })
    }

    override fun onResume() { super.onResume(); reload() }

    private fun reload() {
        Thread {
            val all = TrashManager.list(applicationContext)
            // Settings > Trash order: newest first (default) or the items closest to automatic removal first
            val list = if (prefs.trashOrder == 1) all.sortedBy { it.trashedAt } else all
            runOnUiThread {
                entries = list
                selected.retainAll(list.map { it.id }.toSet())
                refreshBar(); adapter.notifyDataSetChanged()
                empty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
            }
        }.start()
    }

    private fun refreshBar() {
        topBar.clearActions()
        if (selected.isEmpty()) {
            topBar.setTitleText(if (entries.isEmpty()) "Trash" else "Trash (${entries.size})")
            topBar.setBackIcon(Ic.BACK)
            topBar.addIcon(Ic.SORT, if (prefs.trashOrder == 0) "Showing newest first. Tap: soonest removal first" else "Showing soonest removal first. Tap: newest first") {
                prefs.trashOrder = 1 - prefs.trashOrder
                toast(if (prefs.trashOrder == 0) "Newest first" else "Soonest removal first")
                reload()
            }
        } else {
            topBar.setTitleText("${selected.size} selected")
            topBar.setBackIcon(Ic.CLOSE)
            topBar.addIcon(Ic.CHECK_CIRCLE, "Select all") { entries.forEach { selected.add(it.id) }; refreshBar(); adapter.notifyDataSetChanged() }
            topBar.addIcon(Ic.UNDO, "Restore selected", C.ACCENT) { restore(entries.filter { selected.contains(it.id) }) }
            topBar.addIcon(Ic.DELETE, "Delete forever", C.DANGER) { confirmForever(entries.filter { selected.contains(it.id) }) }
        }
        topBar.setBackVisible(true)
    }

    private fun restore(list: List<TrashEntry>) {
        val busy = showBusy("Restoring\u2026")
        Thread {
            var ok = 0
            for (e in list) if (TrashManager.restore(applicationContext, e)) ok++
            runOnUiThread {
                busy.dismiss()
                if (ok < list.size) toast("Restored $ok of ${list.size}.")
                selected.clear(); reload()
            }
        }.start()
    }

    private fun ask(e: TrashEntry) {
        val size = Formatter.formatFileSize(this, e.size)
        AlertDialog.Builder(this)
            .setTitle(e.name)
            .setItems(arrayOf(
                "Restore  ($size, ${TrashManager.daysLeft(e)} day(s) left)",
                "Delete forever"
            )) { _, which -> if (which == 0) restore(listOf(e)) else confirmForever(listOf(e)) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    /** Deletes one or several trash items for good, after asking. Works from the tap list and from selection. */
    private fun confirmForever(list: List<TrashEntry>) {
        if (list.isEmpty()) return
        val msg = if (list.size == 1) "Delete \"${list[0].name}\" forever? This cannot be undone."
                  else "Delete these ${list.size} items forever? This cannot be undone."
        AlertDialog.Builder(this)
            .setMessage(msg)
            .setPositiveButton("Delete forever") { _, _ ->
                val busy = showBusy("Deleting\u2026")
                Thread {
                    for (e in list) TrashManager.deleteForever(applicationContext, e)
                    runOnUiThread { busy.dismiss(); selected.clear(); reload() }
                }.start()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private class Cell(val frame: FrameLayout, val img: ImageView, val label: TextView, val check: ImageView) : RecyclerView.ViewHolder(frame)

    private inner class TrashAdapter : RecyclerView.Adapter<Cell>() {
        override fun getItemCount() = entries.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Cell {
            val ctx = this@TrashActivity
            val frame = FrameLayout(ctx).apply { setPadding(dp(2), dp(2), dp(2), dp(2)) }
            val img = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP; setBackgroundColor(C.BAR) }
            val label = TextView(ctx).apply {
                setTextColor(0xFFFFFFFF.toInt()); textSize = 11f; setPadding(dp(7), dp(2), dp(7), dp(2))
                background = android.graphics.drawable.GradientDrawable().apply { setColor(0x99000000.toInt()); cornerRadius = dpf(8f) }
            }
            val check = ImageView(ctx).apply { setImageDrawable(IconDrawable(Ic.CHECK_CIRCLE, C.ACCENT)); setBackgroundColor(0xAA000000.toInt()) }
            frame.addView(img, FrameLayout.LayoutParams(MATCH, MATCH))
            frame.addView(label, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM or Gravity.START).apply { setMargins(dp(6), 0, 0, dp(6)) })
            frame.addView(check, FrameLayout.LayoutParams(dp(26), dp(26), Gravity.TOP or Gravity.END).apply { setMargins(0, dp(4), dp(4), 0) })
            return Cell(frame, img, label, check)
        }

        override fun onBindViewHolder(h: Cell, pos: Int) {
            val e = entries[pos]
            val size = resources.displayMetrics.widthPixels / 3
            h.frame.layoutParams = RecyclerView.LayoutParams(MATCH, size)
            val left = TrashManager.daysLeft(e)
            h.label.text = "$left d left \u00B7 ${Formatter.formatShortFileSize(this@TrashActivity, e.size)}"
            // red badge when automatic removal is close
            (h.label.background as? android.graphics.drawable.GradientDrawable)?.setColor(if (left <= 7) 0xCCD32F2F.toInt() else 0x99000000.toInt())
            val path = TrashManager.fileFor(this@TrashActivity, e).absolutePath
            Thumbs.load(h.img, "trash-" + e.id) { ImageIO.thumbFromFile(path, e.isVideo, size) }
            val isSel = selected.contains(e.id)
            h.check.visibility = if (isSel) View.VISIBLE else View.GONE
            h.img.alpha = if (isSel) 0.55f else 1f
            fun toggle() { if (!selected.remove(e.id)) selected.add(e.id); refreshBar(); notifyDataSetChanged() }
            h.frame.setOnClickListener { if (selected.isNotEmpty()) toggle() else ask(e) }
            h.frame.setOnLongClickListener { toggle(); true }
        }
    }
}
