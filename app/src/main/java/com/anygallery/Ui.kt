package com.anygallery

import android.app.Activity
import android.content.Context
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.util.TypedValue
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
        val b = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime())   // ime = keyboard, so typed boxes (custom crop ratio) are never hidden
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

/** 75123 ms -> "1:15.123" (millisecond precision for the video trimmer). */
fun formatTimeMs(ms: Long): String = formatTime(ms) + ".%03d".format(ms % 1000)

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

/** Top bar: optional back arrow, a title, and icon / text actions on the right. */
class TopBar(ctx: Context, title: String, private val onBack: (() -> Unit)? = null) : LinearLayout(ctx) {
    private val titleView = TextView(ctx)
    private val actions = LinearLayout(ctx)
    private val backView: android.widget.ImageView

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setBackgroundColor(C.BAR)
        minimumHeight = ctx.dp(56)
        setPadding(ctx.dp(4), 0, ctx.dp(4), 0)
        backView = ctx.iconView(Ic.BACK, C.TEXT, 24, "Back") { onBack?.invoke() }
        backView.visibility = if (onBack != null) VISIBLE else GONE
        addView(backView)
        titleView.apply {
            text = title
            textSize = 19f
            setTextColor(C.TEXT)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(ctx.dp(6), 0, ctx.dp(6), 0)
        }
        addView(titleView, LayoutParams(0, WRAP, 1f))
        actions.orientation = HORIZONTAL
        actions.gravity = Gravity.CENTER_VERTICAL
        addView(actions)
    }

    fun setTitleText(t: String) { titleView.text = t }
    fun setBackVisible(v: Boolean) { backView.visibility = if (v) VISIBLE else GONE }
    fun setBackIcon(kind: Int) { backView.setImageDrawable(IconDrawable(kind, C.TEXT)) }
    fun clearActions() { actions.removeAllViews() }

    /** Adds an icon button on the right. Returns it so callers can add their own touch handling. */
    fun addIcon(kind: Int, desc: String, color: Int = C.TEXT, onClick: ((View) -> Unit)? = null): android.widget.ImageView {
        val v = context.iconView(kind, color, 24, desc, onClick)
        actions.addView(v)
        return v
    }

    /** Replaces the right side with text buttons. */
    fun setActions(vararg list: Pair<String, () -> Unit>) {
        actions.removeAllViews()
        for ((label, fn) in list) {
            actions.addView(TextView(context).apply {
                text = label
                textSize = 15f
                setTextColor(C.ACCENT)
                setPadding(context.dp(12), context.dp(14), context.dp(12), context.dp(14))
                setOnClickListener { fn() }
            })
        }
    }
}

/** A labelled slider. [onChange] gets the value (min..max) only when the USER moves it. */
fun Context.slider(label: String, min: Int, max: Int, value: Int, onChange: (Int) -> Unit): View {
    val row = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(2), dp(16), dp(2)) }
    val head = TextView(this).apply { text = "$label  $value"; setTextColor(C.SUB); textSize = 12f }
    val bar = android.widget.SeekBar(this)
    bar.max = max - min
    bar.progress = value - min
    bar.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(s: android.widget.SeekBar?, p: Int, fromUser: Boolean) {
            head.text = "$label  ${p + min}"
            if (fromUser) onChange(p + min)
        }
        override fun onStartTrackingTouch(s: android.widget.SeekBar?) {}
        override fun onStopTrackingTouch(s: android.widget.SeekBar?) {}
    })
    row.addView(head)
    row.addView(bar)
    return row
}

/** A horizontal row of exclusive choices (one highlighted). */
fun Context.choiceRow(label: String, options: List<String>, selected: Int, onPick: (Int) -> Unit): View {
    val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(8), dp(4), dp(8), dp(4)) }
    box.addView(TextView(this).apply { text = label; setTextColor(C.SUB); textSize = 12f; setPadding(dp(8), 0, 0, dp(2)) })
    val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
    val chips = ArrayList<TextView>()
    options.forEachIndexed { i, name ->
        val c = chip(name, i == selected) {
            chips.forEachIndexed { j, v ->
                v.setBackgroundColor(if (j == i) C.ACCENT else C.BG)
                v.setTextColor(if (j == i) C.BG else C.TEXT)
            }
            onPick(i)
        }
        if (i != selected) c.setBackgroundColor(C.BG)
        chips.add(c)
        row.addView(c, LinearLayout.LayoutParams(WRAP, WRAP).apply { setMargins(dp(3), 0, dp(3), 0) })
    }
    box.addView(android.widget.HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(row) })
    return box
}

/** Round icon button with a ripple. [kind] is one of Ic.*. */
fun Context.iconView(kind: Int, color: Int = C.TEXT, sizeDp: Int = 24, desc: String = "", onClick: ((View) -> Unit)? = null): android.widget.ImageView {
    val v = android.widget.ImageView(this)
    v.setImageDrawable(IconDrawable(kind, color))
    v.contentDescription = desc
    val pad = dp(12)
    v.setPadding(pad, pad, pad, pad)
    v.layoutParams = LinearLayout.LayoutParams(dp(sizeDp + 24), dp(sizeDp + 24))
    val tv = TypedValue()
    theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tv, true)
    v.setBackgroundResource(tv.resourceId)
    if (onClick != null) v.setOnClickListener { onClick(it) }
    return v
}
