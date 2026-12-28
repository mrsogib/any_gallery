package com.anygallery

import android.content.Intent
import android.content.res.Configuration
import android.graphics.Outline
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Home screen.
 *  - Bottom tabs (icons): All, Albums, Favourites. The tab opened at start is a Setting.
 *  - Top bar: search, select, and a dropdown (Sort, New folder, Trash, Settings) - Trash is hidden in the dropdown on purpose.
 *  - Long-press selects; selection shows Delete at the TOP (hard to hit by accident) and Share / Copy / Move / Favourite at the bottom.
 *  - Date headers group the grid when sorting by date.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var prefs: Prefs
    private lateinit var topBar: TopBar
    private lateinit var searchRow: LinearLayout
    private lateinit var searchBox: EditText
    private lateinit var recycler: RecyclerView
    private lateinit var grid: GridLayoutManager
    private lateinit var emptyBox: LinearLayout
    private lateinit var emptyText: TextView
    private lateinit var emptyButton: TextView
    private lateinit var navBar: LinearLayout
    private lateinit var actionBar: LinearLayout

    private val adapter = CellAdapter()
    private var all: List<MediaItem> = emptyList()
    private var rows: List<Any> = emptyList()             // MediaItem | Bucket | String (date header)
    private var tab = 0                                   // 0 All, 1 Albums, 2 Favourites
    private var openBucket: Bucket? = null
    private var query = ""
    private var searching = false
    private val selected = LinkedHashSet<String>()
    private var askedPermission = false

    // ---- options-driven helpers (Settings): filter chips, pinch columns, drag select, fast scroll ----
    private var filter = 0                                // 0 All, 1 Photos, 2 Videos, 3 Screenshots, 4 Favourites
    private lateinit var chipsScroll: HorizontalScrollView
    private lateinit var chipsRow: LinearLayout
    private lateinit var fastScroller: FastScroller
    private var builtVersion = 0                          // C.version this screen was built with
    private var dragSelecting = false
    private var lastDragPos = -1
    private var pinchAcc = 1f
    private val scaleDetector by lazy {
        ScaleGestureDetector(this, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScaleBegin(d: ScaleGestureDetector): Boolean { pinchAcc = 1f; return prefs.pinchGrid }
            override fun onScale(d: ScaleGestureDetector): Boolean {
                pinchAcc *= d.scaleFactor
                if (pinchAcc > 1.3f) { changeColumns(-1); pinchAcc = 1f }        // spread = bigger photos
                else if (pinchAcc < 0.77f) { changeColumns(1); pinchAcc = 1f }   // pinch = more per row
                return true
            }
        })
    }

    private val permLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        askedPermission = true
        onPermissionChecked()
    }
    private val deleteFlow = DeleteFlow(this) { gone -> onItemsDeleted(gone) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        builtVersion = C.version
        tab = prefs.defaultTab
        buildUi()
        Thread { TrashManager.purgeExpired(applicationContext) }.start()    // only items 45+ days old, each by its own age

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    selected.isNotEmpty() -> { selected.clear(); refresh() }
                    searching -> closeSearch()
                    openBucket != null -> { openBucket = null; refresh() }
                    else -> finish()
                }
            }
        })
        if (Perms.hasRead(this)) onPermissionChecked() else permLauncher.launch(Perms.readPermissions())
    }

    override fun onResume() {
        super.onResume()
        if (builtVersion != C.version) { recreate(); return }      // theme / accent changed in Settings
        applyOptions()
        if (Perms.hasRead(this)) loadMedia()
    }

    /** Re-reads the options that change the grid (columns, spacing, chips, fast scroll). */
    private fun applyOptions() {
        grid.spanCount = spanCount()
        fastScroller.enabled = prefs.fastScroll
        refreshChrome()
        adapter.notifyDataSetChanged()
    }

    /** Pinch in the grid: [delta] -1 = one column fewer (bigger photos), +1 = one more. */
    private fun changeColumns(delta: Int) {
        val next = (grid.spanCount + delta).coerceIn(2, 7)
        if (next == grid.spanCount) return
        prefs.gridCols = next
        grid.spanCount = next
        adapter.notifyDataSetChanged()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        grid.spanCount = spanCount()
        adapter.notifyDataSetChanged()
    }

    // ---------------- UI ----------------

    private fun spanCount(): Int {
        if (prefs.gridCols in 2..7) return prefs.gridCols            // chosen in Settings or by pinching
        val widthDp = resources.displayMetrics.widthPixels / resources.displayMetrics.density
        return maxOf(3, (widthDp / 110).toInt())
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(C.BG) }
        applyInsets(root)

        topBar = TopBar(this, "Any Gallery") { handleBackFromBar() }
        root.addView(topBar, LinearLayout.LayoutParams(MATCH, WRAP))

        searchRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setBackgroundColor(C.BAR); visibility = View.GONE }
        searchBox = EditText(this).apply {
            hint = "Search by name or folder"; setSingleLine(); setTextColor(C.TEXT); setHintTextColor(C.SUB)
            addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(s: Editable?) { query = s?.toString()?.trim() ?: ""; refresh() }
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            })
        }
        searchRow.addView(searchBox, LinearLayout.LayoutParams(0, WRAP, 1f).apply { setMargins(dp(16), 0, 0, 0) })
        searchRow.addView(iconView(Ic.CLOSE, C.TEXT, 20, "Close search") { closeSearch() })
        root.addView(searchRow, LinearLayout.LayoutParams(MATCH, WRAP))

        chipsRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(8), dp(6), dp(8), dp(6)) }
        chipsScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; setBackgroundColor(C.BG); addView(chipsRow) }
        root.addView(chipsScroll, LinearLayout.LayoutParams(MATCH, WRAP))

        val body = FrameLayout(this)
        grid = GridLayoutManager(this, spanCount())
        grid.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
            override fun getSpanSize(position: Int): Int = if (rows.getOrNull(position) is String) grid.spanCount else 1
        }
        recycler = RecyclerView(this).apply { layoutManager = grid; adapter = this@MainActivity.adapter; clipToPadding = false; setPadding(dp(4), dp(2), dp(4), dp(12)) }   // breathing room at the screen sides and bottom
        recycler.addOnItemTouchListener(object : RecyclerView.OnItemTouchListener {
            override fun onInterceptTouchEvent(rv: RecyclerView, e: MotionEvent): Boolean {
                if (prefs.pinchGrid) scaleDetector.onTouchEvent(e)
                if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) { dragSelecting = false; lastDragPos = -1 }
                if (dragSelecting && e.actionMasked == MotionEvent.ACTION_MOVE) { dragSelect(rv, e); return true }
                return scaleDetector.isInProgress
            }
            override fun onTouchEvent(rv: RecyclerView, e: MotionEvent) {
                if (prefs.pinchGrid) scaleDetector.onTouchEvent(e)
                when (e.actionMasked) {
                    MotionEvent.ACTION_MOVE -> if (dragSelecting) dragSelect(rv, e)
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { dragSelecting = false; lastDragPos = -1 }
                }
            }
            override fun onRequestDisallowInterceptTouchEvent(disallow: Boolean) {}
        })
        body.addView(recycler, FrameLayout.LayoutParams(MATCH, MATCH))
        fastScroller = FastScroller(this, recycler) { scrollLabel(it) }
        fastScroller.enabled = prefs.fastScroll
        body.addView(fastScroller, FrameLayout.LayoutParams(MATCH, MATCH))
        emptyBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; visibility = View.GONE }
        emptyText = TextView(this).apply { setTextColor(C.SUB); gravity = Gravity.CENTER; setPadding(dp(24), dp(8), dp(24), dp(8)) }
        emptyButton = chip("Allow access", true) { onEmptyButton() }
        emptyBox.addView(emptyText); emptyBox.addView(emptyButton)
        body.addView(emptyBox, FrameLayout.LayoutParams(MATCH, MATCH))
        root.addView(body, LinearLayout.LayoutParams(MATCH, 0, 1f))

        navBar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setBackgroundColor(C.BAR) }
        root.addView(navBar, LinearLayout.LayoutParams(MATCH, WRAP))
        actionBar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setBackgroundColor(C.BAR); gravity = Gravity.CENTER; visibility = View.GONE }
        root.addView(actionBar, LinearLayout.LayoutParams(MATCH, WRAP))
        setContentView(root)
        refreshChrome()
    }

    private fun handleBackFromBar() {
        when {
            selected.isNotEmpty() -> selected.clear()
            else -> openBucket = null
        }
        refresh()
    }

    private fun closeSearch() {
        searching = false; query = ""; searchBox.setText(""); searchRow.visibility = View.GONE; refresh()
    }

    /** Rebuilds top bar, bottom tabs and the selection action bar for the current state. */
    private fun refreshChrome() {
        val selecting = selected.isNotEmpty()
        topBar.clearActions()
        when {
            selecting -> {
                topBar.setTitleText("${selected.size} selected")
                topBar.setBackVisible(true); topBar.setBackIcon(Ic.CLOSE)
                topBar.addIcon(Ic.CHECK_CIRCLE, "Select all") { selectAll() }
                topBar.addIcon(Ic.DELETE, "Delete", C.DANGER) { deleteFlow.delete(selectedItems()) }      // Delete is at the TOP
                topBar.addIcon(Ic.MORE, "More") { selectionMenu(it) }
            }
            else -> {
                topBar.setTitleText(openBucket?.name ?: when (tab) { 1 -> "Albums"; 2 -> "Favourites"; else -> "Any Gallery" })
                topBar.setBackVisible(openBucket != null); topBar.setBackIcon(Ic.BACK)
                topBar.addIcon(Ic.SEARCH, "Search") { searching = true; searchRow.visibility = View.VISIBLE; searchBox.requestFocus() }
                topBar.addIcon(Ic.MORE, "More") { mainMenu(it) }
            }
        }
        // quick filter chips (an option); not shown while selecting or on the folder list
        chipsRow.removeAllViews()
        val showChips = prefs.filterChips && !selecting && !(tab == 1 && openBucket == null)
        chipsScroll.visibility = if (showChips) View.VISIBLE else View.GONE
        if (showChips) {
            listOf("All", "Photos", "Videos", "Screenshots", "Favourites").forEachIndexed { i, name ->
                val c = chip(name, i == filter) { filter = i; refresh() }
                c.textSize = 13f
                c.background = android.graphics.drawable.GradientDrawable().apply { cornerRadius = dpf(18f); setColor(if (i == filter) C.ACCENT else C.BAR) }
                chipsRow.addView(c, LinearLayout.LayoutParams(WRAP, WRAP).apply { setMargins(dp(3), 0, dp(3), 0) })
            }
        }
        // bottom tabs (icons)
        navBar.removeAllViews()
        val tabs = listOf(Triple(Ic.GRID, "All", 0), Triple(Ic.FOLDER, "Albums", 1), Triple(Ic.HEART, "Favourites", 2))
        for ((icon, label, idx) in tabs) {
            val on = tab == idx && openBucket == null || (openBucket != null && idx == 1)
            val item = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(0, dp(6), 0, dp(6)) }
            item.addView(ImageView(this).apply { setImageDrawable(IconDrawable(icon, if (on) C.ACCENT else C.SUB)) }, LinearLayout.LayoutParams(dp(24), dp(24)))
            item.addView(TextView(this).apply { text = label; textSize = 11f; setTextColor(if (on) C.ACCENT else C.SUB); gravity = Gravity.CENTER })
            item.setOnClickListener { tab = idx; openBucket = null; selected.clear(); refresh() }
            navBar.addView(item, LinearLayout.LayoutParams(0, WRAP, 1f))
        }
        navBar.visibility = if (selecting) View.GONE else View.VISIBLE
        // selection actions at the bottom: Share, Copy, Move, Favourite
        actionBar.removeAllViews()
        if (selecting) {
            actionBar.addView(iconView(Ic.SHARE, C.TEXT, 24, "Share") { ShareHelper.share(this, selectedItems()) })
            actionBar.addView(iconView(Ic.COPY, C.TEXT, 24, "Copy to folder") { chooseFolder(false) })
            actionBar.addView(iconView(Ic.MOVE, C.TEXT, 24, "Move to folder") { chooseFolder(true) })
            val items = selectedItems()
            val allFav = items.isNotEmpty() && items.all { Favs.isFav(this, it) }
            actionBar.addView(iconView(if (allFav) Ic.HEART_FILL else Ic.HEART, if (allFav) C.DANGER else C.TEXT, 24, "Favourite") {
                Favs.set(this, items, !allFav); selected.clear(); refresh()
            })
            for (i in 0 until actionBar.childCount) actionBar.getChildAt(i).layoutParams = LinearLayout.LayoutParams(0, dp(52), 1f)
            actionBar.visibility = View.VISIBLE
        } else actionBar.visibility = View.GONE
    }

    private fun selectionMenu(anchor: View) {
        val m = PopupMenu(this, anchor)
        val single = selected.size == 1
        if (single) { m.menu.add(0, 1, 0, "Rename"); m.menu.add(0, 2, 1, "Details") }
        m.menu.add(0, 3, 2, "Select none")
        m.setOnMenuItemClickListener {
            val item = selectedItems().firstOrNull()
            when (it.itemId) {
                1 -> item?.let { i -> Dialogs.prompt(this, "Rename", i.name, "Rename") { n ->
                    Thread {
                        val ok = FileOps.rename(applicationContext, i, n)
                        runOnUiThread { if (!ok) toast("Could not rename (name may exist)."); selected.clear(); loadMedia() }
                    }.start()
                } }
                2 -> item?.let { i -> Dialogs.info(this, i) }
                3 -> { selected.clear(); refresh() }
            }
            true
        }
        m.show()
    }

    /** The dropdown: Sort, New folder, Trash (hidden here, not on the main screen), Settings. */
    private fun mainMenu(anchor: View) {
        val m = PopupMenu(this, anchor)
        m.menu.add(0, 1, 0, "Sort by\u2026")
        m.menu.add(0, 2, 1, "New folder")
        m.menu.add(0, 3, 2, "Trash")
        m.menu.add(0, 4, 3, "Settings")
        m.setOnMenuItemClickListener {
            when (it.itemId) {
                1 -> showSort()
                2 -> newFolder()
                3 -> startActivity(Intent(this, TrashActivity::class.java))
                4 -> showSettings()
            }
            true
        }
        m.show()
    }

    // ---------------- data ----------------

    /** Key of the open folder for its own sort (path if known, else the folder id). */
    private fun folderKey(b: Bucket) = b.dir ?: "id${b.id}"

    /** The sort in force now: the open folder's own sort if it has one, else the whole-app sort. */
    private fun effectiveSort(): Pair<Int, Boolean> {
        val f = openBucket
        return (if (f != null) prefs.folderSort(folderKey(f)) else null) ?: Pair(prefs.sortBy, prefs.sortAsc)
    }

    private fun selectedItems(): List<MediaItem> = all.filter { selected.contains(it.key) }

    private fun selectAll() {
        rows.filterIsInstance<MediaItem>().forEach { selected.add(it.key) }
        refresh()
    }

    private fun loadMedia() {
        Thread {
            val list = MediaRepository.loadAll(applicationContext)
            runOnUiThread { all = list; refresh() }
        }.start()
    }

    private fun dayLabel(ms: Long): String {
        val now = Calendar.getInstance()
        val d = Calendar.getInstance().apply { timeInMillis = ms }
        val sameYear = now.get(Calendar.YEAR) == d.get(Calendar.YEAR)
        val diff = now.get(Calendar.DAY_OF_YEAR) - d.get(Calendar.DAY_OF_YEAR)
        return when {
            sameYear && diff == 0 -> "Today"
            sameYear && diff == 1 -> "Yesterday"
            else -> SimpleDateFormat("EEE, d MMM yyyy", Locale.getDefault()).format(Date(ms))
        }
    }

    private fun isScreenshot(i: MediaItem) =
        i.name.startsWith("Screenshot", true) || i.bucketName.contains("screenshot", true) || (i.dir?.contains("screenshot", true) == true)

    /** Text of the fast-scroll bubble for the row at [pos]: month, first letter or size, depending on the sort. */
    private fun scrollLabel(pos: Int): String {
        val month = SimpleDateFormat("MMM yyyy", Locale.getDefault())
        val row = rows.getOrNull(pos) ?: return ""
        val item = when (row) { is MediaItem -> row; is String -> rows.drop(pos).firstOrNull { it is MediaItem } as? MediaItem; else -> null }
        return when {
            row is Bucket -> row.name.take(1).uppercase()
            item == null -> ""
            effectiveSort().first == 1 -> item.name.take(1).uppercase()
            effectiveSort().first == 2 -> android.text.format.Formatter.formatShortFileSize(this, item.size)
            else -> month.format(Date(item.dateMs))
        }
    }

    /** Drag-select: while the finger slides over photos after a long-press, everything it passes is selected. */
    private fun dragSelect(rv: RecyclerView, e: MotionEvent) {
        if (e.y < dp(72)) rv.scrollBy(0, -dp(14)) else if (e.y > rv.height - dp(72)) rv.scrollBy(0, dp(14))   // edge = auto-scroll
        val child = rv.findChildViewUnder(e.x, e.y) ?: return
        val pos = rv.getChildAdapterPosition(child)
        if (pos < 0) return
        val from = if (lastDragPos < 0) pos else lastDragPos
        var changed = false
        for (p in minOf(from, pos)..maxOf(from, pos)) {
            val r = rows.getOrNull(p)
            if (r is MediaItem && selected.add(r.key)) changed = true
        }
        lastDragPos = pos
        if (changed) { refreshChrome(); adapter.notifyItemRangeChanged(minOf(from, pos), Math.abs(from - pos) + 1) }
    }

    /** Builds the list shown in the grid from tab, folder, search and sort. */
    private fun buildRows() {
        val q = query.lowercase()
        fun matches(i: MediaItem) = q.isEmpty() || i.name.lowercase().contains(q) || i.bucketName.lowercase().contains(q)
        val folder = openBucket
        val out = ArrayList<Any>()
        if (folder == null && tab == 1) {
            val b = Sorter.buckets(MediaRepository.buckets(all, prefs.customFolders), prefs.albumSortBy, prefs.albumSortAsc)
                .filter { q.isEmpty() || it.name.lowercase().contains(q) }
            val pins = prefs.pinnedFolders
            // pinned folders first (an option), the order inside each part stays as sorted
            out.addAll(if (prefs.pinnedFirst && pins.isNotEmpty()) b.filter { pins.contains(folderKey(it)) } + b.filter { !pins.contains(folderKey(it)) } else b)
        } else {
            var items = all.filter { matches(it) }
            if (folder != null) items = items.filter { it.dir == folder.dir && (folder.dir != null || it.bucketId == folder.id) }
            if (folder == null && tab == 2) items = items.filter { Favs.isFav(this, it) }
            items = when (filter) {                                       // quick filter chips
                1 -> items.filter { !it.isVideo }
                2 -> items.filter { it.isVideo }
                3 -> items.filter { isScreenshot(it) }
                4 -> items.filter { Favs.isFav(this, it) }
                else -> items
            }
            val (by, asc) = effectiveSort()
            val sorted = Sorter.items(items, by, asc)
            var last = ""
            for (i in sorted) {
                if (by == 0) {                       // date headers only when sorting by date
                    val label = dayLabel(i.dateMs)
                    if (label != last) { out.add(label); last = label }
                }
                out.add(i)
            }
        }
        rows = out
    }

    private fun refresh() {
        if (openBucket != null && all.none { it.dir == openBucket!!.dir && it.dir != null } && openBucket!!.count > 0) openBucket = null
        selected.retainAll(all.map { it.key }.toSet())
        buildRows()
        refreshChrome()
        adapter.notifyDataSetChanged()
        if (Perms.hasRead(this)) {
            emptyBox.visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
            emptyText.text = when { query.isNotEmpty() -> "Nothing found"; filter != 0 -> "Nothing matches this filter"; tab == 2 && openBucket == null -> "No favourites yet.\nOpen a photo and tap the heart."; else -> "No photos or videos found" }
            emptyButton.visibility = View.GONE
        }
    }

    private fun onItemsDeleted(gone: List<MediaItem>) {
        val keys = gone.map { it.key }.toSet()
        all = all.filter { !keys.contains(it.key) }
        selected.clear()
        refresh()
    }

    // ---------------- copy / move / folders ----------------

    private fun chooseFolder(move: Boolean) {
        val items = selectedItems()
        if (!Perms.hasDirectAccess(this)) { toast("Allow \"All files access\" in Settings to copy or move."); return }
        Dialogs.pickFolder(this, MediaRepository.buckets(all, prefs.customFolders), if (move) "Move to" else "Copy to") { dir ->
            val busy = showBusy(if (move) "Moving\u2026" else "Copying\u2026")
            Thread {
                val n = FileOps.transfer(applicationContext, items, dir, move)
                runOnUiThread {
                    busy.dismiss()
                    toast("${if (move) "Moved" else "Copied"} $n of ${items.size} item(s) to ${dir.name}")
                    selected.clear(); loadMedia()
                }
            }.start()
        }
    }

    private fun newFolder() {
        Dialogs.prompt(this, "New folder", "", "Create") { n ->
            val name = n.trim().replace("/", "")
            if (name.isEmpty()) return@prompt
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), name)
            if (!dir.exists() && !dir.mkdirs()) { toast("Could not create the folder."); return@prompt }
            prefs.customFolders = prefs.customFolders + dir.absolutePath
            tab = 1; openBucket = null; refresh()
        }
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

    /** One-time explanation of "All files access" (Android 11+): silent Trash, copy and move need it. */
    private fun maybeExplainAllFiles() {
        if (Build.VERSION.SDK_INT < 30) return
        if (Environment.isExternalStorageManager() || prefs.askedAllFiles) return
        prefs.askedAllFiles = true
        AlertDialog.Builder(this).setTitle("Allow all files access")
            .setMessage("Any Gallery needs \"All files access\" to move deleted items to its Trash without asking each time, and to copy, move and rename files.")
            .setPositiveButton("Allow") { _, _ -> Perms.openAllFilesSettings(this) }
            .setNegativeButton("Not now", null).show()
    }

    // ---------------- sort + settings ----------------

    /**
     * Sort dialog. Inside an open folder the user first picks WHERE the sort applies:
     *  0 = this folder only (kept for that folder), 1 = whole app (also clears every folder's own sort).
     * At the top level (All / Albums / Favourites) only the whole-app sort exists.
     * [scope] is passed again when the user switches it, so the rows show that scope's current values.
     */
    private fun showSort(scope: Int = if (openBucket != null) 0 else 1) {
        val folder = openBucket
        val albums = folder == null && tab == 1          // the list of folders itself has its own sort (default: by name)
        val own = if (folder != null) prefs.folderSort(folderKey(folder)) else null
        val shown = when {
            albums -> Pair(prefs.albumSortBy, prefs.albumSortAsc)
            scope == 0 && folder != null -> own ?: Pair(prefs.sortBy, prefs.sortAsc)
            else -> Pair(prefs.sortBy, prefs.sortAsc)
        }
        var by = shown.first
        var asc = shown.second
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(8), dp(8), dp(8), 0) }
        lateinit var dlg: AlertDialog
        if (folder != null) {
            box.addView(choiceRow("Apply to", listOf("This folder only", "Whole app"), scope) { dlg.dismiss(); showSort(it) })
            box.addView(TextView(this).apply {
                text = if (scope == 0) (if (own != null) "This folder has its own sort." else "This folder follows the app sort until you pick one here.")
                       else "Whole app: all folders, All and Favourites use this sort."
                setTextColor(C.SUB); textSize = 11f; setPadding(dp(16), dp(2), dp(16), dp(4))
            })
        }
        // Saves the choice into the chosen scope.
        fun save() {
            if (albums) { prefs.albumSortBy = by; prefs.albumSortAsc = asc }
            else if (scope == 0 && folder != null) prefs.setFolderSort(folderKey(folder), by, asc)
            else { prefs.sortBy = by; prefs.sortAsc = asc; prefs.clearAllFolderSorts() }
            refresh()
        }
        box.addView(choiceRow("Sort by", Sorter.names, by) { by = it; save() })
        box.addView(choiceRow("Order", listOf("Descending (newest / largest / Z-A)", "Ascending (A-Z)"), if (asc) 1 else 0) { asc = it == 1; save() })
        val b = AlertDialog.Builder(this).setTitle(if (albums) "Sort folders" else "Sort").setView(box).setPositiveButton("Done", null)
        if (scope == 0 && own != null && folder != null) {
            b.setNeutralButton("Use app sort") { _, _ -> prefs.clearFolderSort(folderKey(folder)); refresh() }
        }
        dlg = b.show()
    }

    private fun showSettings() { startActivity(Intent(this, SettingsActivity::class.java)) }

    // ---------------- grid ----------------

    private fun open(item: MediaItem) {
        val list = rows.filterIsInstance<MediaItem>()
        ViewerSession.items = list
        startActivity(Intent(this, ViewerActivity::class.java).putExtra("pos", list.indexOf(item)))
    }

    private fun toggle(item: MediaItem) {
        if (!selected.remove(item.key)) selected.add(item.key)
        refreshChrome(); adapter.notifyDataSetChanged()
    }

    private class Cell(val frame: FrameLayout, val img: ImageView, val label: TextView, val check: ImageView, val heart: ImageView, val header: TextView) : RecyclerView.ViewHolder(frame)

    private inner class CellAdapter : RecyclerView.Adapter<Cell>() {
        override fun getItemCount() = rows.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Cell {
            val ctx = this@MainActivity
            val frame = FrameLayout(ctx)   // spacing is set per row type in onBindViewHolder
            val img = ImageView(ctx).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP; setBackgroundColor(C.BAR)
                clipToOutline = true
                outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(v: View, o: Outline) {
                        // corner size comes from the cell (folders are rounder than photos)
                        o.setRoundRect(0, 0, v.width, v.height, ((v.parent as? View)?.tag as? Float) ?: dpf(8f))
                    }
                }
            }
            val label = TextView(ctx).apply {
                setTextColor(C.TEXT); textSize = 11f; setPadding(dp(7), dp(2), dp(7), dp(2))
                background = android.graphics.drawable.GradientDrawable().apply { setColor(0x99000000.toInt()); cornerRadius = dpf(8f) }
            }
            val check = ImageView(ctx).apply { setImageDrawable(IconDrawable(Ic.CHECK_CIRCLE, C.ACCENT)); setBackgroundColor(0xAA000000.toInt()) }
            val heart = ImageView(ctx).apply { setImageDrawable(IconDrawable(Ic.HEART_FILL, C.DANGER)) }
            val header = TextView(ctx).apply { setTextColor(C.TEXT); textSize = 14f; setPadding(dp(10), dp(14), dp(10), dp(6)) }
            frame.addView(img, FrameLayout.LayoutParams(MATCH, MATCH))
            frame.addView(label, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM or Gravity.START).apply { setMargins(dp(8), 0, 0, dp(8)) })
            frame.addView(heart, FrameLayout.LayoutParams(dp(18), dp(18), Gravity.TOP or Gravity.START).apply { setMargins(dp(5), dp(5), 0, 0) })
            frame.addView(check, FrameLayout.LayoutParams(dp(26), dp(26), Gravity.TOP or Gravity.END).apply { setMargins(0, dp(4), dp(4), 0) })
            frame.addView(header, FrameLayout.LayoutParams(MATCH, WRAP))
            return Cell(frame, img, label, check, heart, header)
        }

        override fun onBindViewHolder(h: Cell, pos: Int) {
            val ctx = this@MainActivity
            val row = rows[pos]
            val size = (if (recycler.width > 0) recycler.width else resources.displayMetrics.widthPixels) / grid.spanCount
            if (row is String) {                                // date header
                h.frame.layoutParams = RecyclerView.LayoutParams(MATCH, WRAP)
                h.frame.setPadding(0, 0, 0, 0)
                h.img.visibility = View.GONE; h.label.visibility = View.GONE; h.check.visibility = View.GONE; h.heart.visibility = View.GONE
                h.header.visibility = View.VISIBLE; h.header.text = row
                h.frame.setOnClickListener(null); h.frame.setOnLongClickListener(null)
                return
            }
            h.frame.layoutParams = RecyclerView.LayoutParams(MATCH, size)
            h.header.visibility = View.GONE; h.img.visibility = View.VISIBLE
            // spacing and corners come from Settings; folders get a bigger gap and rounder corners
            val g = prefs.gridGap.coerceIn(0, 2)
            val gap = dp(if (row is Bucket) intArrayOf(3, 6, 10)[g] else intArrayOf(1, 2, 5)[g])
            h.frame.setPadding(gap, gap, gap, gap)
            val c = prefs.corners.coerceIn(0, 2)
            h.frame.tag = dpf(if (row is Bucket) floatArrayOf(0f, 16f, 24f)[c] else floatArrayOf(0f, 8f, 16f)[c])
            h.img.invalidateOutline()
            when (row) {
                is MediaItem -> {
                    val isSel = selected.contains(row.key)
                    Thumbs.load(h.img, row.key) { ImageIO.thumb(ctx, row, size) }
                    h.label.visibility = if (row.isVideo) View.VISIBLE else View.GONE
                    h.label.text = "\u25B6 " + formatTime(row.durationMs)
                    h.check.visibility = if (isSel) View.VISIBLE else View.GONE
                    h.heart.visibility = if (Favs.isFav(ctx, row)) View.VISIBLE else View.GONE
                    h.img.alpha = if (isSel) 0.55f else 1f
                    h.frame.setOnClickListener { if (selected.isNotEmpty()) toggle(row) else open(row) }
                    h.frame.setOnLongClickListener {
                        toggle(row)
                        dragSelecting = prefs.dragSelect; lastDragPos = h.bindingAdapterPosition      // slide to select more
                        true
                    }
                }
                is Bucket -> {
                    val cover = row.cover
                    if (cover != null) Thumbs.load(h.img, cover.key) { ImageIO.thumb(ctx, cover, size) }
                    else { h.img.tag = null; h.img.setImageDrawable(IconDrawable(Ic.FOLDER, C.SUB)); h.img.scaleType = ImageView.ScaleType.CENTER }
                    if (cover != null) h.img.scaleType = ImageView.ScaleType.CENTER_CROP
                    h.label.visibility = View.VISIBLE
                    h.label.text = (if (prefs.pinnedFolders.contains(folderKey(row))) "\u2605 " else "") + "${row.name}  \u00B7  ${row.count}"
                    h.check.visibility = View.GONE; h.heart.visibility = View.GONE
                    h.img.alpha = 1f
                    h.frame.setOnClickListener { openBucket = row; refresh() }
                    h.frame.setOnLongClickListener {                  // long-press a folder: pin / unpin
                        val pins = prefs.pinnedFolders.toMutableSet()
                        val k = folderKey(row)
                        if (!pins.remove(k)) pins.add(k)
                        prefs.pinnedFolders = pins
                        toast(if (pins.contains(k)) "Pinned to the top." else "Unpinned.")
                        refresh()
                        true
                    }
                }
            }
        }
    }
}
