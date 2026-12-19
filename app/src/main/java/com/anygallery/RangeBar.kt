package com.anygallery

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View

/**
 * Two-handle slider for choosing a time range (start and end) in a video.
 * start/end are fractions 0..1 of the whole video length.
 */
class RangeBar(ctx: Context) : View(ctx) {
    var start = 0f
    var end = 1f
    /** Called while dragging. movedStart tells which handle moved. */
    var onChange: ((movedStart: Boolean) -> Unit)? = null

    private val minGap = 0.01f
    private val pad = ctx.dpf(18f)
    private var active = 0    // 0 none, 1 start handle, 2 end handle

    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF444444.toInt(); strokeWidth = ctx.dpf(6f); strokeCap = Paint.Cap.ROUND }
    private val chosen = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = C.ACCENT; strokeWidth = ctx.dpf(6f); strokeCap = Paint.Cap.ROUND }
    private val knob = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() }

    override fun onMeasure(w: Int, h: Int) {
        setMeasuredDimension(MeasureSpec.getSize(w), context.dp(56))
    }

    private fun xOf(f: Float) = pad + f * (width - 2 * pad)

    override fun onDraw(c: Canvas) {
        val y = height / 2f
        c.drawLine(xOf(0f), y, xOf(1f), y, track)
        c.drawLine(xOf(start), y, xOf(end), y, chosen)
        c.drawCircle(xOf(start), y, context.dpf(11f), knob)
        c.drawCircle(xOf(end), y, context.dpf(11f), knob)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                // grab whichever handle is closer to the finger
                active = if (Math.abs(e.x - xOf(start)) <= Math.abs(e.x - xOf(end))) 1 else 2
                parent?.requestDisallowInterceptTouchEvent(true)
                move(e.x)
            }
            MotionEvent.ACTION_MOVE -> move(e.x)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> active = 0
        }
        return true
    }

    private fun move(x: Float) {
        val f = ((x - pad) / (width - 2 * pad)).coerceIn(0f, 1f)
        if (active == 1) start = minOf(f, end - minGap) else if (active == 2) end = maxOf(f, start + minGap)
        invalidate()
        onChange?.invoke(active == 1)
    }
}
