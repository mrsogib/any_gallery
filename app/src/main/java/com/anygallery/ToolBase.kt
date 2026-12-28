package com.anygallery

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

/*
 * ToolBase.kt - the small "plug-in" system of the editor.
 * Every editor tool (Tune, Curves, Crop, ...) is a Tool. The editor screen only knows this interface,
 * so a future developer adds a tool by writing one class and adding it to Tools.all().
 */

/** What a tool may ask from the editor screen. */
interface EditorHost {
    val activity: AppCompatActivity
    val canvas: EditorCanvas
    /** Re-draw the live preview (runs the tool's render on the small preview picture). */
    fun requestPreview()
    /** Make [b] the new picture (adds an Undo step). */
    fun commit(b: Bitmap)
    fun working(): Bitmap?
    fun previewBase(): Bitmap?
    /** Run the current tool's render on the FULL picture and commit it (the Apply button). */
    fun applyRender()
    /** Rebuild the tool's control panel. */
    fun rebuildPanel()
    /** Let the user pick a second photo (Double Exposure). Result is null if cancelled. */
    fun pickImage(cb: (Bitmap?) -> Unit)
    /** Ask for a text (Text tool). */
    fun askText(initial: String, cb: (String) -> Unit)
}

abstract class Tool(val name: String) {
    /** Controls shown under the picture. */
    open fun panel(host: EditorHost): View = View(host.activity)
    /** The effect. Returns a new picture, or null for "no change". Must work at ANY picture size. */
    open fun render(src: Bitmap): Bitmap? = null
    /** Called when the tool is opened (set up canvas modes etc.). */
    open fun onEnter(host: EditorHost) {}
    /** Back to default values (called when leaving the tool or after Apply). */
    open fun reset() {}
    /** Extra drawing on top of the picture (markers, brush mask...). */
    open fun overlay(c: Canvas, dest: RectF) {}
    /** Finger input on the picture. Return true if used. */
    open fun touch(e: MotionEvent, dest: RectF, host: EditorHost): Boolean = false
    /** The Apply button. Default = run render on the full picture. */
    open fun apply(host: EditorHost) { host.applyRender() }
    /** True only for the free-crop tool (editor draws the 4-corner shape). */
    open val isCrop: Boolean get() = false
}

class Slider(val label: String, val min: Int, val max: Int, val def: Int)
class Group(val label: String, val options: List<String>, val def: Int = 0)

/**
 * A tool described by data: some sliders, some choice rows and one effect function.
 * Most Snapseed tools are of this kind. [usesPoint] = the user can tap the picture to move a centre point.
 */
open class SimpleTool(
    name: String,
    val sliders: List<Slider>,
    val groups: List<Group> = emptyList(),
    val usesPoint: Boolean = false,
    val intensity: Boolean = false,
    val fx: (Bitmap, SimpleTool) -> Bitmap?
) : Tool(name) {

    val vals = IntArray(sliders.size) { sliders[it].def }
    val sel = IntArray(groups.size) { groups[it].def }
    var px = 0.5f
    var py = 0.5f
    var amount = 100          // the Intensity slider (0..100)
    private var activeSlider = 0   // "One slider at a time" option: which slider is shown

    fun v(i: Int) = vals[i]
    fun c(i: Int) = sel[i]

    override fun reset() {
        sliders.forEachIndexed { i, s -> vals[i] = s.def }
        groups.forEachIndexed { i, g -> sel[i] = g.def }
        px = 0.5f; py = 0.5f; amount = 100
        activeSlider = 0
    }

    /** Runs the effect; with Intensity < 100 the result is mixed back with the original. */
    override fun render(src: Bitmap): Bitmap? {
        val out = fx(src, this) ?: return null
        return if (intensity && amount < 100 && out.width == src.width && out.height == src.height)
            Fx.blend(src, out, amount / 100f) else out
    }

    override fun panel(host: EditorHost): View {
        val ctx = host.activity
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        if (usesPoint) col.addView(TextView(ctx).apply {
            text = "Tap or drag on the picture to move the centre."
            setTextColor(C.SUB); textSize = 11f; setPadding(ctx.dp(16), ctx.dp(4), 0, 0)
        })
        if (intensity) col.addView(ctx.slider("Intensity", 0, 100, amount) { amount = it; host.requestPreview() })
        groups.forEachIndexed { gi, g ->
            col.addView(ctx.choiceRow(g.label, g.options, sel[gi]) { sel[gi] = it; host.requestPreview() })
        }
        if (Prefs(ctx).oneSlider && sliders.size > 1) {
            // Settings > Editor > One slider at a time: a row of names, and only the chosen slider below it
            val names = ArrayList<TextView>()
            val holder = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            fun nameOf(i: Int) = if (vals[i] != sliders[i].def) "${sliders[i].label} ${vals[i]}" else sliders[i].label
            fun show(i: Int) {
                activeSlider = i.coerceIn(0, sliders.size - 1)
                names.forEachIndexed { j, c ->
                    c.setBackgroundColor(if (j == activeSlider) C.ACCENT else C.BG)
                    c.setTextColor(if (j == activeSlider) C.ON_ACCENT else C.TEXT)
                }
                holder.removeAllViews()
                val idx = activeSlider
                holder.addView(ctx.slider(sliders[idx].label, sliders[idx].min, sliders[idx].max, vals[idx]) {
                    vals[idx] = it; host.requestPreview(); names[idx].text = nameOf(idx)
                })
            }
            val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            sliders.forEachIndexed { i, _ ->
                val c = ctx.chip(nameOf(i), false) { show(i) }
                names.add(c)
                row.addView(c, LinearLayout.LayoutParams(WRAP, WRAP).apply { setMargins(ctx.dp(11), ctx.dp(4), 0, ctx.dp(4)) })
            }
            col.addView(android.widget.HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; addView(row) })
            col.addView(holder)
            show(activeSlider)
        } else sliders.forEachIndexed { si, s ->
            col.addView(ctx.slider(s.label, s.min, s.max, vals[si]) { vals[si] = it; host.requestPreview() })
        }
        return ScrollView(ctx).apply { addView(col) }
    }

    override fun touch(e: MotionEvent, dest: RectF, host: EditorHost): Boolean {
        if (!usesPoint || dest.width() <= 0f) return false
        if (e.actionMasked == MotionEvent.ACTION_DOWN || e.actionMasked == MotionEvent.ACTION_MOVE) {
            px = ((e.x - dest.left) / dest.width()).coerceIn(0f, 1f)
            py = ((e.y - dest.top) / dest.height()).coerceIn(0f, 1f)
            host.canvas.invalidate()
        }
        if (e.actionMasked == MotionEvent.ACTION_UP) host.requestPreview()
        return true
    }

    override fun overlay(c: Canvas, dest: RectF) {
        if (!usesPoint) return
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = 0xFFFFFFFF.toInt(); strokeWidth = 3f }
        val x = dest.left + px * dest.width()
        val y = dest.top + py * dest.height()
        c.drawCircle(x, y, 24f, p)
        c.drawCircle(x, y, 4f, p)
    }
}
