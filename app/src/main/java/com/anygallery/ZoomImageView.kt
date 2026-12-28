package com.anygallery

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Matrix
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import androidx.appcompat.widget.AppCompatImageView

/**
 * ImageView with pinch-to-zoom, drag and double-tap zoom.
 * It manages its own Matrix (the maths object that scales/moves the picture).
 */
class ZoomImageView(ctx: Context) : AppCompatImageView(ctx) {

    var onTap: (() -> Unit)? = null
    var zoomEnabled = true            // videos show a still frame: no zoom needed
    var doubleTapZoom = true          // Settings > Photo viewer > Double-tap to zoom
    /** Vertical flick while the picture is not zoomed (Settings > Photo viewer). null = gesture off. */
    var onSwipeUp: (() -> Unit)? = null
    var onSwipeDown: (() -> Unit)? = null

    private val m = Matrix()
    private val rect = RectF()
    private var fit = 1f              // scale that makes the picture fit the screen
    private val maxZoom = 6f          // relative to "fit"

    private val scaleDetector = ScaleGestureDetector(ctx, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(d: ScaleGestureDetector): Boolean {
            zoomBy(d.scaleFactor, d.focusX, d.focusY)
            return true
        }
    })

    private val gestures = GestureDetector(ctx, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean = true
        override fun onSingleTapConfirmed(e: MotionEvent): Boolean { onTap?.invoke(); return true }
        override fun onDoubleTap(e: MotionEvent): Boolean {
            if (!zoomEnabled || !doubleTapZoom) return true
            if (relativeZoom() > 1.05f) resetFit() else zoomBy(2.5f / relativeZoom(), e.x, e.y)
            return true
        }
        override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
            // a clear up / down flick on the un-zoomed picture
            if (relativeZoom() > 1.05f || Math.abs(vy) < 1200f || Math.abs(vy) < 2f * Math.abs(vx)) return false
            val cb = if (vy < 0) onSwipeUp else onSwipeDown
            if (cb == null) return false
            cb.invoke()
            return true
        }
        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
            if (zoomEnabled && relativeZoom() > 1.02f) {
                m.postTranslate(-dx, -dy)
                clampPosition()
                imageMatrix = m
            }
            return true
        }
    })

    init { scaleType = ScaleType.MATRIX }

    override fun setImageDrawable(d: Drawable?) {
        super.setImageDrawable(d)
        resetFit()
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        resetFit()
    }

    /** Centres the picture so it fits fully inside the view. */
    fun resetFit() {
        val d = drawable ?: return
        if (width == 0 || height == 0 || d.intrinsicWidth <= 0 || d.intrinsicHeight <= 0) return
        fit = minOf(width.toFloat() / d.intrinsicWidth, height.toFloat() / d.intrinsicHeight)
        m.reset()
        m.postScale(fit, fit)
        m.postTranslate((width - d.intrinsicWidth * fit) / 2f, (height - d.intrinsicHeight * fit) / 2f)
        imageMatrix = m
    }

    private fun currentScale(): Float {
        val v = FloatArray(9)
        m.getValues(v)
        return v[Matrix.MSCALE_X]
    }

    private fun relativeZoom(): Float = currentScale() / fit

    private fun zoomBy(factor: Float, fx: Float, fy: Float) {
        if (!zoomEnabled) return
        val target = (relativeZoom() * factor).coerceIn(1f, maxZoom)
        val f = target / relativeZoom()
        m.postScale(f, f, fx, fy)
        clampPosition()
        imageMatrix = m
    }

    /** Stops the picture from being dragged out of view. */
    private fun clampPosition() {
        val d = drawable ?: return
        rect.set(0f, 0f, d.intrinsicWidth.toFloat(), d.intrinsicHeight.toFloat())
        m.mapRect(rect)
        var dx = 0f
        var dy = 0f
        dx = if (rect.width() <= width) (width - rect.width()) / 2f - rect.left
        else when {
            rect.left > 0 -> -rect.left
            rect.right < width -> width - rect.right
            else -> 0f
        }
        dy = if (rect.height() <= height) (height - rect.height()) / 2f - rect.top
        else when {
            rect.top > 0 -> -rect.top
            rect.bottom < height -> height - rect.bottom
            else -> 0f
        }
        m.postTranslate(dx, dy)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (zoomEnabled) scaleDetector.onTouchEvent(e)
        gestures.onTouchEvent(e)
        // When zoomed in, dragging must move the picture, not swipe to the next page.
        parent?.requestDisallowInterceptTouchEvent(zoomEnabled && (relativeZoom() > 1.02f || e.pointerCount > 1))
        return true
    }
}
