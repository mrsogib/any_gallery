package com.anygallery

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import kotlin.math.min

/** Icon ids. WHY drawn in code: no image files and no library; each icon is a few lines. */
object Ic {
    const val BACK = 0; const val MORE = 1; const val SHARE = 2; const val EDIT = 3; const val DELETE = 4
    const val HEART = 5; const val HEART_FILL = 6; const val INFO = 7; const val CUT = 8; const val PLAY = 9
    const val PAUSE = 10; const val VOLUME = 11; const val SUN = 12; const val SORT = 13; const val FOLDER = 14
    const val FOLDER_PLUS = 15; const val COPY = 16; const val MOVE = 17; const val CHECK_CIRCLE = 18
    const val CLOSE = 19; const val UNDO = 20; const val REDO = 21; const val CHECK = 22; const val EYE = 23
    const val GRID = 24; const val SEARCH = 25; const val PENCIL = 26; const val IMAGE = 27; const val SLIDESHOW = 28
}

/** A 24 x 24 line icon scaled to its bounds. */
class IconDrawable(private val kind: Int, private val color: Int) : Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    private fun stroke() { p.style = Paint.Style.STROKE; p.strokeWidth = 2f; p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND }
    private fun fill() { p.style = Paint.Style.FILL }

    private fun Canvas.poly(close: Boolean, vararg v: Float) {
        val path = Path()
        path.moveTo(v[0], v[1])
        var i = 2
        while (i < v.size) { path.lineTo(v[i], v[i + 1]); i += 2 }
        if (close) path.close()
        drawPath(path, p)
    }

    override fun draw(c: Canvas) {
        val b = bounds
        val s = min(b.width(), b.height()) / 24f
        c.save()
        c.translate(b.left + (b.width() - 24f * s) / 2f, b.top + (b.height() - 24f * s) / 2f)
        c.scale(s, s)
        p.color = color
        stroke()
        when (kind) {
            Ic.BACK -> c.poly(false, 15f, 5f, 8f, 12f, 15f, 19f)
            Ic.MORE -> { fill(); c.drawCircle(12f, 5f, 1.9f, p); c.drawCircle(12f, 12f, 1.9f, p); c.drawCircle(12f, 19f, 1.9f, p) }
            Ic.SHARE -> {
                c.drawLine(8f, 11f, 16f, 6.5f, p); c.drawLine(8f, 13f, 16f, 17.5f, p)
                fill(); c.drawCircle(18f, 5f, 2.6f, p); c.drawCircle(6f, 12f, 2.6f, p); c.drawCircle(18f, 19f, 2.6f, p)
            }
            Ic.EDIT -> { // three sliders
                c.drawLine(4f, 6f, 20f, 6f, p); c.drawLine(4f, 12f, 20f, 12f, p); c.drawLine(4f, 18f, 20f, 18f, p)
                fill(); c.drawCircle(9f, 6f, 2.6f, p); c.drawCircle(15f, 12f, 2.6f, p); c.drawCircle(8f, 18f, 2.6f, p)
            }
            Ic.DELETE -> {
                c.drawLine(4f, 7f, 20f, 7f, p); c.poly(false, 9f, 7f, 9f, 4f, 15f, 4f, 15f, 7f)
                c.poly(false, 6f, 7f, 7f, 20f, 17f, 20f, 18f, 7f)
                c.drawLine(10f, 10f, 10f, 17f, p); c.drawLine(14f, 10f, 14f, 17f, p)
            }
            Ic.HEART, Ic.HEART_FILL -> {
                val path = Path()
                path.moveTo(12f, 20f)
                path.cubicTo(3f, 14f, 2f, 8f, 7f, 5.5f)
                path.cubicTo(9.5f, 4.5f, 11.3f, 5.8f, 12f, 7.8f)
                path.cubicTo(12.7f, 5.8f, 14.5f, 4.5f, 17f, 5.5f)
                path.cubicTo(22f, 8f, 21f, 14f, 12f, 20f)
                path.close()
                if (kind == Ic.HEART_FILL) fill()
                c.drawPath(path, p)
            }
            Ic.INFO -> { c.drawCircle(12f, 12f, 9f, p); c.drawLine(12f, 11f, 12f, 17f, p); fill(); c.drawCircle(12f, 7.6f, 1.3f, p) }
            Ic.CUT -> {
                c.drawCircle(7f, 17f, 2.6f, p); c.drawCircle(17f, 17f, 2.6f, p)
                c.drawLine(8.6f, 15f, 18f, 4f, p); c.drawLine(15.4f, 15f, 6f, 4f, p)
            }
            Ic.PLAY -> { fill(); c.poly(true, 8f, 5f, 19f, 12f, 8f, 19f) }
            Ic.PAUSE -> { fill(); c.drawRect(6f, 5f, 10f, 19f, p); c.drawRect(14f, 5f, 18f, 19f, p) }
            Ic.VOLUME -> {
                fill(); c.poly(true, 4f, 9f, 8f, 9f, 13f, 5f, 13f, 19f, 8f, 15f, 4f, 15f); stroke()
                c.drawArc(RectF(9f, 8f, 19f, 16f), -55f, 110f, false, p)
                c.drawArc(RectF(8f, 4f, 22f, 20f), -55f, 110f, false, p)
            }
            Ic.SUN -> {
                c.drawCircle(12f, 12f, 4f, p)
                for (i in 0 until 8) {
                    val a = Math.toRadians(i * 45.0)
                    val dx = Math.cos(a).toFloat(); val dy = Math.sin(a).toFloat()
                    c.drawLine(12f + dx * 7f, 12f + dy * 7f, 12f + dx * 10f, 12f + dy * 10f, p)
                }
            }
            Ic.SORT -> { c.drawLine(4f, 7f, 20f, 7f, p); c.drawLine(4f, 12f, 15f, 12f, p); c.drawLine(4f, 17f, 10f, 17f, p) }
            Ic.FOLDER, Ic.FOLDER_PLUS -> {
                c.poly(true, 3f, 6f, 10f, 6f, 12f, 8.5f, 21f, 8.5f, 21f, 19f, 3f, 19f)
                if (kind == Ic.FOLDER_PLUS) { c.drawLine(12f, 11.5f, 12f, 16.5f, p); c.drawLine(9.5f, 14f, 14.5f, 14f, p) }
            }
            Ic.COPY -> { c.drawRoundRect(RectF(8f, 8f, 20f, 20f), 2f, 2f, p); c.poly(false, 16f, 8f, 16f, 5f, 4f, 5f, 4f, 16f, 8f, 16f) }
            Ic.MOVE -> { c.drawLine(4f, 12f, 19f, 12f, p); c.poly(false, 13f, 6f, 19f, 12f, 13f, 18f) }
            Ic.CHECK_CIRCLE -> { c.drawCircle(12f, 12f, 9f, p); c.poly(false, 8f, 12.5f, 11f, 15.5f, 16.5f, 9f) }
            Ic.CLOSE -> { c.drawLine(6f, 6f, 18f, 18f, p); c.drawLine(18f, 6f, 6f, 18f, p) }
            Ic.UNDO -> {
                c.poly(false, 9f, 6f, 4f, 11f, 9f, 16f)
                val path = Path(); path.moveTo(4f, 11f); path.lineTo(14f, 11f); path.cubicTo(18f, 11f, 20f, 13f, 20f, 17f); c.drawPath(path, p)
            }
            Ic.REDO -> {
                c.poly(false, 15f, 6f, 20f, 11f, 15f, 16f)
                val path = Path(); path.moveTo(20f, 11f); path.lineTo(10f, 11f); path.cubicTo(6f, 11f, 4f, 13f, 4f, 17f); c.drawPath(path, p)
            }
            Ic.CHECK -> c.poly(false, 5f, 13f, 10f, 18f, 19f, 7f)
            Ic.EYE -> { c.drawOval(RectF(2.5f, 6.5f, 21.5f, 17.5f), p); c.drawCircle(12f, 12f, 2.8f, p) }
            Ic.GRID -> { for (x in floatArrayOf(4f, 13.5f)) for (y in floatArrayOf(4f, 13.5f)) c.drawRoundRect(RectF(x, y, x + 6.5f, y + 6.5f), 1.2f, 1.2f, p) }
            Ic.SEARCH -> { c.drawCircle(10.5f, 10.5f, 6f, p); c.drawLine(15f, 15f, 20f, 20f, p) }
            Ic.PENCIL -> c.poly(true, 5f, 19f, 6f, 15f, 16f, 5f, 19f, 8f, 9f, 18f)
            Ic.IMAGE -> { c.drawRoundRect(RectF(3f, 5f, 21f, 19f), 2f, 2f, p); c.poly(false, 3f, 16f, 9f, 10f, 14f, 15f, 17f, 12f, 21f, 16f); c.drawCircle(16f, 9f, 1.3f, p) }
            Ic.SLIDESHOW -> { c.drawRoundRect(RectF(3f, 5f, 21f, 19f), 2f, 2f, p); fill(); c.poly(true, 10f, 9f, 15f, 12f, 10f, 15f) }
        }
        c.restore()
    }

    override fun setAlpha(alpha: Int) { p.alpha = alpha }
    override fun setColorFilter(cf: ColorFilter?) { p.colorFilter = cf }
    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
