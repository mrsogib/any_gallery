package com.anygallery

import android.app.Activity
import android.content.Context
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/*
 * Ui.kt - small helpers shared by every screen.
 * WHY: the whole app is built in Kotlin code (no layout XML), so common pieces
 * (colours, top bar, busy dialog) live here once instead of being copied.
 */

/** Dark colour palette used everywhere. */
object C {
    val BG = 0xFF121212.toInt()
    val BAR = 0xFF1E1E1E.toInt()
    val ACCENT = 0xFF4FC3F7.toInt()
    val TEXT = 0xFFEEEEEE.toInt()
    val SUB = 0xFFAAAAAA.toInt()
    val DANGER = 0xFFEF5350.toInt()
}

const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

/** Converts density-independent pixels to real pixels. */
fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()
fun Context.dpf(v: Float): Float = v * resources.displayMetrics.density

fun Context.toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()

/**
 * Android 15+ draws apps edge-to-edge (under status/navigation bars).
 * This pads the root view so content is never hidden behind the system bars.
 */
fun applyInsets(root: View) {
    ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
        val b = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
        v.setPadding(b.left, b.top, b.right, b.bottom)
        WindowInsetsCompat.CONSUMED
    }
}

/** 75000 ms -> "1:15" */
fun formatTime(ms: Long): String {
    val s = ms / 1000
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}

/** Timestamp used in names of files we create. */
fun stamp(): String = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())

/** Small non-cancellable "please wait" dialog for background work. */
fun Activity.showBusy(msg: String): AlertDialog {
    val row = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(24), dp(20), dp(24), dp(20))
        addView(ProgressBar(context))
        addView(TextView(context).apply { text = msg; setPadding(dp(16), 0, 0, 0) })
    }
    return AlertDialog.Builder(this).setView(row).setCancelable(false).show()
}

/** A flat text "button" (we avoid image icons to keep the project tiny). */
fun Context.chip(text: String, selected: Boolean, onClick: () -> Unit): TextView =
    TextView(this).apply {
        this.text = text
        textSize = 14f
        gravity = Gravity.CENTER
        setPadding(dp(14), dp(8), dp(14), dp(8))
        setTextColor(if (selected) C.BG else C.TEXT)
        setBackgroundColor(if (selected) C.ACCENT else C.BAR)
        setOnClickListener { onClick() }
    }

/** Top bar with optional back arrow, a title and text actions on the right. */
class TopBar(ctx: Context, title: String, private val onBack: (() -> Unit)? = null) : LinearLayout(ctx) {
    private val titleView = TextView(ctx)
    private val actions = LinearLayout(ctx)
    private val backView = TextView(ctx)

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setBackgroundColor(C.BAR)
        minimumHeight = ctx.dp(52)
        setPadding(ctx.dp(4), 0, ctx.dp(4), 0)
        backView.apply {
            text = "\u2190"
            textSize = 22f
            setTextColor(C.TEXT)
            setPadding(ctx.dp(12), ctx.dp(8), ctx.dp(12), ctx.dp(8))
            visibility = if (onBack != null) VISIBLE else GONE
            setOnClickListener { onBack?.invoke() }
        }
        addView(backView)
        titleView.apply {
            text = title
            textSize = 18f
            setTextColor(C.TEXT)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(ctx.dp(8), 0, ctx.dp(8), 0)
        }
        addView(titleView, LayoutParams(0, WRAP, 1f))
        addView(actions)
    }

    fun setTitleText(t: String) { titleView.text = t }
    fun setBackVisible(v: Boolean) { backView.visibility = if (v) VISIBLE else GONE }

    /** Replaces the right-side text buttons. Each pair = label to click action. */
    fun setActions(vararg list: Pair<String, () -> Unit>) {
        actions.removeAllViews()
        for ((label, fn) in list) {
            actions.addView(TextView(context).apply {
                text = label
                textSize = 15f
                setTextColor(C.ACCENT)
                setPadding(context.dp(10), context.dp(14), context.dp(10), context.dp(14))
                setOnClickListener { fn() }
            })
        }
    }
}
