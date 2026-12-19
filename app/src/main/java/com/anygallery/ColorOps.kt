package com.anygallery

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot

/**
 * Photo maths used by the editor.
 * Colour edits are NOT burned into the picture while you drag a slider: they are kept as numbers
 * (Adjust) and applied live on screen and once at Save. That keeps sliders fast and lossless.
 */

/** Current Tune settings. All sliders are -100..100 except vignette (0..100). */
class Adjust {
    var brightness = 0
    var contrast = 0
    var saturation = 0
    var warmth = 0
    var vignette = 0
    var filter = 0          // index in Filters.names, 0 = Original

    fun isDefault() = brightness == 0 && contrast == 0 && saturation == 0 && warmth == 0 && vignette == 0 && filter == 0

    fun reset() { brightness = 0; contrast = 0; saturation = 0; warmth = 0; vignette = 0 }

    /** One combined colour matrix: filter first, then the Tune sliders. */
    fun matrix(): ColorMatrix {
        val m = Filters.matrix(filter)
        m.postConcat(Filters.sat(1f + saturation / 100f))
        m.postConcat(Filters.contrast(1f + contrast / 100f))
        m.postConcat(Filters.bright(brightness * 1.28f))
        m.postConcat(Filters.warmth(warmth))
        return m
    }
}

/** Ready-made looks. Each one is just a colour matrix. */
object Filters {
    val names = listOf("Original", "Vivid", "B&W", "Noir", "Sepia", "Warm", "Cool", "Fade", "Vintage")

    fun sat(s: Float) = ColorMatrix().apply { setSaturation(s) }

    /** out = c * in + 128 * (1 - c)  (pivot around mid grey) */
    fun contrast(c: Float) = ColorMatrix(
        floatArrayOf(
            c, 0f, 0f, 0f, 128f * (1f - c),
            0f, c, 0f, 0f, 128f * (1f - c),
            0f, 0f, c, 0f, 128f * (1f - c),
            0f, 0f, 0f, 1f, 0f
        )
    )

    fun bright(b: Float) = ColorMatrix(
        floatArrayOf(
            1f, 0f, 0f, 0f, b,
            0f, 1f, 0f, 0f, b,
            0f, 0f, 1f, 0f, b,
            0f, 0f, 0f, 1f, 0f
        )
    )

    /** Positive = warmer (more red, less blue). Negative = cooler. */
    fun warmth(w: Int): ColorMatrix {
        val k = w / 300f
        return ColorMatrix(
            floatArrayOf(
                1f + k, 0f, 0f, 0f, 0f,
                0f, 1f, 0f, 0f, 0f,
                0f, 0f, 1f - k, 0f, 0f,
                0f, 0f, 0f, 1f, 0f
            )
        )
    }

    fun matrix(i: Int): ColorMatrix = when (i) {
        1 -> sat(1.5f).also { it.postConcat(contrast(1.1f)) }
        2 -> sat(0f)
        3 -> sat(0f).also { it.postConcat(contrast(1.4f)); it.postConcat(bright(-10f)) }
        4 -> ColorMatrix(
            floatArrayOf(
                0.393f, 0.769f, 0.189f, 0f, 0f,
                0.349f, 0.686f, 0.168f, 0f, 0f,
                0.272f, 0.534f, 0.131f, 0f, 0f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        5 -> warmth(40)
        6 -> warmth(-40)
        7 -> sat(0.7f).also { it.postConcat(contrast(0.85f)); it.postConcat(bright(20f)) }
        8 -> sat(0.6f).also { it.postConcat(warmth(25)); it.postConcat(contrast(0.9f)) }
        else -> ColorMatrix()
    }
}

/** Draws final pictures (used by the live preview and by Save, so both look identical). */
object Renderer {

    /** Dark soft edges. [strength] 0..100. Draws in a w x h area at the canvas origin. */
    fun drawVignette(c: Canvas, w: Float, h: Float, strength: Int) {
        val alpha = (strength * 2.2f).toInt().coerceAtMost(235)
        val shader = RadialGradient(
            w / 2f, h / 2f, hypot(w, h) / 2f,
            intArrayOf(Color.TRANSPARENT, Color.argb(alpha, 0, 0, 0)),
            floatArrayOf(0.45f, 1f), Shader.TileMode.CLAMP
        )
        c.drawRect(0f, 0f, w, h, Paint().apply { this.shader = shader })
    }

    /** Full-resolution result with all Tune/Filter edits applied. */
    fun apply(src: Bitmap, adj: Adjust): Bitmap {
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val p = Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = ColorMatrixColorFilter(adj.matrix()) }
        c.drawBitmap(src, 0f, 0f, p)
        if (adj.vignette > 0) drawVignette(c, src.width.toFloat(), src.height.toFloat(), adj.vignette)
        return out
    }
}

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

        // Only draw the small box around the shape (faster, and avoids extreme perspective glitches).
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
