package com.anygallery

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.media.FaceDetector
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Fx.kt - the picture effects (one function per Snapseed-style tool).
 * Every function:  takes a picture, returns a NEW picture (never changes the input),
 * and uses sizes relative to the picture (fractions of its short side), so the small live preview
 * and the full-size result look the same.
 * Honest note: these are our own approximations of Snapseed's look, not Google's exact algorithms.
 */

/** Tune settings, all -100..100. Used by Tune, Looks and Details (one shared engine). */
class Tn(
    var br: Float = 0f, var ct: Float = 0f, var sat: Float = 0f, var amb: Float = 0f,
    var hi: Float = 0f, var sh: Float = 0f, var warm: Float = 0f,
    var structure: Float = 0f, var sharp: Float = 0f
) {
    fun mix(k: Float) = Tn(br * k, ct * k, sat * k, amb * k, hi * k, sh * k, warm * k, structure * k, sharp * k)
}

object Fx {

    /** Mixes the original and the edited picture: k = 0 original, k = 1 fully edited (the Intensity slider). */
    fun blend(src: Bitmap, edited: Bitmap, k: Float): Bitmap {
        val w = src.width; val h = src.height
        val a = Pix.read(src); val b = Pix.read(edited)
        Par.rows(h) { y0, y1 ->
            for (i in y0 * w until y1 * w) {
                val p = a[i]; val q = b[i]
                b[i] = Pix.pack(
                    ((p shr 16) and 255) + (((q shr 16) and 255) - ((p shr 16) and 255)) * k,
                    ((p shr 8) and 255) + (((q shr 8) and 255) - ((p shr 8) and 255)) * k,
                    (p and 255) + ((q and 255) - (p and 255)) * k
                )
            }
        }
        return Pix.bitmap(b, w, h)
    }

    // ------------------------------------------------------------------ shared engine

    /**
     * Brightness, contrast, saturation, ambiance, highlights, shadows, warmth, structure, sharpening.
     * Ambiance/structure/sharpening are "local contrast": the pixel minus its blurred neighbourhood.
     */
    fun grade(src: Bitmap, t: Tn): Bitmap {
        val w = src.width
        val h = src.height
        val a = Pix.read(src)
        val m = min(w, h)
        val big = if (t.amb != 0f || t.structure != 0f) Pix.boxBlur(a, w, h, max(2, m / 30), 2) else null
        val small = if (t.sharp != 0f) Pix.boxBlur(a, w, h, max(1, m / 500), 1) else null
        val kBig = (t.structure * 1.5f + t.amb) / 100f
        val kSmall = t.sharp * 2f / 100f
        val ct = 1f + t.ct / 100f
        val brAdd = t.br * 1.28f
        val sat = 1f + t.sat / 100f + t.amb / 500f
        val wm = t.warm / 300f
        val shK = t.sh / 100f * 90f
        val hiK = t.hi / 100f * 90f
        val out = IntArray(a.size)
        Par.rows(h) { y0, y1 ->
            for (i in y0 * w until y1 * w) {
                val c = a[i]
                var r = ((c shr 16) and 255).toFloat()
                var g = ((c shr 8) and 255).toFloat()
                var b = (c and 255).toFloat()
                if (big != null) {
                    val bc = big[i]
                    r += (r - ((bc shr 16) and 255)) * kBig
                    g += (g - ((bc shr 8) and 255)) * kBig
                    b += (b - (bc and 255)) * kBig
                }
                if (small != null) {
                    val sc = small[i]
                    r += (r - ((sc shr 16) and 255)) * kSmall
                    g += (g - ((sc shr 8) and 255)) * kSmall
                    b += (b - (sc and 255)) * kSmall
                }
                val l = Pix.lum(r, g, b) / 255f
                val add = shK * (1f - l) * (1f - l) + hiK * l * l   // lift shadows / tame highlights
                r = (r + add - 128f) * ct + 128f + brAdd
                g = (g + add - 128f) * ct + 128f + brAdd
                b = (b + add - 128f) * ct + 128f + brAdd
                val gray = Pix.lum(r, g, b)
                r = (gray + (r - gray) * sat) * (1f + wm)
                g = gray + (g - gray) * sat
                b = (gray + (b - gray) * sat) * (1f - wm)
                out[i] = Pix.pack(r, g, b)
            }
        }
        return Pix.bitmap(out, w, h)
    }

    fun tune(src: Bitmap, t: SimpleTool) = grade(
        src, Tn(br = t.v(0).toFloat(), ct = t.v(1).toFloat(), sat = t.v(2).toFloat(), amb = t.v(3).toFloat(),
            hi = t.v(4).toFloat(), sh = t.v(5).toFloat(), warm = t.v(6).toFloat())
    )

    fun details(src: Bitmap, t: SimpleTool) = grade(src, Tn(structure = t.v(0).toFloat(), sharp = t.v(1).toFloat()))

    /**
     * One-tap "Auto": stretches the tones so the darkest 0.5 % become black and the lightest 0.5 % white,
     * nudges the overall brightness towards a pleasant middle, and adds a little colour.
     * v(0) = strength (how much of the correction is used), v(1) = colour boost.
     */
    fun auto(src: Bitmap, t: SimpleTool): Bitmap? {
        val k = t.v(0) / 100f
        if (k == 0f) return null
        val w = src.width; val h = src.height
        val a = Pix.read(src)
        val hist = IntArray(256)
        val step = maxOf(1, a.size / 400000)            // a sample is enough for the histogram
        var n = 0
        var i = 0
        while (i < a.size) {
            val p = a[i]
            hist[((((p shr 16) and 255) * 77 + ((p shr 8) and 255) * 151 + (p and 255) * 28) shr 8).coerceIn(0, 255)]++
            n++; i += step
        }
        var acc = 0; var lo = 0
        while (lo < 254 && acc + hist[lo] < n * 0.005) { acc += hist[lo]; lo++ }
        acc = 0; var hi = 255
        while (hi > lo + 8 && acc + hist[hi] < n * 0.005) { acc += hist[hi]; hi-- }
        var mean = 0.0
        for (v in 0..255) mean += hist[v] * ((v - lo).toDouble() / (hi - lo)).coerceIn(0.0, 1.0)
        mean /= n
        val gamma = if (mean in 0.03..0.97) (Math.log(0.46) / Math.log(mean)).coerceIn(0.6, 1.6) else 1.0
        val lut = IntArray(256) { v ->
            val x = ((v - lo).toDouble() / (hi - lo)).coerceIn(0.0, 1.0)
            val y = Math.pow(x, gamma) * 255.0
            (v * (1f - k) + y * k).toInt().coerceIn(0, 255)
        }
        val sat = 1f + 0.6f * (t.v(1) / 100f) * k
        Par.rows(h) { y0, y1 ->
            for (idx in y0 * w until y1 * w) {
                val p = a[idx]
                var r = lut[(p shr 16) and 255].toFloat(); var g = lut[(p shr 8) and 255].toFloat(); var b = lut[p and 255].toFloat()
                val l = Pix.lum(r, g, b)
                r = l + (r - l) * sat; g = l + (g - l) * sat; b = l + (b - l) * sat
                a[idx] = Pix.pack(r, g, b)
            }
        }
        return Pix.bitmap(a, w, h)
    }

    val lookNames = listOf(
        "Original", "Portrait", "Smooth", "Pop", "Accentuate", "Faded Glow",
        "Morning", "Bright", "Fine Art", "Push", "Structure", "Silhouette"
    )
    private val lookPresets = listOf(
        Tn(),
        Tn(br = 8f, ct = -8f, sat = -5f, amb = 15f, warm = 10f),
        Tn(br = 5f, ct = -15f, structure = -40f),
        Tn(br = 5f, ct = 25f, sat = 30f, amb = 20f),
        Tn(ct = 15f, sat = 15f, amb = 10f, structure = 50f),
        Tn(br = 15f, ct = -20f, sat = -15f, sh = 40f, hi = -20f, warm = 10f),
        Tn(br = 10f, ct = -5f, sat = 10f, hi = -15f, warm = 30f),
        Tn(br = 20f, ct = 10f, sat = 15f, sh = 30f),
        Tn(ct = 30f, sat = -40f, warm = 5f, structure = 40f),
        Tn(br = -5f, ct = 35f, sat = 45f, structure = 20f),
        Tn(ct = 10f, structure = 80f, sharp = 30f),
        Tn(br = -30f, ct = 40f, sat = -10f, hi = -20f, sh = -60f)
    )

    fun looks(src: Bitmap, t: SimpleTool): Bitmap? {
        val k = t.v(0) / 100f
        if (t.c(0) == 0 || k == 0f) return null
        return grade(src, lookPresets[t.c(0)].mix(k))
    }

    // ------------------------------------------------------------------ white balance

    fun whiteBalance(src: Bitmap, t: SimpleTool): Bitmap {
        val w = src.width; val h = src.height
        val a = Pix.read(src)
        var gr = 1f; var gg = 1f; var gb = 1f
        if (t.c(0) == 1) { // "Auto": make the average colour neutral grey (grey-world method)
            var sr = 0L; var sg = 0L; var sb = 0L
            for (c in a) { sr += (c shr 16) and 255; sg += (c shr 8) and 255; sb += c and 255 }
            val n = a.size.toFloat()
            val mr = sr / n; val mg = sg / n; val mb = sb / n
            val avg = (mr + mg + mb) / 3f
            gr = avg / max(1f, mr); gg = avg / max(1f, mg); gb = avg / max(1f, mb)
        }
        val tk = t.v(0) / 250f      // temperature: + = warmer
        val tn = t.v(1) / 300f      // tint: + = magenta, - = green
        val out = IntArray(a.size)
        Par.rows(h) { y0, y1 ->
            for (i in y0 * w until y1 * w) {
                val c = a[i]
                val r = ((c shr 16) and 255) * gr * (1f + tk + tn / 2f)
                val g = ((c shr 8) and 255) * gg * (1f - tn)
                val b = (c and 255) * gb * (1f - tk + tn / 2f)
                out[i] = Pix.pack(r, g, b)
            }
        }
        return Pix.bitmap(out, w, h)
    }

    // ------------------------------------------------------------------ vignette / lens blur

    fun vignette(src: Bitmap, t: SimpleTool): Bitmap {
        val w = src.width; val h = src.height
        val a = Pix.read(src)
        val cx = t.px * w; val cy = t.py * h
        val maxD = hypot(max(cx, w - cx), max(cy, h - cy))
        val outer = t.v(0) / 100f; val inner = t.v(1) / 100f
        val r0 = t.v(2) / 100f * 0.7f
        val out = IntArray(a.size)
        Par.rows(h) { y0, y1 ->
            for (y in y0 until y1) for (x in 0 until w) {
                val i = y * w + x
                val d = hypot(x - cx, y - cy) / maxD
                val f = inner + (outer - inner) * Pix.smooth(r0, r0 + 0.6f, d)
                val k = 1f + f
                val c = a[i]
                out[i] = Pix.pack(((c shr 16) and 255) * k, ((c shr 8) and 255) * k, (c and 255) * k)
            }
        }
        return Pix.bitmap(out, w, h)
    }

    fun lensBlur(src: Bitmap, t: SimpleTool): Bitmap {
        val w = src.width; val h = src.height
        val a = Pix.read(src)
        val m = min(w, h)
        val blurred = Pix.boxBlur(a, w, h, max(2, (t.v(0) / 100f * m / 20f).toInt()), 3)
        val cx = t.px * w; val cy = t.py * h
        val size = t.v(2) / 100f * 0.6f + 0.05f           // sharp area size (fraction)
        val trans = t.v(1) / 100f * 0.6f + 0.05f           // how soft the transition is
        val linear = t.c(0) == 1
        val out = IntArray(a.size)
        Par.rows(h) { y0, y1 ->
            for (y in y0 until y1) for (x in 0 until w) {
                val i = y * w + x
                val d = if (linear) abs(y - cy) / h else hypot((x - cx) / m, (y - cy) / m)
                val k = Pix.smooth(size, size + trans, d)
                val p = a[i]; val q = blurred[i]
                val r = ((p shr 16) and 255) + (((q shr 16) and 255) - ((p shr 16) and 255)) * k
                val g = ((p shr 8) and 255) + (((q shr 8) and 255) - ((p shr 8) and 255)) * k
                val b = (p and 255) + ((q and 255) - (p and 255)) * k
                out[i] = Pix.pack(r, g, b)
            }
        }
        return Pix.bitmap(out, w, h)
    }

    // ------------------------------------------------------------------ glow / tonal contrast / hdr / drama

    /** Glamour Glow: a soft blurred copy blended on top with "screen" (brightens, dreamy). */
    fun glow(src: Bitmap, t: SimpleTool): Bitmap {
        val w = src.width; val h = src.height
        val a = Pix.read(src)
        val bl = Pix.boxBlur(a, w, h, max(2, min(w, h) / 25), 3)
        val amt = t.v(0) / 100f
        val sat = 1f + t.v(1) / 100f
        val wm = t.v(2) / 300f
        val out = IntArray(a.size)
        Par.rows(h) { y0, y1 ->
            for (i in y0 * w until y1 * w) {
                val p = a[i]; val q = bl[i]
                var r = ((p shr 16) and 255).toFloat(); var g = ((p shr 8) and 255).toFloat(); var b = (p and 255).toFloat()
                val qr = (q shr 16) and 255; val qg = (q shr 8) and 255; val qb = q and 255
                r += (255f - (255f - r) * (255f - qr) / 255f - r) * amt
                g += (255f - (255f - g) * (255f - qg) / 255f - g) * amt
                b += (255f - (255f - b) * (255f - qb) / 255f - b) * amt
                val gray = Pix.lum(r, g, b)
                out[i] = Pix.pack((gray + (r - gray) * sat) * (1f + wm), gray + (g - gray) * sat, (gray + (b - gray) * sat) * (1f - wm))
            }
        }
        return Pix.bitmap(out, w, h)
    }

    /** Tonal Contrast: local contrast, separately for dark, middle and bright tones. */
    fun tonalContrast(src: Bitmap, t: SimpleTool): Bitmap {
        val w = src.width; val h = src.height
        val a = Pix.read(src)
        val bl = Pix.boxBlur(a, w, h, max(3, min(w, h) / 12), 2)
        val kh = t.v(0) / 50f; val km = t.v(1) / 50f; val kl = t.v(2) / 50f
        val out = IntArray(a.size)
        Par.rows(h) { y0, y1 ->
            for (i in y0 * w until y1 * w) {
                val p = a[i]; val q = bl[i]
                val r = ((p shr 16) and 255).toFloat(); val g = ((p shr 8) and 255).toFloat(); val b = (p and 255).toFloat()
                val l = Pix.lum(r, g, b) / 255f
                val k = kh * Pix.smooth(0.5f, 1f, l) + kl * (1f - Pix.smooth(0f, 0.5f, l)) + km * (1f - min(1f, abs(l - 0.5f) * 2f))
                out[i] = Pix.pack(r + (r - ((q shr 16) and 255)) * k, g + (g - ((q shr 8) and 255)) * k, b + (b - (q and 255)) * k)
            }
        }
        return Pix.bitmap(out, w, h)
    }

    /** Shared "punchy local contrast" engine used by HDR Scape and Drama. */
    private fun enhance(
        src: Bitmap, kBig: Float, kFine: Float, lift: Float, sat: Float, ct: Float, bright: Float, vig: Float
    ): Bitmap {
        val w = src.width; val h = src.height
        val a = Pix.read(src)
        val m = min(w, h)
        val big = Pix.boxBlur(a, w, h, max(3, m / 12), 2)
        val fine = Pix.boxBlur(a, w, h, max(1, m / 100), 1)
        val lut = FloatArray(256) { 255f * (it / 255f).pow(1f - lift * 0.4f) }   // lifts dark tones
        val out = IntArray(a.size)
        val cx = w / 2f; val cy = h / 2f; val md = hypot(cx, cy)
        Par.rows(h) { y0, y1 ->
            for (y in y0 until y1) for (x in 0 until w) {
                val i = y * w + x
                val p = a[i]; val q = big[i]; val f = fine[i]
                var r = ((p shr 16) and 255) + (((p shr 16) and 255) - ((q shr 16) and 255)) * kBig + (((p shr 16) and 255) - ((f shr 16) and 255)) * kFine
                var g = ((p shr 8) and 255) + (((p shr 8) and 255) - ((q shr 8) and 255)) * kBig + (((p shr 8) and 255) - ((f shr 8) and 255)) * kFine
                var b = (p and 255) + ((p and 255) - (q and 255)) * kBig + ((p and 255) - (f and 255)) * kFine
                r = lut[Pix.c8(r)]; g = lut[Pix.c8(g)]; b = lut[Pix.c8(b)]
                val gray = Pix.lum(r, g, b)
                val v = 1f - vig * Pix.smooth(0.3f, 1f, hypot(x - cx, y - cy) / md)
                r = ((gray + (r - gray) * sat - 128f) * ct + 128f + bright) * v
                g = ((gray + (g - gray) * sat - 128f) * ct + 128f + bright) * v
                b = ((gray + (b - gray) * sat - 128f) * ct + 128f + bright) * v
                out[i] = Pix.pack(r, g, b)
            }
        }
        return Pix.bitmap(out, w, h)
    }

    fun hdr(src: Bitmap, t: SimpleTool): Bitmap {
        val s = t.v(0) / 100f
        val style = floatArrayOf(1f, 0.6f, 0.8f, 1.5f)[t.c(0)]          // Nature, People, Fine, Strong
        return enhance(src, s * 1.0f * style, s * (if (t.c(0) == 2) 1.4f else 0.7f), s, 1f + t.v(2) / 100f + s * 0.2f * style, 1f, t.v(1) * 1.28f, 0f)
    }

    fun drama(src: Bitmap, t: SimpleTool): Bitmap {
        val s = t.v(0) / 100f
        val st = t.c(0)                                                   // Drama1, Drama2, Bright1, Bright2, Dark1, Dark2
        val bright = floatArrayOf(0f, -8f, 25f, 15f, -25f, -35f)[st]
        val vig = if (st >= 4) 0.35f else 0f
        val k = if (st % 2 == 0) 1.2f else 1.8f
        return enhance(src, s * k, s * 0.5f, 0f, 1f + t.v(1) / 100f - s * 0.3f, 1f + s * 0.25f, bright, vig)
    }

    // ------------------------------------------------------------------ film / texture looks

    /** Style colour tuples: red,green,blue multipliers, then adds, saturation, contrast. */
    private val tints = listOf(
        floatArrayOf(1.10f, 0.95f, 0.70f, 10f, 5f, -10f, 0.6f, 0.95f),   // Sepia
        floatArrayOf(1.05f, 1.00f, 0.85f, 25f, 15f, 5f, 0.7f, 0.85f),    // Faded
        floatArrayOf(1.10f, 1.00f, 1.20f, 0f, 0f, 10f, 1.1f, 1.10f),     // Cross
        floatArrayOf(1.15f, 1.00f, 0.90f, 0f, 5f, 10f, 1.0f, 1.10f),     // Teal
        floatArrayOf(0.90f, 1.00f, 1.10f, 15f, 15f, 25f, 0.7f, 0.90f),   // Cool
        floatArrayOf(0.95f, 1.10f, 0.90f, 5f, 10f, 0f, 0.8f, 0.95f),     // Green
        floatArrayOf(1.10f, 0.90f, 1.10f, 10f, 0f, 10f, 0.9f, 1.00f),    // Rose
        floatArrayOf(1.20f, 1.05f, 0.70f, 15f, 10f, -5f, 0.9f, 1.05f),   // Gold
        floatArrayOf(1.00f, 1.00f, 1.00f, 20f, 20f, 20f, 0.2f, 0.90f)    // Mono
    )
    val tintNames = listOf("Sepia", "Faded", "Cross", "Teal", "Cool", "Green", "Rose", "Gold", "Mono")

    private fun tintAll(
        a: IntArray, w: Int, h: Int, style: FloatArray, strength: Float, bright: Float, satExtra: Float,
        grain: FloatArray?, grainAmt: Float, vig: Float
    ): IntArray {
        val out = IntArray(a.size)
        val cx = w / 2f; val cy = h / 2f; val md = hypot(cx, cy)
        Par.rows(h) { y0, y1 ->
            for (y in y0 until y1) for (x in 0 until w) {
                val i = y * w + x
                val c = a[i]
                val r0 = ((c shr 16) and 255).toFloat(); val g0 = ((c shr 8) and 255).toFloat(); val b0 = (c and 255).toFloat()
                val gray = Pix.lum(r0, g0, b0)
                val s = style[6] + satExtra
                var r = (gray + (r0 - gray) * s) * style[0] + style[3]
                var g = (gray + (g0 - gray) * s) * style[1] + style[4]
                var b = (gray + (b0 - gray) * s) * style[2] + style[5]
                r = (r - 128f) * style[7] + 128f; g = (g - 128f) * style[7] + 128f; b = (b - 128f) * style[7] + 128f
                r = r0 + (r - r0) * strength + bright; g = g0 + (g - g0) * strength + bright; b = b0 + (b - b0) * strength + bright
                if (grain != null) { val n = grain[i] * grainAmt; r += n; g += n; b += n }
                val v = 1f - vig * Pix.smooth(0.35f, 1f, hypot(x - cx, y - cy) / md)
                out[i] = Pix.pack(r * v, g * v, b * v)
            }
        }
        return out
    }

    fun vintage(src: Bitmap, t: SimpleTool): Bitmap {
        val w = src.width; val h = src.height
        var a = Pix.read(src)
        val blur = t.v(3) / 100f
        if (blur > 0f) { // blur only toward the edges (old-lens look)
            val bl = Pix.boxBlur(a, w, h, max(2, (blur * min(w, h) / 25f).toInt()), 2)
            val cx = w / 2f; val cy = h / 2f; val md = hypot(cx, cy)
            val mixed = IntArray(a.size)
            Par.rows(h) { y0, y1 ->
                for (y in y0 until y1) for (x in 0 until w) {
                    val i = y * w + x
                    val k = Pix.smooth(0.35f, 1f, hypot(x - cx, y - cy) / md)
                    val p = a[i]; val q = bl[i]
                    mixed[i] = Pix.pack(
                        ((p shr 16) and 255) + (((q shr 16) and 255) - ((p shr 16) and 255)) * k,
                        ((p shr 8) and 255) + (((q shr 8) and 255) - ((p shr 8) and 255)) * k,
                        (p and 255) + ((q and 255) - (p and 255)) * k
                    )
                }
            }
            a = mixed
        }
        return Pix.bitmap(tintAll(a, w, h, tints[t.c(0)], t.v(2) / 100f, t.v(0) * 1.28f, t.v(1) / 100f, null, 0f, t.v(4) / 100f), w, h)
    }

    fun grain(src: Bitmap, t: SimpleTool): Bitmap {
        val w = src.width; val h = src.height
        val a = Pix.read(src)
        val size = max(1, (t.v(1) / 100f * min(w, h) / 250f).toInt() + 1)
        val g = Noise.grain(w, h, size, 7L)
        val amt = t.v(0) / 100f * 60f * floatArrayOf(0.6f, 1f, 1.5f)[t.c(0)]
        val out = IntArray(a.size)
        Par.rows(h) { y0, y1 ->
            for (i in y0 * w until y1 * w) {
                val c = a[i]
                val l = Pix.lum(((c shr 16) and 255).toFloat(), ((c shr 8) and 255).toFloat(), (c and 255).toFloat()) / 255f
                val n = g[i] * amt * (1f - abs(l - 0.5f))      // grain is strongest in mid tones, like film
                out[i] = Pix.pack(((c shr 16) and 255) + n, ((c shr 8) and 255) + n, (c and 255) + n)
            }
        }
        return Pix.bitmap(out, w, h)
    }

    /** Noir: black & white with film-style tone curves, fade and grain. */
    fun noir(src: Bitmap, t: SimpleTool): Bitmap {
        val w = src.width; val h = src.height
        val a = Pix.read(src)
        val st = t.c(0)                                            // Classic, Wash, Dark, Light
        val ct = floatArrayOf(1.35f, 1.0f, 1.5f, 1.15f)[st]
        val shift = floatArrayOf(0f, 15f, -25f, 25f)[st] + t.v(1) * 1.28f
        val fade = t.v(2) / 100f * 70f
        val g = Noise.grain(w, h, max(1, min(w, h) / 600), 11L)
        val ga = t.v(3) / 100f * 50f
        val k = t.v(0) / 100f
        val out = IntArray(a.size)
        Par.rows(h) { y0, y1 ->
            for (i in y0 * w until y1 * w) {
                val c = a[i]
                val r = ((c shr 16) and 255).toFloat(); val gg = ((c shr 8) and 255).toFloat(); val b = (c and 255).toFloat()
                var l = Pix.lum(r, gg, b)
                l = (l - 128f) * ct + 128f + shift
                l = fade + l * (255f - fade) / 255f + g[i] * ga
                out[i] = Pix.pack(r + (l - r) * k, gg + (l - gg) * k, b + (l - b) * k)
            }
        }
        return Pix.bitmap(out, w, h)
    }

    fun blackWhite(src: Bitmap, t: SimpleTool): Bitmap {
        val w = src.width; val h = src.height
        val a = Pix.read(src)
        // channel mixes: Neutral, Contrast, Bright, Dark, Red filter, Green filter, Blue filter
        val mix = arrayOf(
            floatArrayOf(0.299f, 0.587f, 0.114f), floatArrayOf(0.299f, 0.587f, 0.114f), floatArrayOf(0.35f, 0.5f, 0.15f),
            floatArrayOf(0.25f, 0.55f, 0.2f), floatArrayOf(0.8f, 0.15f, 0.05f), floatArrayOf(0.2f, 0.7f, 0.1f), floatArrayOf(0.1f, 0.2f, 0.7f)
        )[t.c(0)]
        val styleCt = floatArrayOf(1f, 1.3f, 1f, 1.1f, 1f, 1f, 1f)[t.c(0)]
        val styleBr = floatArrayOf(0f, 0f, 25f, -25f, 0f, 0f, 0f)[t.c(0)]
        val ct = styleCt * (1f + t.v(1) / 100f)
        val br = styleBr + t.v(0) * 1.28f
        val g = Noise.grain(w, h, max(1, min(w, h) / 600), 13L)
        val ga = t.v(2) / 100f * 50f
        val out = IntArray(a.size)
        Par.rows(h) { y0, y1 ->
            for (i in y0 * w until y1 * w) {
                val c = a[i]
                var l = mix[0] * ((c shr 16) and 255) + mix[1] * ((c shr 8) and 255) + mix[2] * (c and 255)
                l = (l - 128f) * ct + 128f + br + g[i] * ga
                out[i] = Pix.pack(l, l, l)
            }
        }
        return Pix.bitmap(out, w, h)
    }

    /** Grunge: rough texture, scratches and moody colour. */
    fun grunge(src: Bitmap, t: SimpleTool): Bitmap {
        val w = src.width; val h = src.height
        val m = min(w, h)
        val a = Pix.read(src)
        val tex = Noise.field(w, h, max(4, m / 8), 21L + t.c(0))
        val tex2 = Noise.field(w, h, max(2, m / 40), 33L + t.c(0))
        val tint = arrayOf(floatArrayOf(1f, 0.95f, 0.8f), floatArrayOf(0.85f, 1f, 0.9f), floatArrayOf(0.9f, 0.9f, 1.1f), floatArrayOf(1.1f, 0.85f, 0.85f))[t.c(0)]
        val k = t.v(2) / 100f
        val sat = 1f + t.v(3) / 100f
        val ct = 1f + t.v(1) / 100f
        val br = t.v(0) * 1.28f
        val out = IntArray(a.size)
        Par.rows(h) { y0, y1 ->
            for (i in y0 * w until y1 * w) {
                val c = a[i]
                val r0 = ((c shr 16) and 255).toFloat(); val g0 = ((c shr 8) and 255).toFloat(); val b0 = (c and 255).toFloat()
                val gray = Pix.lum(r0, g0, b0)
                val n = ((tex[i] - 0.5f) * 1.2f + (tex2[i] - 0.5f) * 0.8f) * 140f * k    // dirt: dark and light blotches
                val r = ((gray + (r0 - gray) * sat) * tint[0] + n - 128f) * ct + 128f + br
                val g = ((gray + (g0 - gray) * sat) * tint[1] + n - 128f) * ct + 128f + br
                val b = ((gray + (b0 - gray) * sat) * tint[2] + n - 128f) * ct + 128f + br
                out[i] = Pix.pack(r, g, b)
            }
        }
        val bmp = Pix.bitmap(out, w, h)
        val c = Canvas(bmp)
        scratches(c, w, h, (k * 40).toInt(), 5L)
        return bmp
    }

    /** Draws thin vertical scratches and dust specks (used by Grunge and Retrolux). */
    private fun scratches(c: Canvas, w: Int, h: Int, count: Int, seed: Long) {
        val rnd = java.util.Random(seed)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = max(1f, w / 1500f) }
        repeat(count) {
            val x = rnd.nextFloat() * w
            val y = rnd.nextFloat() * h
            val len = rnd.nextFloat() * h * 0.5f
            p.color = Color.argb(30 + rnd.nextInt(60), 255, 255, 255)
            c.drawLine(x, y, x + rnd.nextFloat() * 6f - 3f, y + len, p)
            p.color = Color.argb(60, 0, 0, 0)
            c.drawCircle(rnd.nextFloat() * w, rnd.nextFloat() * h, 1f + rnd.nextFloat() * w / 600f, p)
        }
    }

    /** Retrolux: old-camera colour, light leaks, scratches, grain. */
    fun retrolux(src: Bitmap, t: SimpleTool): Bitmap {
        val w = src.width; val h = src.height
        val a = Pix.read(src)
        val styleIdx = intArrayOf(0, 1, 2, 7)[t.c(0)]                   // Sepia, Faded, Cross, Gold
        val g = Noise.grain(w, h, max(1, min(w, h) / 500), 17L)
        val bmp = Pix.bitmap(tintAll(a, w, h, tints[styleIdx], 0.9f, t.v(0) * 1.28f, t.v(1) / 100f, g, 18f, 0.35f), w, h)
        val c = Canvas(bmp)
        val rnd = java.util.Random(t.v(4).toLong() * 101L + 3L)       // "Seed" slider = different leaks
        val leak = t.v(3) / 100f
        if (leak > 0f) {
            repeat(2) {
                val lx = if (rnd.nextBoolean()) -w * 0.1f else w * 1.1f
                val ly = rnd.nextFloat() * h
                val col = intArrayOf(0xFFFF7A29.toInt(), 0xFFFF3C78.toInt(), 0xFFFFC83C.toInt())[rnd.nextInt(3)]
                val shader = RadialGradient(lx, ly, max(w, h) * 0.6f, intArrayOf(col, Color.TRANSPARENT), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)
                val p = Paint().apply { this.shader = shader; alpha = (leak * 230).toInt(); xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN) }
                c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
            }
        }
        scratches(c, w, h, (t.v(2) * 0.6f).toInt(), rnd.nextLong())
        return bmp
    }

    // ------------------------------------------------------------------ geometry / canvas tools

    private fun filled(src: Bitmap, nw: Int, nh: Int, mode: Int): Bitmap {
        // mode 0 smart (blurred stretched copy), 1 black, 2 white
        if (mode != 0) {
            val b = Bitmap.createBitmap(nw, nh, Bitmap.Config.ARGB_8888)
            Canvas(b).drawColor(if (mode == 1) Color.BLACK else Color.WHITE)
            return b
        }
        val sw = max(8, nw / 10); val sh = max(8, nh / 10)
        val small = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888)
        val k = max(sw / src.width.toFloat(), sh / src.height.toFloat())
        val dw = src.width * k; val dh = src.height * k
        Canvas(small).drawBitmap(src, null, RectF((sw - dw) / 2f, (sh - dh) / 2f, (sw + dw) / 2f, (sh + dh) / 2f), Paint(Paint.FILTER_BITMAP_FLAG))
        val bl = Pix.bitmap(Pix.boxBlur(Pix.read(small), sw, sh, max(1, sw / 15), 3), sw, sh)
        return Bitmap.createScaledBitmap(bl, nw, nh, true)
    }

    /** Expand: make the canvas bigger and fill the new area (smart blur, black, white or mirrored edges). */
    fun expand(src: Bitmap, t: SimpleTool): Bitmap? {
        val w = src.width; val h = src.height
        val l = (t.v(2) / 100f * w).toInt(); val r = (t.v(3) / 100f * w).toInt()
        val tp = (t.v(0) / 100f * h).toInt(); val bt = (t.v(1) / 100f * h).toInt()
        if (l + r + tp + bt == 0) return null
        val nw = w + l + r; val nh = h + tp + bt
        val mode = t.c(0)
        val out = if (mode == 3) Bitmap.createBitmap(nw, nh, Bitmap.Config.ARGB_8888) else filled(src, nw, nh, mode)
        val c = Canvas(out)
        if (mode == 3) { // mirror: draw flipped copies around the picture
            val p = Paint(Paint.FILTER_BITMAP_FLAG)
            for (ix in -1..1) for (iy in -1..1) {
                val m = Matrix()
                m.postScale(if (ix == 0) 1f else -1f, if (iy == 0) 1f else -1f)
                m.postTranslate(l + (if (ix == 0) 0f else if (ix < 0) 0f else 2f * w), tp + (if (iy == 0) 0f else if (iy < 0) 0f else 2f * h))
                c.drawBitmap(src, m, p)
            }
        }
        c.drawBitmap(src, l.toFloat(), tp.toFloat(), null)
        return out
    }

    /** Perspective: tilt vertically / horizontally, rotate and scale; empty corners get the Fill. */
    fun perspective(src: Bitmap, t: SimpleTool): Bitmap? {
        if (t.vals.indices.all { t.vals[it] == t.sliders[it].def }) return null
        val w = src.width.toFloat(); val h = src.height.toFloat()
        val v = t.v(0) / 100f; val hz = t.v(1) / 100f
        val ti = max(0f, v) * 0.25f * w; val bi = max(0f, -v) * 0.25f * w
        val li = max(0f, hz) * 0.25f * h; val ri = max(0f, -hz) * 0.25f * h
        val from = floatArrayOf(0f, 0f, w, 0f, w, h, 0f, h)
        val to = floatArrayOf(ti, li, w - ti, ri, w - bi, h - ri, bi, h - li)
        val m = Matrix()
        if (!m.setPolyToPoly(from, 0, to, 0, 4)) return null
        m.postRotate(t.v(2).toFloat(), w / 2f, h / 2f)
        val s = t.v(3) / 100f
        m.postScale(s, s, w / 2f, h / 2f)
        val out = filled(src, src.width, src.height, t.c(0))
        Canvas(out).drawBitmap(src, m, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        return out
    }

    /** Straighten: rotate a little and zoom just enough that no empty corners show. */
    fun straighten(src: Bitmap, degrees: Float): Bitmap {
        val w = src.width.toFloat(); val h = src.height.toFloat()
        val rad = Math.toRadians(abs(degrees).toDouble())
        val k = (cos(rad) + sin(rad) * max(w / h, h / w)).toFloat()
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val m = Matrix()
        m.postRotate(degrees, w / 2f, h / 2f)
        m.postScale(k, k, w / 2f, h / 2f)
        Canvas(out).drawBitmap(src, m, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        return out
    }

    private val frameColors = intArrayOf(0xFFFFFFFF.toInt(), 0xFF000000.toInt(), 0xFFF5EEDC.toInt(), 0xFF888888.toInt())

    /** Frames: Simple, Polaroid (thicker bottom), Rounded, Double line. */
    fun frames(src: Bitmap, t: SimpleTool): Bitmap? {
        val bw = (t.v(0) / 100f * min(src.width, src.height)).toInt()
        if (bw <= 0) return null
        val shape = t.c(0)
        val color = frameColors[t.c(1)]
        val bottom = if (shape == 1) bw * 3 else bw
        val out = Bitmap.createBitmap(src.width + 2 * bw, src.height + bw + bottom, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(color)
        if (shape == 2) {
            c.save()
            val path = Path().apply { addRoundRect(RectF(bw.toFloat(), bw.toFloat(), (bw + src.width).toFloat(), (bw + src.height).toFloat()), bw.toFloat(), bw.toFloat(), Path.Direction.CW) }
            c.clipPath(path)
            c.drawBitmap(src, bw.toFloat(), bw.toFloat(), null)
            c.restore()
        } else {
            c.drawBitmap(src, bw.toFloat(), bw.toFloat(), null)
        }
        if (shape == 3) { // thin inner line
            val p = Paint().apply { style = Paint.Style.STROKE; strokeWidth = max(2f, bw / 12f); this.color = if (color == 0xFF000000.toInt()) Color.WHITE else Color.BLACK }
            val o = bw / 2f
            c.drawRect(o, o, out.width - o, out.height - o, p)
        }
        return out
    }

    /** Double Exposure: blend a second photo on top. */
    fun doubleExposure(src: Bitmap, t: SimpleTool, second: Bitmap?): Bitmap? {
        if (second == null) return null
        val out = src.copy(Bitmap.Config.ARGB_8888, true)
        val c = Canvas(out)
        val k = max(src.width / second.width.toFloat(), src.height / second.height.toFloat()) * t.v(1) / 100f
        val dw = second.width * k; val dh = second.height * k
        val ox = t.v(2) / 100f * src.width / 2f; val oy = t.v(3) / 100f * src.height / 2f
        val rect = RectF((src.width - dw) / 2f + ox, (src.height - dh) / 2f + oy, (src.width + dw) / 2f + ox, (src.height + dh) / 2f + oy)
        val mode = arrayOf(null, PorterDuff.Mode.LIGHTEN, PorterDuff.Mode.DARKEN, PorterDuff.Mode.MULTIPLY, PorterDuff.Mode.SCREEN, PorterDuff.Mode.OVERLAY, PorterDuff.Mode.ADD)[t.c(0)]
        val p = Paint(Paint.FILTER_BITMAP_FLAG).apply {
            alpha = (t.v(0) * 2.55f).toInt()
            if (mode != null) xfermode = PorterDuffXfermode(mode)
        }
        c.drawBitmap(second, null, rect, p)
        return out
    }

    // ------------------------------------------------------------------ face enhance

    /**
     * Face Enhance: finds faces (Android's built-in FaceDetector), then smooths skin, brightens the face
     * and makes the eyes clearer. If no face is found the picture is returned unchanged.
     */
    fun faceEnhance(src: Bitmap, t: SimpleTool): Bitmap? {
        val w = src.width; val h = src.height
        val sc = min(1f, 480f / max(w, h))
        val dw = max(2, (w * sc).toInt()) and 1.inv()
        val dh = max(2, (h * sc).toInt())
        val small = Bitmap.createScaledBitmap(src, dw, dh, true).copy(Bitmap.Config.RGB_565, false) ?: return null
        val faces = arrayOfNulls<FaceDetector.Face>(5)
        val n = try { FaceDetector(dw, dh, 5).findFaces(small, faces) } catch (e: Exception) { 0 }
        if (n == 0) return null
        val a = Pix.read(src)
        val bl = Pix.boxBlur(a, w, h, max(2, min(w, h) / 120), 2)
        val out = a.copyOf()
        val smooth = t.v(0) / 100f; val eyeAmt = t.v(1) / 100f; val spot = t.v(2) / 100f
        for (fi in 0 until n) {
            val f = faces[fi] ?: continue
            val mid = PointF(); f.getMidPoint(mid)
            val d = f.eyesDistance() / sc
            val mx = mid.x / sc; val my = mid.y / sc
            val cx = mx; val cy = my + d * 0.35f
            val rx = d * 1.5f; val ry = d * 1.9f
            val x0 = max(0, (cx - rx).toInt()); val x1 = min(w - 1, (cx + rx).toInt())
            val y0 = max(0, (cy - ry).toInt()); val y1 = min(h - 1, (cy + ry).toInt())
            for (y in y0..y1) for (x in x0..x1) {
                val dx = (x - cx) / rx; val dy = (y - cy) / ry
                val dd = dx * dx + dy * dy
                if (dd >= 1f) continue
                val i = y * w + x
                val p = a[i]
                var r = ((p shr 16) and 255).toFloat(); var g = ((p shr 8) and 255).toFloat(); var b = (p and 255).toFloat()
                val face = 1f - Pix.smooth(0.5f, 1f, dd)
                // skin test in YCbCr so eyes, lips and hair are not smoothed
                val cb = 128f - 0.169f * r - 0.331f * g + 0.5f * b
                val cr = 128f + 0.5f * r - 0.419f * g - 0.081f * b
                val skin = if (cb in 77f..127f && cr in 133f..173f) 1f else 0f
                val q = bl[i]
                val k = face * skin * smooth * 0.85f
                r += (((q shr 16) and 255) - r) * k; g += (((q shr 8) and 255) - g) * k; b += ((q and 255) - b) * k
                val lift = face * spot * 35f
                r += lift; g += lift; b += lift
                for (side in intArrayOf(-1, 1)) {                 // both eyes
                    val ed = hypot(x - (mx + side * d / 2f), y - my) / (d * 0.28f)
                    if (ed < 1f) {
                        val ew = (1f - ed) * eyeAmt
                        r += (r - ((q shr 16) and 255)) * ew * 2f + ew * 25f
                        g += (g - ((q shr 8) and 255)) * ew * 2f + ew * 25f
                        b += (b - (q and 255)) * ew * 2f + ew * 25f
                    }
                }
                out[i] = Pix.pack(r, g, b)
            }
        }
        return Pix.bitmap(out, w, h)
    }
}
