package com.anygallery

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * The editor's picture area. It
 *  1. shows the picture with the live colour edits (Adjust),
 *  2. in Crop mode, draws the 4-corner crop shape on top and lets the user drag it:
 *       - drag a corner handle (white circle)  -> that corner moves anywhere,
 *       - drag a side (blue dot / the line)    -> both ends of that side move together.
 *
 * The shape is stored as numbers between 0 and 1 (fraction of picture width/height), so it stays
 * correct whatever size the picture or screen has.
 * A move that would make the shape cross itself or fold inward is ignored (a warp needs a convex shape).
 */
class EditorCanvas(ctx: Context) : View(ctx) {

    var preview: Bitmap? = null
    var adjust: Adjust? = null
    var onQuadChanged: (() -> Unit)? = null
    var cropMode = false
        set(v) { field = v; invalidate() }

    /** [TLx,TLy, TRx,TRy, BRx,BRy, BLx,BLy] as fractions 0..1. */
    val quad = FloatArray(8)

    private val dest = RectF()            // where the picture is drawn on screen
    private val bmpPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val dimPaint = Paint().apply { color = 0x99000000.toInt() }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt(); style = Paint.Style.STROKE; strokeWidth = ctx.dpf(2f)
    }
    private val cornerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() }
    private val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = C.ACCENT }

    private var dragCorner = -1
    private var dragEdge = -1
    private var lastX = 0f
    private var lastY = 0f

    fun setBitmap(b: Bitmap) {
        preview = b
        computeDest()
        resetQuad()
        invalidate()
    }

    fun resetQuad() {
        val i = 0.08f
        val v = floatArrayOf(i, i, 1 - i, i, 1 - i, 1 - i, i, 1 - i)
        v.copyInto(quad)
        invalidate()
    }

    /** Crop shape in pixels of a picture that is [w] x [h]. */
    fun quadPx(w: Int, h: Int) = FloatArray(8) { if (it % 2 == 0) quad[it] * w else quad[it] * h }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        computeDest()
    }

    /** Fit the picture inside the view with a margin (room to grab handles at the edge). */
    private fun computeDest() {
        val b = preview ?: return
        if (width == 0 || height == 0) return
        val pad = context.dpf(18f)
        val aw = width - 2 * pad
        val ah = height - 2 * pad
        val s = min(aw / b.width, ah / b.height)
        val w = b.width * s
        val h = b.height * s
        dest.set((width - w) / 2f, (height - h) / 2f, (width + w) / 2f, (height + h) / 2f)
    }

    // ---------------- drawing ----------------

    override fun onDraw(c: Canvas) {
        val b = preview ?: return
        val adj = adjust
        bmpPaint.colorFilter = adj?.let { ColorMatrixColorFilter(it.matrix()) }
        c.drawBitmap(b, null, dest, bmpPaint)
        if (adj != null && adj.vignette > 0) {
            c.save()
            c.clipRect(dest)
            c.translate(dest.left, dest.top)
            Renderer.drawVignette(c, dest.width(), dest.height(), adj.vignette)
            c.restore()
        }
        if (cropMode) drawCrop(c)
    }

    private fun px(i: Int) = dest.left + quad[2 * i] * dest.width()
    private fun py(i: Int) = dest.top + quad[2 * i + 1] * dest.height()

    private fun drawCrop(c: Canvas) {
        val shape = Path().apply {
            moveTo(px(0), py(0)); lineTo(px(1), py(1)); lineTo(px(2), py(2)); lineTo(px(3), py(3)); close()
        }
        // Darken everything outside the shape (even-odd fill = picture box minus the shape).
        val outside = Path().apply {
            fillType = Path.FillType.EVEN_ODD
            addRect(dest, Path.Direction.CW)
            addPath(shape)
        }
        c.drawPath(outside, dimPaint)
        c.drawPath(shape, linePaint)
        for (i in 0..3) {
            val j = (i + 1) % 4
            c.drawCircle((px(i) + px(j)) / 2f, (py(i) + py(j)) / 2f, context.dpf(7f), edgePaint) // side handle
        }
        for (i in 0..3) {
            c.drawCircle(px(i), py(i), context.dpf(11f), cornerPaint)                              // corner handle
            c.drawCircle(px(i), py(i), context.dpf(11f), linePaint.apply { strokeWidth = context.dpf(1.5f) })
        }
        linePaint.strokeWidth = context.dpf(2f)
    }

    // ---------------- touch ----------------

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (!cropMode || dest.width() <= 0f) return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dragCorner = nearestCorner(e.x, e.y)
                dragEdge = if (dragCorner < 0) nearestEdge(e.x, e.y) else -1
                lastX = e.x; lastY = e.y
                parent?.requestDisallowInterceptTouchEvent(true)
                return dragCorner >= 0 || dragEdge >= 0
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = (e.x - lastX) / dest.width()
                val dy = (e.y - lastY) / dest.height()
                lastX = e.x; lastY = e.y
                val t = quad.copyOf()
                if (dragCorner >= 0) {
                    t[2 * dragCorner] = (t[2 * dragCorner] + dx).coerceIn(0f, 1f)
                    t[2 * dragCorner + 1] = (t[2 * dragCorner + 1] + dy).coerceIn(0f, 1f)
                } else if (dragEdge >= 0) {
                    val a = dragEdge
                    val b = (dragEdge + 1) % 4
                    // Clamp the move so BOTH ends of the side stay inside the picture.
                    val mx = dx.coerceIn(-min(t[2 * a], t[2 * b]), 1f - max(t[2 * a], t[2 * b]))
                    val my = dy.coerceIn(-min(t[2 * a + 1], t[2 * b + 1]), 1f - max(t[2 * a + 1], t[2 * b + 1]))
                    t[2 * a] += mx; t[2 * a + 1] += my
                    t[2 * b] += mx; t[2 * b + 1] += my
                } else return false
                if (isValid(t)) { t.copyInto(quad); invalidate() }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val was = dragCorner >= 0 || dragEdge >= 0
                dragCorner = -1; dragEdge = -1
                if (was) onQuadChanged?.invoke()
                return was
            }
        }
        return false
    }

    private fun nearestCorner(x: Float, y: Float): Int {
        var best = -1
        var bestD = context.dpf(30f)
        for (i in 0..3) {
            val d = hypot(x - px(i), y - py(i))
            if (d < bestD) { bestD = d; best = i }
        }
        return best
    }

    private fun nearestEdge(x: Float, y: Float): Int {
        var best = -1
        var bestD = context.dpf(24f)
        for (i in 0..3) {
            val j = (i + 1) % 4
            val d = segDist(x, y, px(i), py(i), px(j), py(j))
            if (d < bestD) { bestD = d; best = i }
        }
        return best
    }

    private fun segDist(x: Float, y: Float, x1: Float, y1: Float, x2: Float, y2: Float): Float {
        val vx = x2 - x1
        val vy = y2 - y1
        val len2 = vx * vx + vy * vy
        val t = if (len2 == 0f) 0f else (((x - x1) * vx + (y - y1) * vy) / len2).coerceIn(0f, 1f)
        return hypot(x - (x1 + t * vx), y - (y1 + t * vy))
    }

    /**
     * Valid = convex (no inward dent), no crossing, corners still in TL,TR,BR,BL order,
     * and no side shorter than 2% of the picture. Turning the same direction at every corner
     * (all cross products > 0 on screen) proves all of that.
     */
    private fun isValid(p: FloatArray): Boolean {
        for (i in 0..3) {
            val a = i
            val b = (i + 1) % 4
            val c = (i + 2) % 4
            if (hypot(p[2 * b] - p[2 * a], p[2 * b + 1] - p[2 * a + 1]) < 0.02f) return false
            val cross = (p[2 * b] - p[2 * a]) * (p[2 * c + 1] - p[2 * b + 1]) -
                (p[2 * b + 1] - p[2 * a + 1]) * (p[2 * c] - p[2 * b])
            if (cross <= 1e-5f) return false
        }
        return true
    }
}
