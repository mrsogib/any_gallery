package com.anygallery

import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View
import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/*
 * SpecialTools.kt - tools that need their own controls or finger drawing:
 * Curves, Crop (free + preset ratios), Rotate/Straighten, Selective, Brush, Healing, Doodle, Text.
 */

private fun col(ctx: Context) = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
private fun scroll(v: View, ctx: Context) = ScrollView(ctx).apply { addView(v) }

// ====================================================================== CURVES

/** The little graph where points are dragged. */
class CurveView(ctx: Context, private val points: () -> ArrayList<PointF>, private val onChange: () -> Unit) : View(ctx) {
    private val pad = ctx.dpf(12f)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = ctx.dpf(2f); color = C.ACCENT }
    private val grid = Paint().apply { color = 0xFF3A3A3A.toInt(); strokeWidth = 1f }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() }
    private var drag = -1

    private fun sx(x: Float) = pad + x * (width - 2 * pad)
    private fun sy(y: Float) = pad + (1f - y) * (height - 2 * pad)

    override fun onDraw(c: Canvas) {
        c.drawColor(0xFF1A1A1A.toInt())
        for (i in 0..4) { c.drawLine(sx(i / 4f), sy(0f), sx(i / 4f), sy(1f), grid); c.drawLine(sx(0f), sy(i / 4f), sx(1f), sy(i / 4f), grid) }
        val p = points()
        val lut = CurvesTool.lut(p)
        val path = Path()
        for (i in 0..255 step 4) { val x = sx(i / 255f); val y = sy(lut[i] / 255f); if (i == 0) path.moveTo(x, y) else path.lineTo(x, y) }
        c.drawPath(path, line)
        for (pt in p) c.drawCircle(sx(pt.x), sy(pt.y), context.dpf(7f), dot)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val p = points()
        val nx = ((e.x - pad) / (width - 2 * pad))
        val ny = 1f - ((e.y - pad) / (height - 2 * pad))
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                drag = p.indices.minByOrNull { hypot(sx(p[it].x) - e.x, sy(p[it].y) - e.y) } ?: -1
                if (drag >= 0 && hypot(sx(p[drag].x) - e.x, sy(p[drag].y) - e.y) > context.dpf(28f)) {
                    // far from every point: add a new one here
                    val np = PointF(nx.coerceIn(0.02f, 0.98f), ny.coerceIn(0f, 1f))
                    val at = p.indexOfFirst { it.x > np.x }
                    p.add(at, np); drag = at; onChange()
                }
            }
            MotionEvent.ACTION_MOVE -> if (drag >= 0) {
                val pt = p[drag]
                if (drag != 0 && drag != p.size - 1) pt.x = nx.coerceIn(p[drag - 1].x + 0.02f, p[drag + 1].x - 0.02f)
                pt.y = ny.coerceIn(0f, 1f)
                onChange(); invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                // letting go outside the graph removes a middle point
                if (drag > 0 && drag < p.size - 1 && (e.x < 0 || e.x > width || e.y < 0 || e.y > height)) p.removeAt(drag)
                drag = -1; onChange(); invalidate()
            }
        }
        invalidate()
        return true
    }
}

/** Curves: RGB, Red, Green, Blue. Tap the graph to add points, drag to bend, drag out of the graph to delete. */
class CurvesTool : Tool("Curves") {
    private val chans = Array(4) { arrayListOf(PointF(0f, 0f), PointF(1f, 1f)) }
    private var ch = 0

    companion object {
        /** Smooth curve through the points ("monotone cubic": never overshoots) -> 256-entry lookup table. */
        fun lut(p: List<PointF>): IntArray {
            val n = p.size
            val xs = FloatArray(n) { p[it].x }; val ys = FloatArray(n) { p[it].y }
            val d = FloatArray(n - 1) { (ys[it + 1] - ys[it]) / max(1e-4f, xs[it + 1] - xs[it]) }
            val m = FloatArray(n)
            m[0] = d[0]; m[n - 1] = d[n - 2]
            for (k in 1 until n - 1) m[k] = if (d[k - 1] * d[k] <= 0f) 0f else (d[k - 1] + d[k]) / 2f
            for (k in 0 until n - 1) {
                if (d[k] == 0f) { m[k] = 0f; m[k + 1] = 0f } else {
                    val a = m[k] / d[k]; val b = m[k + 1] / d[k]; val s = a * a + b * b
                    if (s > 9f) { val t = 3f / sqrt(s); m[k] = t * a * d[k]; m[k + 1] = t * b * d[k] }
                }
            }
            val out = IntArray(256)
            var k = 0
            for (i in 0..255) {
                val x = i / 255f
                while (k < n - 2 && x > xs[k + 1]) k++
                val h = max(1e-4f, xs[k + 1] - xs[k]); val t = ((x - xs[k]) / h).coerceIn(0f, 1f)
                val t2 = t * t; val t3 = t2 * t
                val v = (2 * t3 - 3 * t2 + 1) * ys[k] + (t3 - 2 * t2 + t) * h * m[k] + (-2 * t3 + 3 * t2) * ys[k + 1] + (t3 - t2) * h * m[k + 1]
                out[i] = (v.coerceIn(0f, 1f) * 255f + 0.5f).toInt()
            }
            return out
        }
    }

    private fun isDefault() = chans.all { it.size == 2 && it[0].y == 0f && it[1].y == 1f }

    override fun reset() { for (c in chans) { c.clear(); c.add(PointF(0f, 0f)); c.add(PointF(1f, 1f)) }; ch = 0 }

    private fun preset(vararg v: Float) {
        val c = chans[ch]; c.clear()
        var i = 0
        while (i < v.size) { c.add(PointF(v[i], v[i + 1])); i += 2 }
    }

    override fun panel(host: EditorHost): View {
        val ctx = host.activity
        val box = col(ctx)
        val graph = CurveView(ctx, { chans[ch] }) { host.requestPreview() }
        box.addView(ctx.choiceRow("Channel", listOf("RGB", "Red", "Green", "Blue"), ch) { ch = it; graph.invalidate() })
        box.addView(ctx.choiceRow("Presets", listOf("Default", "Contrast", "Lighten", "Darken", "Fade"), -1) {
            when (it) {
                0 -> preset(0f, 0f, 1f, 1f)
                1 -> preset(0f, 0f, 0.25f, 0.17f, 0.75f, 0.83f, 1f, 1f)
                2 -> preset(0f, 0f, 0.5f, 0.64f, 1f, 1f)
                3 -> preset(0f, 0f, 0.5f, 0.38f, 1f, 1f)
                4 -> preset(0f, 0.08f, 1f, 0.92f)
            }
            graph.invalidate(); host.requestPreview()
        })
        box.addView(graph, LinearLayout.LayoutParams(MATCH, ctx.dp(190)))
        return scroll(box, ctx)
    }

    override fun render(src: Bitmap): Bitmap? {
        if (isDefault()) return null
        val all = lut(chans[0]); val lr = lut(chans[1]); val lg = lut(chans[2]); val lb = lut(chans[3])
        val w = src.width; val h = src.height
        val a = Pix.read(src)
        Par.rows(h) { y0, y1 ->
            for (i in y0 * w until y1 * w) {
                val c = a[i]
                a[i] = (0xFF shl 24) or (lr[all[(c shr 16) and 255]] shl 16) or (lg[all[(c shr 8) and 255]] shl 8) or lb[all[c and 255]]
            }
        }
        return Pix.bitmap(a, w, h)
    }
}

// ====================================================================== CROP (free + ratios)

/**
 * Crop. "Custom" = the user types any ratio (W : H). "Free" = 4 corners anywhere + 4 draggable sides (owner rule) with Width/Height % to fix aspect.
 * Preset ratios (1:1, 4:3 ...) = a normal rectangle with that shape: drag corners to resize, drag inside to move.
 */
class CropTool : Tool("Crop") {
    override val isCrop get() = true
    // "Custom" (value -2) = the user types any ratio, for example 7 : 5 or 2.35 : 1 (owner request).
    private val names = listOf("Free", "Original", "1:1", "4:3", "3:2", "16:9", "5:4", "Custom")
    private val vals = listOf<Float?>(null, -1f, 1f, 4f / 3f, 3f / 2f, 16f / 9f, 5f / 4f, -2f)
    private var customW = 4f          // the typed width part of the custom ratio
    private var customH = 5f          // the typed height part
    private var idx = 0
    private var portrait = false
    private var wPct = 100
    private var hPct = 100
    private var info: TextView? = null
    private var preview: ImageView? = null

    private fun ratio(host: EditorHost): Float? {
        val v = vals[idx] ?: return null
        val b = host.previewBase() ?: return null
        var r = when {
            v == -1f -> b.width.toFloat() / b.height          // Original
            v == -2f -> customW / customH                      // Custom (typed)
            else -> v
        }
        if (portrait && v != -1f) r = 1f / r                   // swap works for presets and custom
        return r.coerceIn(0.05f, 20f)                          // keeps the crop box sane
    }

    override fun onEnter(host: EditorHost) { host.canvas.setRatio(ratio(host)) ; host.canvas.onQuadChanged = { refresh(host) } }

    override fun reset() { idx = 0; portrait = false; wPct = 100; hPct = 100 }

    override fun panel(host: EditorHost): View {
        val ctx = host.activity
        val box = col(ctx)
        host.canvas.onQuadChanged = { refresh(host) }
        box.addView(ctx.choiceRow("Shape", names, idx) {
            idx = it; wPct = 100; hPct = 100
            host.canvas.setRatio(ratio(host)); host.rebuildPanel()
        })
        val top = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; setPadding(ctx.dp(8), ctx.dp(4), ctx.dp(8), 0) }
        val pv = ImageView(ctx).apply { setBackgroundColor(C.BG); scaleType = ImageView.ScaleType.FIT_CENTER }
        preview = pv
        top.addView(pv, LinearLayout.LayoutParams(ctx.dp(84), ctx.dp(84)))
        val right = col(ctx)
        val inf = TextView(ctx).apply { setTextColor(C.TEXT); textSize = 12f; setPadding(ctx.dp(16), 0, 0, 0) }
        info = inf
        right.addView(inf)
        if (vals[idx] == null) {
            right.addView(ctx.slider("Width %  (reduce)", 20, 100, wPct) { wPct = it; refresh(host) })
            right.addView(ctx.slider("Height %  (reduce)", 20, 100, hPct) { hPct = it; refresh(host) })
        } else {
            if (vals[idx] == -2f) right.addView(customInput(host))
            right.addView(ctx.chip("Swap portrait / landscape", false) {
                portrait = !portrait; host.canvas.setRatio(ratio(host)); refresh(host)
            }.also { it.setBackgroundColor(C.BG) })
        }
        top.addView(right, LinearLayout.LayoutParams(0, WRAP, 1f))
        box.addView(top)
        box.addView(ctx.chip("Reset shape", false) { wPct = 100; hPct = 100; host.canvas.setRatio(ratio(host)); host.rebuildPanel() }
            .also { it.setBackgroundColor(C.BG) })
        refresh(host)
        return scroll(box, ctx)
    }

    /** Two number boxes "W : H" plus a Set button. Decimals are allowed (2.35 : 1). */
    private fun customInput(host: EditorHost): View {
        val ctx = host.activity
        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL; setPadding(ctx.dp(16), 0, 0, 0) }
        fun box(v: Float) = EditText(ctx).apply {
            setText(if (v == v.toInt().toFloat()) v.toInt().toString() else v.toString())
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            setTextColor(C.TEXT); textSize = 14f; setSingleLine(); gravity = android.view.Gravity.CENTER
            imeOptions = EditorInfo.IME_ACTION_DONE
        }
        val w = box(customW); val h = box(customH)
        // Reads both boxes; ignores empty / zero / bad numbers so the crop box never breaks.
        fun set() {
            val a = w.text.toString().toFloatOrNull(); val b = h.text.toString().toFloatOrNull()
            if (a == null || b == null || a <= 0f || b <= 0f) { ctx.toast("Type two numbers bigger than 0, for example 7 and 5."); return }
            customW = a; customH = b
            host.canvas.setRatio(ratio(host)); refresh(host)
        }
        h.setOnEditorActionListener { _, id, _ -> if (id == EditorInfo.IME_ACTION_DONE) { set(); true } else false }
        row.addView(w, LinearLayout.LayoutParams(ctx.dp(64), WRAP))
        row.addView(TextView(ctx).apply { text = ":"; setTextColor(C.TEXT); textSize = 16f; setPadding(ctx.dp(6), 0, ctx.dp(6), 0) })
        row.addView(h, LinearLayout.LayoutParams(ctx.dp(64), WRAP))
        row.addView(ctx.chip("Set", true) { set() }, LinearLayout.LayoutParams(WRAP, WRAP).apply { setMargins(ctx.dp(10), 0, 0, 0) })
        return row
    }

    /** Updates the "Output: W x H" text and the little result preview. */
    private fun refresh(host: EditorHost) {
        val prev = host.previewBase() ?: return
        val full = host.working() ?: return
        val inf = info ?: return
        val pv = preview ?: return
        try {
            val q = host.canvas.quadPx(prev.width, prev.height)
            val (w, h) = QuadWarp.size(q, wPct, hPct)
            val s = full.width.toFloat() / prev.width
            inf.text = "Output: ${(w * s).roundToInt()} \u00D7 ${(h * s).roundToInt()} px"
            val k = 160f / max(w, h)
            pv.setImageBitmap(QuadWarp.warp(prev, q, max(1, (w * k).roundToInt()), max(1, (h * k).roundToInt())))
        } catch (t: Throwable) { /* preview only */ }
    }

    override fun apply(host: EditorHost) {
        val src = host.working() ?: return
        val q = host.canvas.quadPx(src.width, src.height)
        val wp = wPct; val hp = hPct
        val busy = host.activity.showBusy("Cropping\u2026")
        Thread {
            try {
                var (w, h) = QuadWarp.size(q, wp, hp)
                val k = min(1f, EditorActivity.MAX_EDIT_SIDE / max(w, h))
                w *= k; h *= k
                val out = QuadWarp.warp(src, q, max(1, w.roundToInt()), max(1, h.roundToInt()))
                host.activity.runOnUiThread { busy.dismiss(); host.commit(out); reset(); host.canvas.setRatio(null); host.rebuildPanel() }
            } catch (t: Throwable) {
                host.activity.runOnUiThread { busy.dismiss(); host.activity.toast("Crop failed: ${t.message}") }
            }
        }.start()
    }
}

// ====================================================================== ROTATE

/** Rotate left/right and flip (instant) plus Straighten (slider + Apply). */
class RotateTool : Tool("Rotate") {
    private var angle = 0

    override fun reset() { angle = 0 }

    override fun render(src: Bitmap): Bitmap? = if (angle == 0) null else Fx.straighten(src, angle.toFloat())

    private fun transform(host: EditorHost, build: (Matrix) -> Unit) {
        val src = host.working() ?: return
        try {
            val m = Matrix().also(build)
            host.commit(Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true))
        } catch (t: Throwable) { host.activity.toast("Not enough memory for this action.") }
    }

    override fun panel(host: EditorHost): View {
        val ctx = host.activity
        val box = col(ctx)
        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; setPadding(ctx.dp(8), ctx.dp(8), ctx.dp(8), ctx.dp(8)) }
        val actions = listOf<Pair<String, (Matrix) -> Unit>>(
            "Left 90\u00B0" to { m -> m.postRotate(-90f); Unit }, "Right 90\u00B0" to { m -> m.postRotate(90f); Unit },
            "Flip \u2194" to { m -> m.postScale(-1f, 1f); Unit }, "Flip \u2195" to { m -> m.postScale(1f, -1f); Unit }
        )
        for ((label, fn) in actions) {
            row.addView(ctx.chip(label, false) { transform(host, fn) },
                LinearLayout.LayoutParams(0, WRAP, 1f).apply { setMargins(ctx.dp(3), 0, ctx.dp(3), 0) })
        }
        box.addView(row)
        box.addView(ctx.slider("Straighten", -45, 45, angle) { angle = it; host.requestPreview() })
        return scroll(box, ctx)
    }
}

// ====================================================================== SELECTIVE

/** Selective: up to 5 round control points; each changes brightness/contrast/saturation/structure around itself. */
class SelectiveTool : Tool("Selective") {
    private class Pt(var x: Float, var y: Float, var radius: Int = 20, var br: Int = 0, var ct: Int = 0, var sat: Int = 0, var st: Int = 0)
    private val pts = ArrayList<Pt>()
    private var sel = -1

    override fun reset() { pts.clear(); sel = -1 }

    override fun panel(host: EditorHost): View {
        val ctx = host.activity
        val box = col(ctx)
        box.addView(TextView(ctx).apply {
            text = "Tap the picture to add a point (max 5). Drag a point to move it."
            setTextColor(C.SUB); textSize = 11f; setPadding(ctx.dp(16), ctx.dp(4), 0, 0)
        })
        val p = pts.getOrNull(sel)
        if (p != null) {
            box.addView(ctx.slider("Radius", 5, 60, p.radius) { p.radius = it; host.canvas.invalidate(); host.requestPreview() })
            box.addView(ctx.slider("Brightness", -100, 100, p.br) { p.br = it; host.requestPreview() })
            box.addView(ctx.slider("Contrast", -100, 100, p.ct) { p.ct = it; host.requestPreview() })
            box.addView(ctx.slider("Saturation", -100, 100, p.sat) { p.sat = it; host.requestPreview() })
            box.addView(ctx.slider("Structure", -100, 100, p.st) { p.st = it; host.requestPreview() })
            box.addView(ctx.chip("Remove this point", false) { pts.removeAt(sel); sel = pts.size - 1; host.rebuildPanel(); host.requestPreview() }
                .also { it.setBackgroundColor(C.BG) })
        }
        return scroll(box, ctx)
    }

    override fun touch(e: MotionEvent, dest: RectF, host: EditorHost): Boolean {
        if (dest.width() <= 0f) return false
        val nx = ((e.x - dest.left) / dest.width()).coerceIn(0f, 1f)
        val ny = ((e.y - dest.top) / dest.height()).coerceIn(0f, 1f)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val hit = pts.indices.minByOrNull { hypot((pts[it].x - nx) * dest.width(), (pts[it].y - ny) * dest.height()) }
                val near = hit != null && hypot((pts[hit].x - nx) * dest.width(), (pts[hit].y - ny) * dest.height()) < host.activity.dpf(36f)
                if (near) { sel = hit!! }
                else if (pts.size < 5) { pts.add(Pt(nx, ny)); sel = pts.size - 1 }
                host.rebuildPanel(); host.canvas.invalidate()
            }
            MotionEvent.ACTION_MOVE -> pts.getOrNull(sel)?.let { it.x = nx; it.y = ny; host.canvas.invalidate() }
            MotionEvent.ACTION_UP -> host.requestPreview()
        }
        return true
    }

    override fun overlay(c: Canvas, dest: RectF) {
        val m = min(dest.width(), dest.height())
        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3f }
        pts.forEachIndexed { i, p ->
            ring.color = if (i == sel) C.ACCENT else 0xFFFFFFFF.toInt()
            val x = dest.left + p.x * dest.width(); val y = dest.top + p.y * dest.height()
            c.drawCircle(x, y, p.radius / 100f * m, ring)
            c.drawCircle(x, y, 8f, ring)
        }
    }

    override fun render(src: Bitmap): Bitmap? {
        if (pts.isEmpty()) return null
        val w = src.width; val h = src.height; val m = min(w, h)
        val a = Pix.read(src)
        val blur = if (pts.any { it.st != 0 }) Pix.boxBlur(a, w, h, max(2, m / 40), 2) else null
        for (p in pts) {
            val cx = p.x * w; val cy = p.y * h; val rad = p.radius / 100f * m
            val x0 = max(0, (cx - rad).toInt()); val x1 = min(w - 1, (cx + rad).toInt())
            val y0 = max(0, (cy - rad).toInt()); val y1 = min(h - 1, (cy + rad).toInt())
            for (y in y0..y1) for (x in x0..x1) {
                val d = hypot(x - cx, y - cy) / rad
                if (d >= 1f) continue
                val k = 1f - Pix.smooth(0.3f, 1f, d)             // strongest in the middle, soft edge
                val i = y * w + x
                val c = a[i]
                var r = ((c shr 16) and 255).toFloat(); var g = ((c shr 8) and 255).toFloat(); var b = (c and 255).toFloat()
                if (blur != null && p.st != 0) {
                    val q = blur[i]; val s = p.st / 50f * k
                    r += (r - ((q shr 16) and 255)) * s; g += (g - ((q shr 8) and 255)) * s; b += (b - (q and 255)) * s
                }
                val ct = 1f + p.ct / 100f * k; val br = p.br * 1.28f * k
                r = (r - 128f) * ct + 128f + br; g = (g - 128f) * ct + 128f + br; b = (b - 128f) * ct + 128f + br
                val gray = Pix.lum(r, g, b); val sat = 1f + p.sat / 100f * k
                a[i] = Pix.pack(gray + (r - gray) * sat, gray + (g - gray) * sat, gray + (b - gray) * sat)
            }
        }
        return Pix.bitmap(a, w, h)
    }
}

// ====================================================================== BRUSH + HEALING

/**
 * Brush (heal = false): paint where you want Dodge, Burn, Exposure, Warm, Cool, Saturate or Desaturate.
 * Healing (heal = true): paint over a blemish; the paint is filled from its surroundings.
 * The painted area is kept as a mask (a grey-level picture) at preview size and scaled to the real size on Apply.
 */
class BrushTool(private val heal: Boolean) : Tool(if (heal) "Healing" else "Brush") {
    private var mask: Bitmap? = null
    private var mc: Canvas? = null
    private var effect = 0
    private var size = if (heal) 4 else 8
    private var strength = 50
    private var erasing = false
    private var touched = false
    private var lx = 0f; private var ly = 0f

    override fun reset() { mask = null; mc = null; touched = false; erasing = false }

    override fun panel(host: EditorHost): View {
        val ctx = host.activity
        val box = col(ctx)
        box.addView(TextView(ctx).apply {
            text = if (heal) "Paint over a spot or blemish, then press \u2713." else "Paint on the picture, then press \u2713."
            setTextColor(C.SUB); textSize = 11f; setPadding(ctx.dp(16), ctx.dp(4), 0, 0)
        })
        if (!heal) box.addView(ctx.choiceRow("Effect", listOf("Dodge", "Burn", "Exposure", "Warm", "Cool", "Saturate", "Desaturate"), effect) { effect = it })
        box.addView(ctx.choiceRow("Mode", listOf("Paint", "Erase"), if (erasing) 1 else 0) { erasing = it == 1 })
        box.addView(ctx.slider("Brush size", 1, 30, size) { size = it })
        if (!heal) box.addView(ctx.slider("Strength", 1, 100, strength) { strength = it })
        box.addView(ctx.chip("Clear painting", false) { reset(); host.canvas.invalidate() }.also { it.setBackgroundColor(C.BG) })
        return scroll(box, ctx)
    }

    private fun ensureMask(host: EditorHost): Boolean {
        val base = host.previewBase() ?: return false
        if (mask == null || mask!!.width != base.width || mask!!.height != base.height) {
            mask = Bitmap.createBitmap(base.width, base.height, Bitmap.Config.ALPHA_8)
            mc = Canvas(mask!!)
        }
        return true
    }

    private fun stamp(x: Float, y: Float, r: Float) {
        val a = if (heal) 255 else (strength * 2.55f).toInt().coerceIn(5, 255)
        val inner = if (heal) 0.8f else 0.35f
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = RadialGradient(x, y, r, intArrayOf(Color.argb(a, 0, 0, 0), Color.argb(0, 0, 0, 0)), floatArrayOf(inner, 1f), Shader.TileMode.CLAMP)
        if (erasing) p.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
        mc?.drawCircle(x, y, r, p)
    }

    override fun touch(e: MotionEvent, dest: RectF, host: EditorHost): Boolean {
        if (dest.width() <= 0f || !ensureMask(host)) return false
        val m = mask!!
        val x = (e.x - dest.left) / dest.width() * m.width
        val y = (e.y - dest.top) / dest.height() * m.height
        val r = size / 100f * min(m.width, m.height) / 2f + 2f
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { stamp(x, y, r); lx = x; ly = y; touched = true }
            MotionEvent.ACTION_MOVE -> {
                val d = hypot(x - lx, y - ly)
                val steps = max(1, (d / (r * 0.35f)).toInt())
                for (i in 1..steps) stamp(lx + (x - lx) * i / steps, ly + (y - ly) * i / steps, r)
                lx = x; ly = y
            }
            MotionEvent.ACTION_UP -> { host.requestPreview(); }
        }
        host.canvas.invalidate()
        return true
    }

    override fun overlay(c: Canvas, dest: RectF) {
        val m = mask ?: return
        val p = Paint().apply { color = 0x88FF4040.toInt() }     // ALPHA_8 bitmaps are drawn with the paint colour
        c.drawBitmap(m, null, dest, p)
    }

    override fun render(src: Bitmap): Bitmap? {
        val m = mask ?: return null
        if (!touched) return null
        val mw = m.width; val mh = m.height
        val ma = IntArray(mw * mh)
        m.getPixels(ma, 0, mw, 0, 0, mw, mh)                      // for ALPHA_8 each int = alpha << 24
        val w = src.width; val h = src.height
        val a = Pix.read(src)
        if (heal) {
            val hole = BooleanArray(w * h)
            for (y in 0 until h) for (x in 0 until w) hole[y * w + x] = (ma[(y * mh / h) * mw + x * mw / w] ushr 24) > 90
            return Pix.bitmap(Heal.inpaint(a, w, h, hole), w, h)
        }
        Par.rows(h) { y0, y1 ->
            for (y in y0 until y1) for (x in 0 until w) {
                val k = (ma[(y * mh / h) * mw + x * mw / w] ushr 24) / 255f
                if (k <= 0f) continue
                val i = y * w + x
                val c = a[i]
                var r = ((c shr 16) and 255).toFloat(); var g = ((c shr 8) and 255).toFloat(); var b = (c and 255).toFloat()
                when (effect) {
                    0 -> { r += (255f - r) * k * 0.5f; g += (255f - g) * k * 0.5f; b += (255f - b) * k * 0.5f }      // dodge
                    1 -> { r *= 1f - k * 0.5f; g *= 1f - k * 0.5f; b *= 1f - k * 0.5f }                            // burn
                    2 -> { val e = 1f + k * 0.8f; r *= e; g *= e; b *= e }                                          // exposure
                    3 -> { r *= 1f + k * 0.2f; b *= 1f - k * 0.2f }                                                 // warm
                    4 -> { r *= 1f - k * 0.2f; b *= 1f + k * 0.2f }                                                 // cool
                    else -> {
                        val gr = Pix.lum(r, g, b); val s = if (effect == 5) 1f + k else 1f - k
                        r = gr + (r - gr) * s; g = gr + (g - gr) * s; b = gr + (b - gr) * s
                    }
                }
                a[i] = Pix.pack(r, g, b)
            }
        }
        return Pix.bitmap(a, w, h)
    }
}

/** Fills a painted hole from its surroundings (repeated neighbour averaging = smooth "diffusion" fill). */
object Heal {
    fun inpaint(a: IntArray, w: Int, h: Int, hole: BooleanArray): IntArray {
        var x0 = w; var y0 = h; var x1 = -1; var y1 = -1
        for (y in 0 until h) for (x in 0 until w) if (hole[y * w + x]) { x0 = min(x0, x); x1 = max(x1, x); y0 = min(y0, y); y1 = max(y1, y) }
        if (x1 < 0) return a
        x0 = max(0, x0 - 2); y0 = max(0, y0 - 2); x1 = min(w - 1, x1 + 2); y1 = min(h - 1, y1 + 2)
        val bw = x1 - x0 + 1; val bh = y1 - y0 + 1
        val r = FloatArray(bw * bh); val g = FloatArray(bw * bh); val b = FloatArray(bw * bh)
        val isHole = BooleanArray(bw * bh)
        var sr = 0f; var sg = 0f; var sb = 0f; var n = 0
        for (y in 0 until bh) for (x in 0 until bw) {
            val i = y * bw + x; val c = a[(y + y0) * w + x + x0]
            r[i] = ((c shr 16) and 255).toFloat(); g[i] = ((c shr 8) and 255).toFloat(); b[i] = (c and 255).toFloat()
            isHole[i] = hole[(y + y0) * w + x + x0]
            if (!isHole[i]) { sr += r[i]; sg += g[i]; sb += b[i]; n++ }
        }
        if (n == 0) return a
        for (i in r.indices) if (isHole[i]) { r[i] = sr / n; g[i] = sg / n; b[i] = sb / n }   // start from the average colour
        val iterations = min(300, 2 * max(bw, bh))
        repeat(iterations) {
            for (y in 0 until bh) for (x in 0 until bw) {
                val i = y * bw + x
                if (!isHole[i]) continue
                val u = if (y > 0) i - bw else i; val d = if (y < bh - 1) i + bw else i
                val l = if (x > 0) i - 1 else i; val rr = if (x < bw - 1) i + 1 else i
                r[i] = (r[u] + r[d] + r[l] + r[rr]) / 4f
                g[i] = (g[u] + g[d] + g[l] + g[rr]) / 4f
                b[i] = (b[u] + b[d] + b[l] + b[rr]) / 4f
            }
        }
        val out = a.copyOf()
        val rnd = java.util.Random(5)
        for (y in 0 until bh) for (x in 0 until bw) {
            val i = y * bw + x
            if (isHole[i]) { val nz = (rnd.nextGaussian() * 2.0).toFloat(); out[(y + y0) * w + x + x0] = Pix.pack(r[i] + nz, g[i] + nz, b[i] + nz) }
        }
        return out
    }
}

// ====================================================================== DOODLE

/** Doodle: draw freely with colour, size, opacity and an eraser. Strokes are stored as 0..1 numbers so they scale to any picture size. */
class DoodleTool : Tool("Doodle") {
    private class Stroke(val color: Int, val size: Int, val alpha: Int, val erase: Boolean) { val pts = ArrayList<PointF>() }
    private val strokes = ArrayList<Stroke>()
    private var cur: Stroke? = null
    private val colors = intArrayOf(0xFFFFFFFF.toInt(), 0xFF000000.toInt(), 0xFFE53935.toInt(), 0xFFFFD600.toInt(), 0xFF43A047.toInt(), 0xFF1E88E5.toInt(), 0xFFEC407A.toInt(), 0xFFFF9800.toInt())
    private val colorNames = listOf("White", "Black", "Red", "Yellow", "Green", "Blue", "Pink", "Orange")
    private var colorIdx = 2
    private var size = 8
    private var opacity = 100
    private var erase = false

    override fun reset() { strokes.clear(); cur = null }

    override fun panel(host: EditorHost): View {
        val ctx = host.activity
        val box = col(ctx)
        box.addView(ctx.choiceRow("Colour", colorNames, colorIdx) { colorIdx = it; erase = false })
        box.addView(ctx.choiceRow("Tool", listOf("Pen", "Eraser"), if (erase) 1 else 0) { erase = it == 1 })
        box.addView(ctx.slider("Size", 1, 40, size) { size = it })
        box.addView(ctx.slider("Opacity", 10, 100, opacity) { opacity = it })
        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(ctx.chip("Undo stroke", false) { if (strokes.isNotEmpty()) strokes.removeAt(strokes.size - 1); host.canvas.invalidate() }.also { it.setBackgroundColor(C.BG) })
        row.addView(ctx.chip("Clear all", false) { strokes.clear(); host.canvas.invalidate() }.also { it.setBackgroundColor(C.BG) })
        box.addView(row)
        return scroll(box, ctx)
    }

    /** Draws all strokes into a box at (ox, oy) of size W x H. m = short side, used to scale stroke width. */
    private fun drawStrokes(c: Canvas, ox: Float, oy: Float, W: Float, H: Float) {
        val m = min(W, H)
        val layer = c.saveLayer(ox, oy, ox + W, oy + H, null)       // separate layer so the eraser only removes doodles
        for (s in strokes + listOfNotNull(cur)) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
                strokeWidth = s.size / 600f * m; color = s.color; alpha = s.alpha
                if (s.erase) xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
            }
            val path = Path()
            val f = s.pts
            path.moveTo(ox + f[0].x * W, oy + f[0].y * H)
            if (f.size == 1) path.lineTo(ox + f[0].x * W + 0.1f, oy + f[0].y * H)
            for (i in 1 until f.size) path.lineTo(ox + f[i].x * W, oy + f[i].y * H)
            c.drawPath(path, p)
        }
        c.restoreToCount(layer)
    }

    override fun touch(e: MotionEvent, dest: RectF, host: EditorHost): Boolean {
        if (dest.width() <= 0f) return false
        val pt = PointF(((e.x - dest.left) / dest.width()).coerceIn(0f, 1f), ((e.y - dest.top) / dest.height()).coerceIn(0f, 1f))
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> cur = Stroke(colors[colorIdx], size, (opacity * 2.55f).toInt(), erase).also { it.pts.add(pt) }
            MotionEvent.ACTION_MOVE -> cur?.pts?.add(pt)
            MotionEvent.ACTION_UP -> { cur?.let { strokes.add(it) }; cur = null }
        }
        host.canvas.invalidate()
        return true
    }

    override fun overlay(c: Canvas, dest: RectF) { if (strokes.isNotEmpty() || cur != null) drawStrokes(c, dest.left, dest.top, dest.width(), dest.height()) }

    override fun render(src: Bitmap): Bitmap? {
        if (strokes.isEmpty()) return null
        val layer = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        drawStrokes(Canvas(layer), 0f, 0f, src.width.toFloat(), src.height.toFloat())
        val out = src.copy(Bitmap.Config.ARGB_8888, true)
        Canvas(out).drawBitmap(layer, 0f, 0f, null)
        return out
    }
}

// ====================================================================== TEXT

/** Text: type a text, choose colour/style/size, drag it into place. */
class TextTool : Tool("Text") {
    private var text = "Text"
    private var size = 10
    private var opacity = 100
    private var colorIdx = 0
    private var style = 0
    private var px = 0.5f
    private var py = 0.5f
    private val colors = intArrayOf(0xFFFFFFFF.toInt(), 0xFF000000.toInt(), 0xFFFFD600.toInt(), 0xFFE53935.toInt(), 0xFF1E88E5.toInt(), 0xFF43A047.toInt())

    override fun reset() { text = "Text"; size = 10; opacity = 100; colorIdx = 0; style = 0; px = 0.5f; py = 0.5f }

    override fun panel(host: EditorHost): View {
        val ctx = host.activity
        val box = col(ctx)
        box.addView(ctx.chip("Edit text:  $text", true) { host.askText(text) { text = it; host.rebuildPanel(); host.requestPreview() } })
        box.addView(TextView(ctx).apply { this.text = "Drag on the picture to move the text."; setTextColor(C.SUB); textSize = 11f; setPadding(ctx.dp(16), ctx.dp(4), 0, 0) })
        box.addView(ctx.choiceRow("Colour", listOf("White", "Black", "Yellow", "Red", "Blue", "Green"), colorIdx) { colorIdx = it; host.requestPreview() })
        box.addView(ctx.choiceRow("Style", listOf("Normal", "Bold", "Outline", "Shadow"), style) { style = it; host.requestPreview() })
        box.addView(ctx.slider("Size", 2, 40, size) { size = it; host.requestPreview() })
        box.addView(ctx.slider("Opacity", 10, 100, opacity) { opacity = it; host.requestPreview() })
        return scroll(box, ctx)
    }

    override fun touch(e: MotionEvent, dest: RectF, host: EditorHost): Boolean {
        if (dest.width() <= 0f) return false
        if (e.actionMasked == MotionEvent.ACTION_DOWN || e.actionMasked == MotionEvent.ACTION_MOVE) {
            px = ((e.x - dest.left) / dest.width()).coerceIn(0f, 1f)
            py = ((e.y - dest.top) / dest.height()).coerceIn(0f, 1f)
            host.canvas.invalidate()
        }
        if (e.actionMasked == MotionEvent.ACTION_UP) host.requestPreview()
        return true
    }

    override fun overlay(c: Canvas, dest: RectF) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = 0xFFFFFFFF.toInt(); strokeWidth = 3f }
        c.drawCircle(dest.left + px * dest.width(), dest.top + py * dest.height(), 20f, p)
    }

    override fun render(src: Bitmap): Bitmap? {
        if (text.isBlank()) return null
        val out = src.copy(Bitmap.Config.ARGB_8888, true)
        val c = Canvas(out)
        val w = src.width; val h = src.height
        val sz = size / 100f * h
        val st = style                       // copied: inside Paint.apply the word 'style' would mean Paint.style
        val col = colors[colorIdx]
        val alp = (opacity * 2.55f).toInt()
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = sz; color = col; alpha = alp; textAlign = Paint.Align.CENTER
            typeface = if (st == 1) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            if (st == 3) setShadowLayer(sz / 12f, sz / 16f, sz / 16f, Color.BLACK)
        }
        val lines = text.split("\n")
        val lh = sz * 1.15f
        var y = py * h - lh * lines.size / 2f + sz
        for (line in lines) {
            if (st == 2) {
                val o = Paint(p).apply { this.style = Paint.Style.STROKE; strokeWidth = sz / 8f; color = Color.BLACK; alpha = p.alpha }
                c.drawText(line, px * w, y, o)
            }
            c.drawText(line, px * w, y, p)
            y += lh
        }
        return out
    }
}
