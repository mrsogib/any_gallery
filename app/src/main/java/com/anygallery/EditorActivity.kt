package com.anygallery

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors
import kotlin.math.max

/**
 * Photo editor screen. It only manages the picture, undo/redo, the tool strip and saving.
 * Every tool lives in its own Tool class (see ToolBase.kt, ToolList.kt, SpecialTools.kt, Fx.kt).
 *
 * How a tool works:  change controls -> live preview on a small copy (PREVIEW_SIDE) ->
 * tick (Apply) runs the same effect on the full picture and adds an Undo step; X cancels.
 *
 * Memory design (old phones):
 *  - `working` = full-quality picture, longest side limited to MAX_EDIT_SIDE.
 *  - `previewBmp` = small copy shown on screen (big textures can crash old GPUs).
 *  - Undo/Redo steps are kept on disk (History.kt), not in RAM.
 * Save writes a NEW copy by default; "Replace original" is a separate, confirmed choice.
 */
class EditorActivity : AppCompatActivity(), EditorHost {

    companion object {
        const val MAX_EDIT_SIDE = 3072   // lower = safer on old phones, higher = sharper results
        const val PREVIEW_SIDE = 1600
    }

    override val activity: AppCompatActivity get() = this
    override val canvas: EditorCanvas by lazy { EditorCanvas(this) }

    private lateinit var uri: Uri
    private var mime = "image/jpeg"
    private var path: String? = null
    private val groups = Tools.groups()          // sections of the tool strip: Adjust, Crop, Filters, Doodle, Effects
    private val tools = groups.flatMap { it.tools }
    private val opts by lazy { Prefs(this) }          // Settings > Editor options
    /** Tools tucked under "More" when that option is on. */
    private val rareTools = setOf("Grunge", "HDR scape", "Tonal contrast", "Frames", "Face", "Double exposure")
    private var moreOpen = false
    private var stripGroup = 0
    private lateinit var stripScroll: HorizontalScrollView
    private lateinit var groupScroll: HorizontalScrollView
    private val lastInGroup = HashMap<Int, Tool>()   // remembers the last tool used in each section
    private lateinit var current: Tool
    private var working: Bitmap? = null
    private var previewBmp: Bitmap? = null
    private lateinit var history: History
    private val exec = Executors.newSingleThreadExecutor()
    @Volatile private var version = 0

    private lateinit var topBar: TopBar
    private lateinit var undoIcon: ImageView
    private lateinit var redoIcon: ImageView
    private lateinit var panelBox: FrameLayout
    private lateinit var toolTitle: TextView
    private lateinit var strip: LinearLayout        // tools of the open section
    private lateinit var groupStrip: LinearLayout   // the sections themselves

    private var pickCb: ((Bitmap?) -> Unit)? = null
    private val picker = registerForActivityResult(ActivityResultContracts.GetContent()) { u ->
        val cb = pickCb
        pickCb = null
        if (u == null) cb?.invoke(null) else Thread {
            val b = try { ImageIO.decodeForEdit(applicationContext, u, 2048) } catch (t: Throwable) { null }
            runOnUiThread { cb?.invoke(b) }
        }.start()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        uri = Uri.parse(intent.getStringExtra("uri") ?: run { finish(); return })
        mime = intent.getStringExtra("mime") ?: "image/jpeg"
        path = intent.getStringExtra("path")
        history = History(File(cacheDir, "undo"))
        current = tools[0]

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(C.BG) }
        applyInsets(root)

        topBar = TopBar(this, "Edit") { confirmExit() }
        undoIcon = topBar.addIcon(Ic.UNDO, "Undo") { undoStep() }
        redoIcon = topBar.addIcon(Ic.REDO, "Redo") { redoStep() }
        val eye = topBar.addIcon(Ic.EYE, "Hold to compare with the original")
        eye.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { canvas.showOriginal = true; true }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { canvas.showOriginal = false; true }
                else -> false
            }
        }
        topBar.addIcon(Ic.CHECK, "Save", C.ACCENT) { saveDialog() }
        root.addView(topBar, LinearLayout.LayoutParams(MATCH, WRAP))

        root.addView(canvas, LinearLayout.LayoutParams(MATCH, 0, 1f))

        // tool title with Cancel (X) and Apply (tick)
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setBackgroundColor(C.BAR) }
        row.addView(iconView(Ic.CLOSE, C.TEXT, 22, "Cancel tool") { cancelTool() })
        toolTitle = TextView(this).apply { setTextColor(C.TEXT); textSize = 15f; gravity = Gravity.CENTER }
        row.addView(toolTitle, LinearLayout.LayoutParams(0, WRAP, 1f))
        row.addView(iconView(Ic.CHECK, C.ACCENT, 22, "Apply tool") { current.apply(this) })
        root.addView(row, LinearLayout.LayoutParams(MATCH, WRAP))

        panelBox = FrameLayout(this).apply { setBackgroundColor(C.BAR) }
        root.addView(panelBox, LinearLayout.LayoutParams(MATCH, dp(intArrayOf(180, 230, 290)[opts.panelHeight.coerceIn(0, 2)])))   // Settings > Tool panel height

        // two rows: sections on top (big), the tools of the open section below
        strip = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        groupStrip = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        stripScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; setBackgroundColor(C.BG); addView(strip) }
        groupScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; setBackgroundColor(C.BAR); addView(groupStrip) }
        root.addView(stripScroll, LinearLayout.LayoutParams(MATCH, WRAP))
        root.addView(groupScroll, LinearLayout.LayoutParams(MATCH, WRAP))
        // Settings > Hide tool rows while dragging a slider: the picture gets the room while you drag
        SliderTouch.listener = if (opts.hideRowsOnDrag) ({ down: Boolean ->
            val v = if (down) View.GONE else View.VISIBLE
            stripScroll.visibility = v; groupScroll.visibility = v
        }) else null

        setContentView(root)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { confirmExit() }
        })
        selectTool(tools[0])
        refreshHistoryIcons()

        Thread {
            val bmp = try { ImageIO.decodeForEdit(applicationContext, uri, MAX_EDIT_SIDE) } catch (t: Throwable) { null }
            runOnUiThread { if (isDestroyed) return@runOnUiThread   // user already left: avoids a crash
                if (bmp == null) { toast("Could not open this image."); finish() } else setWorking(bmp) }
        }.start()
    }

    override fun onDestroy() {
        super.onDestroy()
        SliderTouch.listener = null
        exec.shutdownNow()
        if (::history.isInitialized) history.clear()
    }

    // ---------------- EditorHost ----------------

    override fun working(): Bitmap? = working
    override fun previewBase(): Bitmap? = previewBmp

    override fun requestPreview() {
        val base = previewBmp ?: return
        val t = current
        val v = ++version
        exec.execute {
            if (v != version) return@execute
            val out = try { t.render(base) } catch (e: Throwable) { null }
            runOnUiThread { if (v == version) { canvas.fx = if (t.isCrop) null else out; canvas.invalidate() } }
        }
    }

    override fun commit(b: Bitmap) {
        working?.let { try { history.push(it) } catch (e: Exception) { toast("Could not store Undo step.") } }
        setWorking(b)
        refreshHistoryIcons()
    }

    override fun applyRender() {
        val src = working ?: return
        val t = current
        val busy = showBusy("Applying\u2026")
        Thread {
            try {
                val out = t.render(src)
                runOnUiThread {
                    busy.dismiss()
                    if (out != null) commit(out)
                    t.reset(); canvas.fx = null
                    rebuildPanel(); requestPreview()
                }
            } catch (e: Throwable) {
                runOnUiThread { busy.dismiss(); toast("Could not apply: ${e.message}") }
            }
        }.start()
    }

    override fun rebuildPanel() {
        panelBox.removeAllViews()
        panelBox.addView(current.panel(this))
        toolTitle.text = current.name
    }

    override fun pickImage(cb: (Bitmap?) -> Unit) { pickCb = cb; picker.launch("image/*") }

    override fun askText(initial: String, cb: (String) -> Unit) { Dialogs.prompt(this, "Text", initial, "OK", cb) }

    // ---------------- picture + tools ----------------

    private fun setWorking(b: Bitmap) {
        working = b
        val longest = max(b.width, b.height)
        previewBmp = if (longest > PREVIEW_SIDE) {
            val k = PREVIEW_SIDE.toFloat() / longest
            Bitmap.createScaledBitmap(b, max(1, (b.width * k).toInt()), max(1, (b.height * k).toInt()), true)
        } else b
        canvas.fx = null
        canvas.setBitmap(previewBmp!!)
        current.onEnter(this)
        rebuildPanel()
        requestPreview()
    }

    private fun selectTool(t: Tool) {
        if (::current.isInitialized) current.reset()
        current = t
        canvas.fx = null
        canvas.cropMode = t.isCrop
        canvas.toolTouch = { e, d -> t.touch(e, d, this) }
        canvas.toolOverlay = { c: Canvas, d: RectF -> t.overlay(c, d) }
        t.onEnter(this)
        rebuildPanel()
        // section row + tool row
        val gi = groups.indexOfFirst { it.tools.contains(t) }
        if (gi != stripGroup) moreOpen = false
        stripGroup = gi
        if (opts.moreChip && rareTools.contains(t.name)) moreOpen = true     // a rare tool in use must stay visible
        lastInGroup[gi] = t
        buildStrips(t)
        requestPreview()
    }

    /** Draws the section row and the tool row (rare tools hidden behind "More" when that option is on). */
    private fun buildStrips(t: Tool) {
        val gi = stripGroup
        groupStrip.removeAllViews()
        groups.forEachIndexed { i, g ->
            val tab = chip(g.name, i == gi) { if (i != gi) selectTool(lastInGroup[i] ?: g.tools[0]) }
            tab.textSize = 15f
            tab.setBackgroundColor(if (i == gi) C.ACCENT else C.BAR)
            groupStrip.addView(tab, LinearLayout.LayoutParams(WRAP, WRAP).apply { setMargins(dp(3), dp(6), dp(3), dp(6)) })
        }
        strip.removeAllViews()
        val inGroup = groups[gi].tools
        val rare = if (opts.moreChip) inGroup.filter { rareTools.contains(it.name) } else emptyList()
        for (x in inGroup) {
            if (rare.contains(x) && !moreOpen) continue
            val tab = chip(x.name, x === t) { selectTool(x) }
            if (x !== t) tab.setBackgroundColor(C.BG)
            strip.addView(tab, LinearLayout.LayoutParams(WRAP, WRAP).apply { setMargins(dp(3), dp(6), dp(3), dp(6)) })
        }
        if (rare.isNotEmpty()) {
            val more = chip(if (moreOpen) "Less" else "More", false) { moreOpen = !moreOpen; buildStrips(current) }
            more.setBackgroundColor(C.BG)
            strip.addView(more, LinearLayout.LayoutParams(WRAP, WRAP).apply { setMargins(dp(3), dp(6), dp(3), dp(6)) })
        }
    }

    private fun cancelTool() {
        current.reset()
        canvas.fx = null
        canvas.setRatio(null)
        current.onEnter(this)
        rebuildPanel()
        requestPreview()
    }

    private fun undoStep() {
        val cur = working ?: return
        val prev = try { history.undo(cur) } catch (e: Exception) { null }
        if (prev == null) { toast("Nothing to undo."); return }
        setWorking(prev); refreshHistoryIcons()
    }

    private fun redoStep() {
        val cur = working ?: return
        val next = try { history.redo(cur) } catch (e: Exception) { null }
        if (next == null) { toast("Nothing to redo."); return }
        setWorking(next); refreshHistoryIcons()
    }

    private fun refreshHistoryIcons() {
        undoIcon.alpha = if (history.canUndo) 1f else 0.35f
        redoIcon.alpha = if (history.canRedo) 1f else 0.35f
    }

    private fun confirmExit() {
        if (history.canUndo) {
            AlertDialog.Builder(this).setMessage("Discard your edits?")
                .setPositiveButton("Discard") { _, _ -> finish() }
                .setNegativeButton("Keep editing", null).show()
        } else finish()
    }

    // ---------------- save ----------------

    private fun saveDialog() {
        AlertDialog.Builder(this).setTitle("Save")
            .setItems(arrayOf("Save a copy", "Replace original", "Export as PNG")) { _, which ->
                when (which) {
                    0 -> doSave(replace = false, forcePng = false)
                    1 -> AlertDialog.Builder(this).setMessage("Replace the original photo with this edit? The original cannot be recovered.")
                        .setPositiveButton("Replace") { _, _ -> doSave(replace = true, forcePng = false) }
                        .setNegativeButton("Cancel", null).show()
                    else -> doSave(replace = false, forcePng = true)
                }
            }.show()
    }

    private fun doSave(replace: Boolean, forcePng: Boolean) {
        val src = working ?: return
        val png = forcePng || mime == "image/png"
        if (replace && mime != "image/jpeg" && mime != "image/png") {
            toast("Replace works for JPEG and PNG only. Use Save a copy.")
            return
        }
        val busy = showBusy("Saving\u2026")
        Thread {
            try {
                val fmt = if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
                // What: fails loudly if the picture cannot be encoded. Why: it was reported as saved.
                fun encode(os: java.io.OutputStream) { if (!src.compress(fmt, 95, os)) throw java.io.IOException("Could not write the picture") }
                if (replace) {
                    // What: the original survives a failed save. How: write a temporary file first,
                    // then swap it in. Why: writing straight over the photo destroyed it on errors.
                    val p = path
                    val direct = p != null && File(p).canWrite() && File(p).parentFile?.canWrite() == true
                    val tmp = if (direct) File(File(p!!).parentFile, ".ag_save.tmp") else File(cacheDir, "save.tmp")
                    try {
                        FileOutputStream(tmp).use { encode(it) }
                        if (!direct || !tmp.renameTo(File(p!!))) {
                            val os = contentResolver.openOutputStream(uri, "wt") ?: throw java.io.IOException("Cannot write the original")
                            os.use { o -> tmp.inputStream().use { it.copyTo(o) } }
                        }
                    } finally { tmp.delete() }
                    if (p != null) MediaScannerConnection.scanFile(applicationContext, arrayOf(p), null, null)
                    Thumbs.clear()
                } else {
                    val name = "AnyGallery_${stamp()}.${if (png) "png" else "jpg"}"
                    MediaSaver.save(applicationContext, false, name, if (png) "image/png" else "image/jpeg") { os -> encode(os) }
                }
                runOnUiThread { busy.dismiss(); toast(if (replace) "Original replaced." else "Saved in Pictures/AnyGallery"); finish() }
            } catch (t: Throwable) {
                runOnUiThread { busy.dismiss(); toast("Could not save: ${t.message}") }
            }
        }.start()
    }
}
