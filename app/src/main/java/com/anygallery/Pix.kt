package com.anygallery

import android.graphics.Bitmap
import kotlin.math.max
import kotlin.math.min

/*
 * Pix.kt - low-level picture maths shared by all editor tools.
 * WHY our own: keeps the app free of image libraries (owner wants it simple) and works on Android 6+.
 */

/** Runs a block on several CPU cores. Each call gets a range of rows (or columns) [from, to). */
object Par {
    private val cores = Runtime.getRuntime().availableProcessors().coerceIn(1, 4)

    fun rows(n: Int, block: (Int, Int) -> Unit) {
        if (cores == 1 || n < 64) { block(0, n); return }
        val step = (n + cores - 1) / cores
        val threads = (0 until cores).map { i ->
            Thread {
                val a = i * step
                val b = min(n, a + step)
                if (a < b) block(a, b)
            }.also { it.start() }
        }
        threads.forEach { it.join() }
    }
}

object Pix {
    /** Reads all pixels as ARGB ints. */
    fun read(b: Bitmap): IntArray {
        val a = IntArray(b.width * b.height)
        b.getPixels(a, 0, b.width, 0, 0, b.width, b.height)
        return a
    }

    fun bitmap(a: IntArray, w: Int, h: Int): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        b.setPixels(a, 0, w, 0, 0, w, h)
        return b
    }

    /** Clamp a colour value to 0..255. */
    fun c8(v: Float): Int = if (v < 0f) 0 else if (v > 255f) 255 else (v + 0.5f).toInt()

    fun pack(r: Float, g: Float, b: Float): Int = (0xFF shl 24) or (c8(r) shl 16) or (c8(g) shl 8) or c8(b)

    fun lum(r: Float, g: Float, b: Float): Float = 0.299f * r + 0.587f * g + 0.114f * b

    /** Smooth 0..1 ramp between e0 and e1. */
    fun smooth(e0: Float, e1: Float, x: Float): Float {
        val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /**
     * Fast blur (box blur repeated = close to Gaussian). Time does not depend on the radius.
     * Alpha is forced opaque. Returns a NEW array.
     */
    fun boxBlur(src: IntArray, w: Int, h: Int, radius: Int, passes: Int = 2): IntArray {
        val r = radius.coerceIn(1, max(1, min(w, h) / 2))
        var a = src.copyOf()
        var b = IntArray(src.size)
        repeat(passes) {
            Par.rows(h) { y0, y1 -> blurRows(a, b, w, r, y0, y1) }
            Par.rows(w) { x0, x1 -> blurCols(b, a, w, h, r, x0, x1) }
        }
        return a
    }

    private fun blurRows(src: IntArray, dst: IntArray, w: Int, r: Int, y0: Int, y1: Int) {
        val div = 2 * r + 1
        for (y in y0 until y1) {
            val row = y * w
            var sr = 0; var sg = 0; var sb = 0
            for (i in -r..r) {
                val c = src[row + i.coerceIn(0, w - 1)]
                sr += (c shr 16) and 255; sg += (c shr 8) and 255; sb += c and 255
            }
            for (x in 0 until w) {
                dst[row + x] = (0xFF shl 24) or ((sr / div) shl 16) or ((sg / div) shl 8) or (sb / div)
                val add = src[row + min(w - 1, x + r + 1)]
                val rem = src[row + max(0, x - r)]
                sr += ((add shr 16) and 255) - ((rem shr 16) and 255)
                sg += ((add shr 8) and 255) - ((rem shr 8) and 255)
                sb += (add and 255) - (rem and 255)
            }
        }
    }

    private fun blurCols(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int, x0: Int, x1: Int) {
        val div = 2 * r + 1
        for (x in x0 until x1) {
            var sr = 0; var sg = 0; var sb = 0
            for (i in -r..r) {
                val c = src[i.coerceIn(0, h - 1) * w + x]
                sr += (c shr 16) and 255; sg += (c shr 8) and 255; sb += c and 255
            }
            for (y in 0 until h) {
                dst[y * w + x] = (0xFF shl 24) or ((sr / div) shl 16) or ((sg / div) shl 8) or (sb / div)
                val add = src[min(h - 1, y + r + 1) * w + x]
                val rem = src[max(0, y - r) * w + x]
                sr += ((add shr 16) and 255) - ((rem shr 16) and 255)
                sg += ((add shr 8) and 255) - ((rem shr 8) and 255)
                sb += (add and 255) - (rem and 255)
            }
        }
    }
}

/** Random textures (grain, dirt) built from a fixed seed so preview and final result match. */
object Noise {
    /** Per-pixel-block grain in -1..1. [size] = block size in pixels. */
    fun grain(w: Int, h: Int, size: Int, seed: Long): FloatArray {
        val s = max(1, size)
        val gw = w / s + 2
        val gh = h / s + 2
        val rnd = java.util.Random(seed)
        val grid = FloatArray(gw * gh) { (rnd.nextGaussian() / 2.5).toFloat().coerceIn(-1f, 1f) }
        val out = FloatArray(w * h)
        for (y in 0 until h) for (x in 0 until w) out[y * w + x] = grid[(y / s) * gw + x / s]
        return out
    }

    /** Smooth cloudy field in 0..1 (random grid stretched with smooth blending). */
    fun field(w: Int, h: Int, cell: Int, seed: Long): FloatArray {
        val c = max(2, cell)
        val gw = w / c + 3
        val gh = h / c + 3
        val rnd = java.util.Random(seed)
        val grid = FloatArray(gw * gh) { rnd.nextFloat() }
        val out = FloatArray(w * h)
        for (y in 0 until h) {
            val gy = y / c.toFloat()
            val y0 = gy.toInt()
            val fy = Pix.smooth(0f, 1f, gy - y0)
            for (x in 0 until w) {
                val gx = x / c.toFloat()
                val x0 = gx.toInt()
                val fx = Pix.smooth(0f, 1f, gx - x0)
                val a = grid[y0 * gw + x0]; val b = grid[y0 * gw + x0 + 1]
                val d = grid[(y0 + 1) * gw + x0]; val e = grid[(y0 + 1) * gw + x0 + 1]
                out[y * w + x] = (a + (b - a) * fx) * (1 - fy) + (d + (e - d) * fx) * fy
            }
        }
        return out
    }
}
