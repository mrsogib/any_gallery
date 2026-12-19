package com.anygallery

import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.os.Environment
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView

/**
 * Home screen. Two tabs: "All" (every photo/video, newest first) and "Albums" (folders).
 * Long-press an item to select several (then Share / Delete).
 * Delete = move to Trash (see DeleteFlow). Only ONE setting exists on purpose (see showSettings).
 */
class MainActivity : AppCompatActivity() {

    private enum class Tab { ALL, ALBUMS }

    private lateinit var prefs: Prefs
    private lateinit var topBar: TopBar
    private lateinit var tabsRow: LinearLayout
    private lateinit var recycler: RecyclerView
    private lateinit var grid: GridLayoutManager
    private lateinit var emptyBox: LinearLayout
    private lateinit var emptyText: TextView
    private lateinit var emptyButton: TextView

    private val adapter = CellAdapter()
    private var all: List<MediaItem> = emptyList()
    private var tab = Tab.ALL
    private var openBucket: Long? = null               // set while inside one album
    private val selected = LinkedHashSet<String>()     // keys of selected items
    private var askedPermission = false

    private val permLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        askedPermission = true
        onPermissionChecked()
    }

    private val deleteFlow = DeleteFlow(this) { gone -> onItemsDeleted(gone) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        buildUi()
        // Owner rule: clean only items that are 45+ days old, each by its own age.
        Thread { TrashManager.purgeExpired(applicationContext) }.start()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    selected.isNotEmpty() -> { selected.clear(); refreshUi() }
                    openBucket != null -> { openBucket = null; refresh() }
                    else -> finish()
                }
            }
        })

        if (Perms.hasRead(this)) onPermissionChecked() else permLauncher.launch(Perms.readPermissions())
    }

    override fun onResume() {
        super.onResume()
        // Reload every time we come back (an edit, trim or restore may have changed the list).
        if (Perms.hasRead(this)) loadMedia()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        grid.spanCount = spanCount()
        adapter.notifyDataSetChanged()
    }

    // ---------------- UI ----------------

    private fun spanCount(): Int {
        val widthDp = resources.displayMetrics.widthPixels / resources.displayMetrics.density
        return maxOf(3, (widthDp / 110).toInt())
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(C.BG) }
        applyInsets(root)

        topBar = TopBar(this, "Any Gallery") { handleBackFromBar() }
        root.addView(topBar, LinearLayout.LayoutParams(MATCH, WRAP))

        tabsRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        root.addView(tabsRow, LinearLayout.LayoutParams(MATCH, WRAP))

        val body = FrameLayout(this)
        grid = GridLayoutManager(this, spanCount())
        recycler = RecyclerView(this).apply { layoutManager = grid; adapter = this@MainActivity.adapter }
        body.addView(recycler, FrameLayout.LayoutParams(MATCH, MATCH))

        emptyBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; visibility = View.GONE }
        emptyText = TextView(this).apply { setTextColor(C.SUB); gravity = Gravity.CENTER; setPadding(dp(24), dp(8), dp(24), dp(8)) }
        emptyButton = chip("Allow access", true) { onEmptyButton() }
        emptyBox.addView(emptyText)
        emptyBox.addView(emptyButton)
        body.addView(emptyBox, FrameLayout.LayoutParams(MATCH, MATCH))
        root.addView(body, LinearLayout.LayoutParams(MATCH, 0, 1f))
        setContentView(root)
        refreshUi()
    }

    private fun handleBackFromBar() {
        if (selected.isNotEmpty()) selected.clear() else openBucket = null
        refresh()
    }

    /** Rebuilds the top bar and tab row for the current state. */
    private fun refreshUi() {
        val selecting = selected.isNotEmpty()
        when {
            selecting -> {
                topBar.setTitleText("${selected.size} selected")
                topBar.setBackVisible(true)
                topBar.setActions(
                    "Share" to { ShareHelper.share(this, selectedItems()) },
                    "Delete" to { deleteFlow.delete(selectedItems()) }
                )
            }
            openBucket != null -> {
                topBar.setTitleText(all.firstOrNull { it.bucketId == openBucket }?.bucketName ?: "Album")
                topBar.setBackVisible(true)
                topBar.setActions("Trash" to { startActivity(Intent(this, TrashActivity::class.java)) })
            }
            else -> {
                topBar.setTitleText("Any Gallery")
                topBar.setBackVisible(false)
                topBar.setActions(
                    "Trash" to { startActivity(Intent(this, TrashActivity::class.java)) },
                    "Settings" to { showSettings() }
                )
            }
        }
        tabsRow.removeAllViews()
        if (!selecting && openBucket == null) {
            for (t in Tab.values()) {
                val label = if (t == Tab.ALL) "All" else "Albums"
                val c = chip(label, tab == t) { tab = t; refresh() }
                tabsRow.addView(c, LinearLayout.LayoutParams(0, WRAP, 1f))
            }
            tabsRow.visibility = View.VISIBLE
        } else {
            tabsRow.visibility = View.GONE
        }
        adapter.notifyDataSetChanged()
    }

    private fun selectedItems(): List<MediaItem> = all.filter { selected.contains(it.key) }

    // ---------------- data ----------------

    private fun visibleRows(): List<Any> = when {
        openBucket != null -> all.filter { it.bucketId == openBucket }
        tab == Tab.ALL -> all
        else -> MediaRepository.buckets(all)
    }

    private fun loadMedia() {
        Thread {
            val list = MediaRepository.loadAll(applicationContext)
            runOnUiThread { all = list; refresh() }
        }.start()
    }

    private fun refresh() {
        if (openBucket != null && all.none { it.bucketId == openBucket }) openBucket = null
        selected.retainAll(all.map { it.key }.toSet())
        refreshUi()
        val empty = adapter.rows().isEmpty()
        if (Perms.hasRead(this)) {
            emptyBox.visibility = if (empty) View.VISIBLE else View.GONE
            emptyText.text = "No photos or videos found"
            emptyButton.visibility = View.GONE
        }
    }

    private fun onItemsDeleted(gone: List<MediaItem>) {
        val keys = gone.map { it.key }.toSet()
        all = all.filter { !keys.contains(it.key) }
        selected.clear()
        toast("Moved ${gone.size} item(s) to Trash")
        refresh()
    }

    // ---------------- permissions ----------------

    private fun onPermissionChecked() {
        if (Perms.hasRead(this)) {
            emptyBox.visibility = View.GONE
            loadMedia()
            maybeExplainAllFiles()
        } else {
            emptyBox.visibility = View.VISIBLE
            emptyText.text = "Any Gallery needs permission to show your photos and videos."
            emptyButton.visibility = View.VISIBLE
            emptyButton.text = if (askedPermission) "Open settings" else "Allow access"
        }
    }

    private fun onEmptyButton() {
        if (askedPermission) Perms.openAppSettings(this) else permLauncher.launch(Perms.readPermissions())
    }

    /** One-time explanation of "All files access" (Android 11+). Needed only for the silent Trash. */
    private fun maybeExplainAllFiles() {
        if (android.os.Build.VERSION.SDK_INT < 30) return
        if (Environment.isExternalStorageManager() || prefs.askedAllFiles) return
        prefs.askedAllFiles = true
        AlertDialog.Builder(this)
            .setTitle("Silent Trash")
            .setMessage(
                "To move deleted items to Any Gallery's Trash without asking every time, Android needs " +
                    "\"All files access\".\n\nIf you skip this, Android will ask for confirmation on each delete " +
                    "and use its own Trash (30 days)."
            )
            .setPositiveButton("Allow") { _, _ -> Perms.openAllFilesSettings(this) }
            .setNegativeButton("Not now", null)
            .show()
    }

    // ---------------- settings (the ONLY user option) ----------------

    private fun showSettings() {
        val b = AlertDialog.Builder(this)
            .setTitle("Settings")
            .setMultiChoiceItems(arrayOf("Ask before moving to Trash"), booleanArrayOf(prefs.askBeforeDelete)) { _, _, checked ->
                prefs.askBeforeDelete = checked
            }
            .setPositiveButton("Done", null)
        if (android.os.Build.VERSION.SDK_INT >= 30 && !Environment.isExternalStorageManager()) {
            b.setNeutralButton("Allow silent Trash") { _, _ -> Perms.openAllFilesSettings(this) }
        }
        b.show()
    }

    // ---------------- grid ----------------

    private fun open(item: MediaItem) {
        val list = visibleRows().filterIsInstance<MediaItem>()
        ViewerSession.items = list
        startActivity(Intent(this, ViewerActivity::class.java).putExtra("pos", list.indexOf(item)))
    }

    private inner class Cell(
        val frame: FrameLayout, val img: ImageView, val label: TextView, val check: TextView
    ) : RecyclerView.ViewHolder(frame)

    private inner class CellAdapter : RecyclerView.Adapter<Cell>() {
        private var data: List<Any> = emptyList()

        fun rows(): List<Any> { data = visibleRows(); return data }

        override fun getItemCount(): Int = rows().size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Cell {
            val ctx = this@MainActivity
            val frame = FrameLayout(ctx).apply { setPadding(1, 1, 1, 1) }
            val img = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP; setBackgroundColor(C.BAR) }
            val label = TextView(ctx).apply {
                setTextColor(C.TEXT); textSize = 11f; setBackgroundColor(0x99000000.toInt()); setPadding(dp(4), dp(2), dp(4), dp(2))
            }
            val check = TextView(ctx).apply {
                text = "\u2713"; setTextColor(C.BG); setBackgroundColor(C.ACCENT); gravity = Gravity.CENTER; textSize = 14f
            }
            frame.addView(img, FrameLayout.LayoutParams(MATCH, MATCH))
            frame.addView(label, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM or Gravity.START))
            frame.addView(check, FrameLayout.LayoutParams(dp(24), dp(24), Gravity.TOP or Gravity.END))
            return Cell(frame, img, label, check)
        }

        override fun onBindViewHolder(h: Cell, pos: Int) {
            val row = rows()[pos]
            val size = (if (recycler.width > 0) recycler.width else resources.displayMetrics.widthPixels) / grid.spanCount
            h.frame.layoutParams = RecyclerView.LayoutParams(MATCH, size)
            when (row) {
                is MediaItem -> {
                    val isSel = selected.contains(row.key)
                    Thumbs.load(h.img, row.key) { ImageIO.thumb(this@MainActivity, row, size) }
                    h.label.visibility = if (row.isVideo) View.VISIBLE else View.GONE
                    h.label.text = "\u25B6 " + formatTime(row.durationMs)
                    h.check.visibility = if (isSel) View.VISIBLE else View.GONE
                    h.img.alpha = if (isSel) 0.6f else 1f
                    h.frame.setOnClickListener {
                        if (selected.isNotEmpty()) toggle(row) else open(row)
                    }
                    h.frame.setOnLongClickListener { toggle(row); true }
                }
                is Bucket -> {
                    Thumbs.load(h.img, row.cover.key) { ImageIO.thumb(this@MainActivity, row.cover, size) }
                    h.label.visibility = View.VISIBLE
                    h.label.text = "${row.name}  \u00B7  ${row.count}"
                    h.check.visibility = View.GONE
                    h.img.alpha = 1f
                    h.frame.setOnClickListener { openBucket = row.id; refresh() }
                    h.frame.setOnLongClickListener(null)
                }
            }
        }
    }

    private fun toggle(item: MediaItem) {
        if (!selected.remove(item.key)) selected.add(item.key)
        refreshUi()
    }
}
