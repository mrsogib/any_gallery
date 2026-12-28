package com.anygallery

import android.content.res.ColorStateList
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.view.View
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate

/**
 * Settings screen: everything the owner can play with, in sections.
 * Each row writes to [Prefs] straight away. Theme / accent changes rebuild this screen at once;
 * the other screens rebuild themselves when they come back (see MainActivity.onResume).
 * To add an option: add it to Prefs (key starts with "o_"), then add one row here.
 */
class SettingsActivity : AppCompatActivity() {

    private lateinit var prefs: Prefs
    private lateinit var box: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(C.BG) }
        applyInsets(root)
        root.addView(TopBar(this, "Settings") { finish() }, LinearLayout.LayoutParams(MATCH, WRAP))
        box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(8), dp(4), dp(8), dp(24)) }
        root.addView(ScrollView(this).apply { addView(box) }, LinearLayout.LayoutParams(MATCH, 0, 1f))
        setContentView(root)
        build()
    }

    // ---------------- row helpers ----------------

    private fun section(title: String) {
        box.addView(TextView(this).apply {
            text = title.uppercase(); setTextColor(C.ACCENT); textSize = 12f
            setPadding(dp(16), dp(22), dp(16), dp(4))
        })
    }

    private fun toggle(label: String, hint: String?, get: () -> Boolean, set: (Boolean) -> Unit) {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(CheckBox(this).apply {
            text = label; setTextColor(C.TEXT); isChecked = get()
            buttonTintList = ColorStateList.valueOf(C.ACCENT)
            setPadding(dp(8), dp(8), dp(8), dp(hint?.let { 0 } ?: 8))
            setOnCheckedChangeListener { _, v -> set(v) }
        })
        if (hint != null) col.addView(TextView(this).apply {
            text = hint; setTextColor(C.SUB); textSize = 11f; setPadding(dp(46), 0, dp(16), dp(8))
        })
        box.addView(col)
    }

    private fun choice(label: String, options: List<String>, get: () -> Int, set: (Int) -> Unit) {
        box.addView(choiceRow(label, options, get()) { set(it) })
    }

    // ---------------- the screen ----------------

    private fun build() {
        section("General")
        choice("Open the app on", listOf("All", "Albums", "Favourites"), { prefs.defaultTab }) { prefs.defaultTab = it }
        toggle("Ask before moving to Trash", null, { prefs.askBeforeDelete }) { prefs.askBeforeDelete = it }
        choice("Trash order", listOf("Newest first", "Soonest removal first"), { prefs.trashOrder }) { prefs.trashOrder = it }
        if (Build.VERSION.SDK_INT >= 30 && !Environment.isExternalStorageManager()) {
            box.addView(chip("Allow all files access", false) { Perms.openAllFilesSettings(this) },
                LinearLayout.LayoutParams(WRAP, WRAP).apply { setMargins(dp(16), dp(8), 0, dp(4)) })
        }

        section("Look")
        choice("Theme", listOf("Dark", "AMOLED black", "Light"), { prefs.theme }) { prefs.theme = it; themeChanged() }
        choice("Accent colour", C.accentNames, { prefs.accent }) { prefs.accent = it; themeChanged() }
        choice("Photo grid columns", listOf("Auto", "2", "3", "4", "5", "6", "7"), { if (prefs.gridCols == 0) 0 else prefs.gridCols - 1 }) { prefs.gridCols = if (it == 0) 0 else it + 1 }
        choice("Spacing between photos", listOf("Tight", "Normal", "Roomy"), { prefs.gridGap }) { prefs.gridGap = it }
        choice("Corners", listOf("Square", "Soft", "Round"), { prefs.corners }) { prefs.corners = it }

        section("Photo grid")
        toggle("Pinch to change columns", "Spread = bigger photos, pinch = more per row.", { prefs.pinchGrid }) { prefs.pinchGrid = it }
        toggle("Drag to select", "After a long-press, slide over photos to select many.", { prefs.dragSelect }) { prefs.dragSelect = it }
        toggle("Quick filter chips", "All, Photos, Videos, Screenshots, Favourites on top.", { prefs.filterChips }) { prefs.filterChips = it }
        toggle("Fast scroll bar", "Drag the handle on the right edge; a bubble shows the date.", { prefs.fastScroll }) { prefs.fastScroll = it }
        toggle("Pinned folders first", "Long-press a folder in Albums to pin or unpin it.", { prefs.pinnedFirst }) { prefs.pinnedFirst = it }

        section("Photo viewer")
        toggle("Swipe up for details", null, { prefs.swipeUpDetails }) { prefs.swipeUpDetails = it }
        toggle("Swipe down to close", null, { prefs.swipeDownClose }) { prefs.swipeDownClose = it }
        toggle("Double-tap to zoom", null, { prefs.doubleTapZoom }) { prefs.doubleTapZoom = it }

        section("Video player")
        toggle("Swipe gestures", "Left side: brightness. Right side: volume. Sideways: seek.", { prefs.videoSwipes }) { prefs.videoSwipes = it }
        choice("Double-tap skip", Prefs.skipSeconds.map { "$it s" }, { prefs.videoSkip }) { prefs.videoSkip = it }
        toggle("Hold to fast-forward", "Press and hold the screen; it plays faster until you let go.", { prefs.videoHoldSpeed }) { prefs.videoHoldSpeed = it }
        choice("Hold speed", Prefs.holdSpeeds.map { "${it.toInt()}x" }, { prefs.videoHoldValue }) { prefs.videoHoldValue = it }
        toggle("Pinch to zoom", "Zoom the picture; drag to move it while zoomed.", { prefs.videoPinchZoom }) { prefs.videoPinchZoom = it }

        section("Editor")
        choice("Tool panel height", listOf("Compact", "Normal", "Tall"), { prefs.panelHeight }) { prefs.panelHeight = it }
        toggle("Rare tools under \"More\"", "Keeps the tool row short. Tools: Grunge, HDR scape, Tonal contrast, Frames, Face, Double exposure.", { prefs.moreChip }) { prefs.moreChip = it }
        toggle("One slider at a time", "Pick a slider from a row of names instead of showing all of them.", { prefs.oneSlider }) { prefs.oneSlider = it }
        toggle("Hide tool rows while dragging a slider", "Gives the picture more room. The rows come back when you let go.", { prefs.hideRowsOnDrag }) { prefs.hideRowsOnDrag = it }

        box.addView(chip("Reset all options", false) {
            AlertDialog.Builder(this).setMessage("Put every option on this screen back to its default?")
                .setPositiveButton("Reset") { _, _ -> prefs.resetOptions(); themeChanged() }
                .setNegativeButton("Cancel", null).show()
        }, LinearLayout.LayoutParams(WRAP, WRAP).apply { setMargins(dp(16), dp(24), 0, 0) })
    }

    /** New colours: apply them, switch dialogs to day / night, and rebuild this screen. */
    private fun themeChanged() {
        C.apply(prefs)
        AppCompatDelegate.setDefaultNightMode(if (C.light) AppCompatDelegate.MODE_NIGHT_NO else AppCompatDelegate.MODE_NIGHT_YES)
        recreate()
    }
}
