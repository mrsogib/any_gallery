package com.anygallery

import android.graphics.Bitmap
import android.graphics.Matrix
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Photo editor. Tools (bottom tabs):
 *  - Tune    : brightness, contrast, saturation, warmth, vignette (live, lossless until Save)
 *  - Filters : one-tap looks
 *  - Crop    : FREE 4-corner crop + Width % / Height % to fix a stretched result (owner rule)
 *  - Rotate  : rotate left/right, flip horizontal/vertical
 * Save always writes a NEW copy into Pictures/AnyGallery (the original is never changed).
 *
 * Memory design (important for old phones):
 *  - `working` = the full-quality picture (longest side limited to MAX_EDIT_SIDE).
 *  - `previewBmp` = a smaller copy (PREVIEW_SIDE) shown on screen, so big photos do not crash
 *    the graphics system. Edits are applied to the preview live and to `working` at Save.
 *  - Crop/Rotate change `working` itself; the last 2 states are kept for Undo.
 */
class EditorActivity : AppCompatActivity() {

    private enum class Tool { TUNE, FILTERS, CROP, ROTATE }

    companion object {
        const val MAX_EDIT_SIDE = 4096   // largest edited picture side in pixels (lower = safer on old phones)
        const val PREVIEW_SIDE = 1600
        const val UNDO_DEPTH = 2
    }

    private lateinit var uri: Uri
    private var mime = "image/jpeg"
    private lateinit var canvas: EditorCanvas
    private lateinit var panel: FrameLayout
    private lateinit var tabs: LinearLayout

    private var working: Bitmap? = null
    private var previewBmp: Bitmap? = null
    private val undo = ArrayList<Bitmap>()
    private val adj = Adjust()
    private var tool = Tool.TUNE
    private var wPct = 100
    private var hPct = 100
    private var cropPreview: ImageView? = null
    private var cropInfo: TextView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        uri = Uri.parse(intent.getStringExtra("uri") ?: run { finish(); return })
        mime = intent.getStringExtra("mime") ?: "image/jpeg"

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(C.BG) }
        applyInsets(root)

        val top = TopBar(this, "Edit") { confirmExit() }
        top.setActions("Undo" to { undoLast() }, "Save" to { save() })
        root.addView(top, LinearLayout.LayoutParams(MATCH, WRAP))

        canvas = EditorCanvas(this).also {
            it.adjust = adj
            it.onQuadChanged = { updateCropInfo() }
        }
        root.addView(canvas, LinearLayout.LayoutParams(MATCH, 0, 1f))

        tabs = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        root.addView(tabs, LinearLayout.LayoutParams(MATCH, WRAP))

        panel = FrameLayout(this).apply { setBackgroundColor(C.BAR) }
        root.addView(panel, LinearLayout.LayoutParams(MATCH, dp(220)))

        setContentView(root)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { confirmExit() }
        })
        showTool(Tool.TUNE)

        Thread {
            val bmp = try { ImageIO.decodeForEdit(applicationContext, uri, MAX_EDIT_SIDE) } catch (t: Throwable) { null }
            runOnUiThread {
                if (bmp == null) { toast("Could not open this image."); finish() } else setWorking(bmp)
            }
        }.start()
    }

    // ---------------- picture state ----------------

    private fun setWorking(b: Bitmap) {
        working = b
        val longest = max(b.width, b.height)
        previewBmp = if (longest > PREVIEW_SIDE) {
            val k = PREVIEW_SIDE.toFloat() / longest
            Bitmap.createScaledBitmap(b, max(1, (b.width * k).roundToInt()), max(1, (b.height * k).roundToInt()), true)
        } else b
        canvas.setBitmap(previewBmp!!)
        updateCropInfo()
    }

    /** Make [b] the new picture, keeping the old one for Undo. */
    private fun commit(b: Bitmap) {
        working?.let { undo.add(it) }
        while (undo.size > UNDO_DEPTH) undo.removeAt(0)
        setWorking(b)
    }

    private fun undoLast() {
        if (undo.isEmpty()) { toast("Nothing to undo (Undo covers crop, rotate and flip)."); return }
        setWorking(undo.removeAt(undo.size - 1))
    }

    private fun confirmExit() {
        if (undo.isNotEmpty() || !adj.isDefault()) {
            AlertDialog.Builder(this)
                .setMessage("Discard your edits?")
                .setPositiveButton("Discard") { _, _ -> finish() }
                .setNegativeButton("Keep editing", null)
                .show()
        } else finish()
    }

    // ---------------- tools / tabs ----------------

    private fun showTool(t: Tool) {
        tool = t
        tabs.removeAllViews()
        for (x in Tool.values()) {
            val label = x.name.substring(0, 1) + x.name.substring(1).lowercase()
            tabs.addView(chip(label, x == t) { showTool(x) }, LinearLayout.LayoutParams(0, WRAP, 1f))
        }
        canvas.cropMode = (t == Tool.CROP)
        panel.removeAllViews()
        panel.addView(
            when (t) {
                Tool.TUNE -> tunePanel()
                Tool.FILTERS -> filtersPanel()
                Tool.CROP -> cropPanel()
                Tool.ROTATE -> rotatePanel()
            }
        )
        canvas.invalidate()
        if (t == Tool.CROP) updateCropInfo()
    }

    /** A labelled slider. [onChange] gets the value in min..max. */
    private fun slider(label: String, min: Int, max: Int, value: Int, onChange: (Int) -> Unit): View {
        val row = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(4), dp(16), dp(4)) }
        val head = TextView(this).apply { text = "$label  $value"; setTextColor(C.SUB); textSize = 12f }
        val bar = SeekBar(this)
        bar.max = max - min
        bar.progress = value - min
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                head.text = "$label  ${p + min}"
                if (fromUser) onChange(p + min)
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        row.addView(head)
        row.addView(bar)
        return row
    }

    // ----- Tune -----

    private fun tunePanel(): View {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(slider("Brightness", -100, 100, adj.brightness) { adj.brightness = it; canvas.invalidate() })
        col.addView(slider("Contrast", -100, 100, adj.contrast) { adj.contrast = it; canvas.invalidate() })
        col.addView(slider("Saturation", -100, 100, adj.saturation) { adj.saturation = it; canvas.invalidate() })
        col.addView(slider("Warmth", -100, 100, adj.warmth) { adj.warmth = it; canvas.invalidate() })
        col.addView(slider("Vignette", 0, 100, adj.vignette) { adj.vignette = it; canvas.invalidate() })
        col.addView(chip("Reset sliders", false) { adj.reset(); canvas.invalidate(); showTool(Tool.TUNE) })
        return ScrollView(this).apply { addView(col) }
    }

    // ----- Filters -----

    private fun filtersPanel(): View {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(8), dp(8), dp(8), dp(8)) }
        Filters.names.forEachIndexed { i, name ->
            val c = chip(name, adj.filter == i) { adj.filter = i; canvas.invalidate(); showTool(Tool.FILTERS) }
            row.addView(c, LinearLayout.LayoutParams(WRAP, WRAP).apply { setMargins(dp(4), dp(60), dp(4), 0) })
        }
        return HorizontalScrollView(this).apply { addView(row) }
    }

    // ----- Rotate / flip -----

    private fun rotatePanel(): View {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(16), dp(16), dp(16)) }
        fun row(a: Pair<String, (Matrix) -> Unit>, b: Pair<String, (Matrix) -> Unit>) {
            val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (x in listOf(a, b)) {
                r.addView(chip(x.first, false) { transform(x.second) },
                    LinearLayout.LayoutParams(0, WRAP, 1f).apply { setMargins(dp(4), dp(6), dp(4), dp(6)) })
            }
            col.addView(r)
        }
        row("Rotate left" to { m -> m.postRotate(-90f); Unit }, "Rotate right" to { m -> m.postRotate(90f); Unit })
        row("Flip horizontal" to { m -> m.postScale(-1f, 1f); Unit }, "Flip vertical" to { m -> m.postScale(1f, -1f); Unit })
        return col
    }

    private fun transform(build: (Matrix) -> Unit) {
        val src = working ?: return
        try {
            val m = Matrix().also(build)
            commit(Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true))
        } catch (t: Throwable) {
            toast("Not enough memory for this action.")
        }
    }

    // ----- Crop -----

    private fun cropPanel(): View {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(8), dp(6), dp(8), 0) }

        // Small preview of what the crop will produce (so a "weird rectangle" is visible at once).
        val pv = ImageView(this).apply { setBackgroundColor(C.BG); scaleType = ImageView.ScaleType.FIT_CENTER }
        cropPreview = pv
        top.addView(pv, LinearLayout.LayoutParams(dp(96), dp(96)))

        val right = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val info = TextView(this).apply { setTextColor(C.TEXT); textSize = 12f; setPadding(dp(16), 0, 0, 0) }
        cropInfo = info
        right.addView(info)
        right.addView(slider("Width %  (reduce)", 20, 100, wPct) { wPct = it; updateCropInfo() })
        right.addView(slider("Height %  (reduce)", 20, 100, hPct) { hPct = it; updateCropInfo() })
        top.addView(right, LinearLayout.LayoutParams(0, WRAP, 1f))
        root.addView(top)

        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(8), dp(6), dp(8), dp(6)) }
        buttons.addView(chip("Reset shape", false) { wPct = 100; hPct = 100; canvas.resetQuad(); showTool(Tool.CROP) },
            LinearLayout.LayoutParams(0, WRAP, 1f).apply { setMargins(dp(4), 0, dp(4), 0) })
        buttons.addView(chip("Apply crop", true) { applyCrop() },
            LinearLayout.LayoutParams(0, WRAP, 1f).apply { setMargins(dp(4), 0, dp(4), 0) })
        root.addView(buttons)
        return ScrollView(this).apply { addView(root) }
    }

    /** Refreshes the "Output: W x H px" label and the little preview. */
    private fun updateCropInfo() {
        val prev = previewBmp ?: return
        val full = working ?: return
        val info = cropInfo ?: return
        val pv = cropPreview ?: return
        if (tool != Tool.CROP) return
        try {
            val q = canvas.quadPx(prev.width, prev.height)
            val (w, h) = QuadWarp.size(q, wPct, hPct)
            val s = full.width.toFloat() / prev.width
            info.text = "Output: ${(w * s).roundToInt()} \u00D7 ${(h * s).roundToInt()} px"
            val k = 160f / max(w, h)
            pv.setImageBitmap(QuadWarp.warp(prev, q, max(1, (w * k).roundToInt()), max(1, (h * k).roundToInt())))
        } catch (t: Throwable) { /* ignore: preview only */ }
    }

    /** Cuts the crop shape out of the full-quality picture (background thread). */
    private fun applyCrop() {
        val src = working ?: return
        val q = canvas.quadPx(src.width, src.height)
        val wp = wPct
        val hp = hPct
        val busy = showBusy("Cropping\u2026")
        Thread {
            try {
                var (w, h) = QuadWarp.size(q, wp, hp)
                val k = min(1f, MAX_EDIT_SIDE / max(w, h))
                w *= k; h *= k
                val out = QuadWarp.warp(src, q, max(1, w.roundToInt()), max(1, h.roundToInt()))
                runOnUiThread { busy.dismiss(); commit(out); wPct = 100; hPct = 100; showTool(Tool.CROP) }
            } catch (t: Throwable) {
                runOnUiThread { busy.dismiss(); toast("Crop failed: ${t.message}") }
            }
        }.start()
    }

    // ---------------- save ----------------

    private fun save() {
        val src = working ?: return
        val png = mime == "image/png"
        val busy = showBusy("Saving\u2026")
        Thread {
            try {
                val out = Renderer.apply(src, adj)
                val name = "AnyGallery_${stamp()}.${if (png) "png" else "jpg"}"
                MediaSaver.save(applicationContext, false, name, if (png) "image/png" else "image/jpeg") { os ->
                    out.compress(if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 95, os)
                }
                runOnUiThread { busy.dismiss(); toast("Saved a copy in Pictures/AnyGallery"); finish() }
            } catch (t: Throwable) {
                runOnUiThread { busy.dismiss(); toast("Could not save: ${t.message}") }
            }
        }.start()
    }
}
