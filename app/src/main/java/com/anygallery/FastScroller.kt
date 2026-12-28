package com.anygallery

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView

/**
 * Fast-scroll handle on the right edge of the grid, with a bubble that names where you are
 * (a month, a letter or a size, from [labelFor]). It lies on top of the grid and only takes
 * touches that start on the handle; everything else falls through to the grid below.
 */
class FastScroller(ctx: Context, private val rv: RecyclerView, private val labelFor: (Int) -> String) : FrameLayout(ctx) {

    /**
     * What: on/off switch (Settings > Fast scroll bar). How: named barOn, not "enabled".
     * Why: View already has setEnabled(), so a property called "enabled" does not compile.
     */
    var barOn = true
        set(v) { field = v; if (!v) { thumb.alpha = 0f; bubble.visibility = GONE } }

    private val thumb = View(ctx)
    private val bubble = TextView(ctx)
    private var dragging = false
    private val hideTask = Runnable { thumb.animate().alpha(0f).setDuration(250).start() }

    init {
        thumb.background = GradientDrawable().apply { setColor(C.ACCENT); cornerRadius = ctx.dpf(4f) }
        thumb.alpha = 0f
        addView(thumb, LayoutParams(ctx.dp(8), ctx.dp(56), Gravity.END or Gravity.TOP).apply { marginEnd = ctx.dp(2) })
        bubble.apply {
            setTextColor(C.TEXT); textSize = 15f; setPadding(ctx.dp(14), ctx.dp(8), ctx.dp(14), ctx.dp(8))
            background = GradientDrawable().apply { setColor(C.BAR); cornerRadius = ctx.dpf(14f); setStroke(ctx.dp(1), C.ACCENT) }
            visibility = GONE
        }
        addView(bubble, LayoutParams(WRAP, WRAP, Gravity.END or Gravity.TOP).apply { marginEnd = ctx.dp(48) })
        rv.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(r: RecyclerView, dx: Int, dy: Int) { if (!dragging) { place(); flash() } }
        })
    }

    /** Puts the handle where the grid currently is. */
    private fun place() {
        if (!barOn) return
        val range = rv.computeVerticalScrollRange()
        val extent = rv.computeVerticalScrollExtent()
        val room = range - extent
        if (room < extent || height == 0) { thumb.alpha = 0f; return }      // short list: no handle needed
        val frac = rv.computeVerticalScrollOffset().toFloat() / room
        thumb.translationY = frac.coerceIn(0f, 1f) * (height - thumb.height)
    }

    private fun flash() {
        if (!barOn) return
        removeCallbacks(hideTask)
        if (rv.computeVerticalScrollRange() - rv.computeVerticalScrollExtent() < rv.computeVerticalScrollExtent()) return
        thumb.animate().cancel(); thumb.alpha = 1f
        postDelayed(hideTask, 1400)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (!barOn) return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val onHandle = thumb.alpha > 0.1f && e.x > width - context.dp(44) &&
                    e.y > thumb.translationY - context.dp(16) && e.y < thumb.translationY + thumb.height + context.dp(16)
                if (!onHandle) return false
                dragging = true
                removeCallbacks(hideTask)
                parent?.requestDisallowInterceptTouchEvent(true)
                drag(e.y)
                return true
            }
            MotionEvent.ACTION_MOVE -> { if (dragging) { drag(e.y); return true } }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (dragging) { dragging = false; bubble.visibility = GONE; flash(); return true }
            }
        }
        return false
    }

    private fun drag(y: Float) {
        val count = rv.adapter?.itemCount ?: return
        if (count == 0 || height <= thumb.height) return
        val frac = ((y - thumb.height / 2f) / (height - thumb.height)).coerceIn(0f, 1f)
        val pos = (frac * (count - 1)).toInt()
        (rv.layoutManager as? GridLayoutManager)?.scrollToPositionWithOffset(pos, 0)
        thumb.translationY = frac * (height - thumb.height)
        bubble.text = labelFor(pos)
        bubble.translationY = thumb.translationY + (thumb.height - bubble.height).coerceAtLeast(0) / 2f
        bubble.visibility = VISIBLE
    }
}
