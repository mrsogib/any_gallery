package com.anygallery

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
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
 * The editor's picture area. It shows
 *  - the picture (or the live effect preview of the current tool, or the original while "Compare" is held),
 *  - the tool's own overlay (markers, brush paint, doodles...),
 *  - in Crop mode the crop shape:
 *      FREE   : 4 corner handles anywhere + 4 side handles (drag a side to move both its ends)
 *      RATIO  : a rectangle with a fixed shape: drag a corner to resize, drag inside to move.
 * The crop shape is kept as numbers 0..1 (fraction of the picture), so it is correct at any size.
 */
class EditorCanvas(ctx: Context) : View(ctx) {

    var base: Bitmap? = null            // small copy of the working picture
    var fx: Bitmap? = null              // live preview of the current tool (null = none)
    var original: Bitmap? = null        // for "Compare"
    var showOriginal = false
        set(v) { field = v; invalidate() }
    var cropMode = false
        set(v) { field = v; invalidate() }
    var onQuadChanged: (() -> Unit)? = null
    var toolTouch: ((MotionEvent, RectF) -> Boolean)? = null
    var toolOverlay: ((Canvas, RectF) -> Unit)? = null

    /** Crop corners [TLx,TLy, TRx,TRy, BRx,BRy, BLx,BLy] as fractions 0..1. */
    val quad = FloatArray(8)
    /** Fixed crop shape (width / height in pixels). null = free. */
    private var ratio: Float? = null
    private val rect = FloatArray(4)    // l, t, r, b (fractions) used in ratio mode

    private val dest = RectF()
    private val bmpPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val dimPaint = Paint().apply { color = 0x99000000.toInt() }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt(); style = Paint.Style.STROKE; strokeWidth = ctx.dpf(2f) }
    private val cornerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() }
    private val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = C.ACCENT }
    private val gridPaint = Paint().apply { color = 0x55FFFFFF; strokeWidth = 1f }

    private var dragCorner = -1
    private var dragEdge = -1
    private var dragMove = false
    private var lastX = 0f
    private var lastY = 0f

    fun setBitmap(b: Bitmap) {
        base = b
        if (original == null) original = b
        resetQuad()
        invalidate()
    }

    /** null = free crop, otherwise a fixed width/height shape. */
    fun setRatio(r: Float?) { ratio = r; resetQuad() }

    fun resetQuad() {
        val r = ratio
        val b = base
        if (r == null || b == null) {
            val i = 0f          // owner: the box starts at the very edges (corners on the picture's corners)
            floatArrayOf(i, i, 1 - i, i, 1 - i, 1 - i, i, 1 - i).copyInto(quad)
        } else {
            // largest centred rectangle of that shape that fits the picture: it touches the edges, no gap
            val k = r * b.height / b.width                 // wn / hn
            var wn = 1f
            var hn = 1f / k
            if (hn > 1f) { hn = 1f; wn = k }
            rect[0] = (1 - wn) / 2f; rect[1] = (1 - hn) / 2f; rect[2] = rect[0] + wn; rect[3] = rect[1] + hn
            rectToQuad()
        }
        invalidate()
    }

    private fun rectToQuad() {
        floatArrayOf(rect[0], rect[1], rect[2], rect[1], rect[2], rect[3], rect[0], rect[3]).copyInto(quad)
    }

    /** Crop shape in pixels of a picture that is [w] x [h]. */
    fun quadPx(w: Int, h: Int) = FloatArray(8) { if (it % 2 == 0) quad[it] * w else quad[it] * h }

    // ---------------- drawing ----------------

    private fun shown(): Bitmap? = if (showOriginal) original else if (cropMode) base else (fx ?: base)

    private fun fit(b: Bitmap) {
        if (width == 0 || height == 0) return
        val pad = context.dpf(18f)
        val s = min((width - 2 * pad) / b.width, (height - 2 * pad) / b.height)
        val w = b.width * s; val h = b.height * s
        dest.set((width - w) / 2f, (height - h) / 2f, (width + w) / 2f, (height + h) / 2f)
    }

    override fun onDraw(c: Canvas) {
        val b = shown() ?: return
        fit(b)
        c.drawBitmap(b, null, dest, bmpPaint)
        if (showOriginal) return
        if (cropMode) drawCrop(c) else toolOverlay?.invoke(c, dest)
    }

    private fun px(i: Int) = dest.left + quad[2 * i] * dest.width()
    private fun py(i: Int) = dest.top + quad[2 * i + 1] * dest.height()

    private fun drawCrop(c: Canvas) {
        val shape = Path().apply { moveTo(px(0), py(0)); lineTo(px(1), py(1)); lineTo(px(2), py(2)); lineTo(px(3), py(3)); close() }
        val outside = Path().apply { fillType = Path.FillType.EVEN_ODD; addRect(dest, Path.Direction.CW); addPath(shape) }
        c.drawPath(outside, dimPaint)
        c.drawPath(shape, linePaint)
        if (ratio != null) { // rule-of-thirds grid helps composing
            for (i in 1..2) {
                val fx = rect[0] + (rect[2] - rect[0]) * i / 3f; val fy = rect[1] + (rect[3] - rect[1]) * i / 3f
                c.drawLine(dest.left + fx * dest.width(), dest.top + rect[1] * dest.height(), dest.left + fx * dest.width(), dest.top + rect[3] * dest.height(), gridPaint)
                c.drawLine(dest.left + rect[0] * dest.width(), dest.top + fy * dest.height(), dest.left + rect[2] * dest.width(), dest.top + fy * dest.height(), gridPaint)
            }
        } else {
            for (i in 0..3) { val j = (i + 1) % 4; c.drawCircle((px(i) + px(j)) / 2f, (py(i) + py(j)) / 2f, context.dpf(7f), edgePaint) }
        }
        for (i in 0..3) c.drawCircle(px(i), py(i), context.dpf(11f), cornerPaint)
    }

    // ---------------- touch ----------------

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (showOriginal) return false
        if (!cropMode) return toolTouch?.invoke(e, dest) ?: false
        if (dest.width() <= 0f) return false
        return if (ratio == null) touchFree(e) else touchRatio(e)
    }

    private fun touchFree(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dragCorner = nearestCorner(e.x, e.y)
                dragEdge = if (dragCorner < 0) nearestEdge(e.x, e.y) else -1
                lastX = e.x; lastY = e.y
                parent?.requestDisallowInterceptTouchEvent(true)
                return dragCorner >= 0 || dragEdge >= 0
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = (e.x - lastX) / dest.width(); val dy = (e.y - lastY) / dest.height()
                lastX = e.x; lastY = e.y
                val t = quad.copyOf()
                if (dragCorner >= 0) {
                    t[2 * dragCorner] = (t[2 * dragCorner] + dx).coerceIn(0f, 1f)
                    t[2 * dragCorner + 1] = (t[2 * dragCorner + 1] + dy).coerceIn(0f, 1f)
                } else if (dragEdge >= 0) {
                    val a = dragEdge; val b = (dragEdge + 1) % 4
                    val mx = dx.coerceIn(-min(t[2 * a], t[2 * b]), 1f - max(t[2 * a], t[2 * b]))
                    val my = dy.coerceIn(-min(t[2 * a + 1], t[2 * b + 1]), 1f - max(t[2 * a + 1], t[2 * b + 1]))
                    t[2 * a] += mx; t[2 * a + 1] += my; t[2 * b] += mx; t[2 * b + 1] += my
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

    /** Fixed-shape crop: corner = resize around the opposite corner, inside = move. */
    private fun touchRatio(e: MotionEvent): Boolean {
        val b = base ?: return false
        val k = (ratio ?: return false) * b.height / b.width      // wn / hn
        val nx = ((e.x - dest.left) / dest.width()).coerceIn(0f, 1f)
        val ny = ((e.y - dest.top) / dest.height()).coerceIn(0f, 1f)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dragCorner = nearestCorner(e.x, e.y)
                dragMove = dragCorner < 0 && nx > rect[0] && nx < rect[2] && ny > rect[1] && ny < rect[3]
                lastX = e.x; lastY = e.y
                parent?.requestDisallowInterceptTouchEvent(true)
                return dragCorner >= 0 || dragMove
            }
            MotionEvent.ACTION_MOVE -> {
                if (dragCorner >= 0) {
                    // opposite corner stays fixed
                    val ox = if (dragCorner == 0 || dragCorner == 3) rect[2] else rect[0]
                    val oy = if (dragCorner == 0 || dragCorner == 1) rect[3] else rect[1]
                    val sx = if (nx >= ox) 1f else -1f; val sy = if (ny >= oy) 1f else -1f
                    var wn = max(abs(nx - ox), abs(ny - oy) * k)
                    val availX = if (sx > 0) 1f - ox else ox
                    val availY = if (sy > 0) 1f - oy else oy
                    wn = min(wn, min(availX, availY * k)).coerceAtLeast(0.06f)
                    val hn = wn / k
                    val x2 = ox + sx * wn; val y2 = oy + sy * hn
                    rect[0] = min(ox, x2); rect[2] = max(ox, x2); rect[1] = min(oy, y2); rect[3] = max(oy, y2)
                } else if (dragMove) {
                    val dx = (e.x - lastX) / dest.width(); val dy = (e.y - lastY) / dest.height()
                    val mx = dx.coerceIn(-rect[0], 1f - rect[2]); val my = dy.coerceIn(-rect[1], 1f - rect[3])
                    rect[0] += mx; rect[2] += mx; rect[1] += my; rect[3] += my
                } else return false
                lastX = e.x; lastY = e.y
                rectToQuad(); invalidate()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val was = dragCorner >= 0 || dragMove
                dragCorner = -1; dragMove = false
                if (was) onQuadChanged?.invoke()
                return was
            }
        }
        return false
    }

    private fun nearestCorner(x: Float, y: Float): Int {
        var best = -1; var bestD = context.dpf(30f)
        for (i in 0..3) { val d = hypot(x - px(i), y - py(i)); if (d < bestD) { bestD = d; best = i } }
        return best
    }

    private fun nearestEdge(x: Float, y: Float): Int {
        var best = -1; var bestD = context.dpf(24f)
        for (i in 0..3) {
            val j = (i + 1) % 4
            val d = segDist(x, y, px(i), py(i), px(j), py(j))
            if (d < bestD) { bestD = d; best = i }
        }
        return best
    }

    private fun segDist(x: Float, y: Float, x1: Float, y1: Float, x2: Float, y2: Float): Float {
        val vx = x2 - x1; val vy = y2 - y1
        val len2 = vx * vx + vy * vy
        val t = if (len2 == 0f) 0f else (((x - x1) * vx + (y - y1) * vy) / len2).coerceIn(0f, 1f)
        return hypot(x - (x1 + t * vx), y - (y1 + t * vy))
    }

    /** Free crop must stay convex (no dent, no crossing, same corner order, sides >= 2%). */
    private fun isValid(p: FloatArray): Boolean {
        for (i in 0..3) {
            val a = i; val b = (i + 1) % 4; val c = (i + 2) % 4
            if (hypot(p[2 * b] - p[2 * a], p[2 * b + 1] - p[2 * a + 1]) < 0.02f) return false
            val cross = (p[2 * b] - p[2 * a]) * (p[2 * c + 1] - p[2 * b + 1]) - (p[2 * b + 1] - p[2 * a + 1]) * (p[2 * c] - p[2 * b])
            if (cross <= 1e-5f) return false
        }
        return true
    }
}
