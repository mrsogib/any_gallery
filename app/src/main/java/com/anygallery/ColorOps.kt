package com.anygallery

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot

/**
 * Free (4-corner) crop maths.
 * The 4 corners q = [TLx,TLy, TRx,TRy, BRx,BRy, BLx,BLy] can be anywhere; the picture inside the
 * 4-sided shape is stretched ("perspective warp") into a normal rectangle.
 * Width % / Height % (20..100) shrink that rectangle so the user can fix a stretched look.
 */
object QuadWarp {

    private fun dist(q: FloatArray, a: Int, b: Int) = hypot(q[2 * a] - q[2 * b], q[2 * a + 1] - q[2 * b + 1])

    /** Output size = average of opposite side lengths, times the width/height percents. */
    fun size(q: FloatArray, wPct: Int, hPct: Int): Pair<Float, Float> {
        val w = (dist(q, 0, 1) + dist(q, 3, 2)) / 2f
        val h = (dist(q, 0, 3) + dist(q, 1, 2)) / 2f
        return Pair(w * wPct / 100f, h * hPct / 100f)
    }

    /** Cuts the 4-corner shape out of [src] and returns it as an [outW] x [outH] rectangle. */
    fun warp(src: Bitmap, q: FloatArray, outW: Int, outH: Int): Bitmap {
        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val dst = floatArrayOf(0f, 0f, outW.toFloat(), 0f, outW.toFloat(), outH.toFloat(), 0f, outH.toFloat())
        val m = Matrix()
        // Matrix that maps the 4 corners onto the 4 corners of the output rectangle.
        if (!m.setPolyToPoly(q, 0, dst, 0, 4)) throw IllegalStateException("Crop shape is not valid")

        // Only draw the small box around the shape (faster, avoids extreme perspective glitches).
        val xs = floatArrayOf(q[0], q[2], q[4], q[6])
        val ys = floatArrayOf(q[1], q[3], q[5], q[7])
        val x0 = floor(xs.min()).toInt().coerceIn(0, src.width - 1)
        val y0 = floor(ys.min()).toInt().coerceIn(0, src.height - 1)
        val x1 = ceil(xs.max()).toInt().coerceIn(x0 + 1, src.width)
        val y1 = ceil(ys.max()).toInt().coerceIn(y0 + 1, src.height)

        val c = Canvas(out)
        c.concat(m)
        c.drawBitmap(
            src, Rect(x0, y0, x1, y1),
            RectF(x0.toFloat(), y0.toFloat(), x1.toFloat(), y1.toFloat()),
            Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        )
        return out
    }
}
