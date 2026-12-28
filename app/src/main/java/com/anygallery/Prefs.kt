package com.anygallery

import android.content.Context

/**
 * The only user-changeable setting (owner rule: hand over as little as possible).
 * askBeforeDelete = false by default: delete goes straight to Trash without asking.
 */
class Prefs(ctx: Context) {
    private val sp = ctx.applicationContext.getSharedPreferences("any_gallery", Context.MODE_PRIVATE)

    var askBeforeDelete: Boolean
        get() = sp.getBoolean("ask_before_delete", false)
        set(v) { sp.edit().putBoolean("ask_before_delete", v).apply() }

    /** We explain "All files access" only once, so the user is never nagged. */
    var askedAllFiles: Boolean
        get() = sp.getBoolean("asked_all_files", false)
        set(v) { sp.edit().putBoolean("asked_all_files", v).apply() }

    /** 0 = date, 1 = name, 2 = size. */
    var sortBy: Int
        get() = sp.getInt("sort_by", 0)
        set(v) { sp.edit().putInt("sort_by", v).apply() }

    var sortAsc: Boolean
        get() = sp.getBoolean("sort_asc", false)
        set(v) { sp.edit().putBoolean("sort_asc", v).apply() }

    /** Tab the app opens on: 0 = All, 1 = Albums, 2 = Favourites (owner asked for this option). */
    var defaultTab: Int
        get() = sp.getInt("default_tab", 0)
        set(v) { sp.edit().putInt("default_tab", v).apply() }

    /** Folders created inside the app (shown even while empty). */
    var customFolders: Set<String>
        get() = HashSet(sp.getStringSet("custom_folders", emptySet()) ?: emptySet())
        set(v) { sp.edit().putStringSet("custom_folders", HashSet(v)).apply() }

    var favourites: Set<String>
        get() = HashSet(sp.getStringSet("favourites", emptySet()) ?: emptySet())
        set(v) { sp.edit().putStringSet("favourites", HashSet(v)).apply() }

    // ---- sort for ONE folder only (owner request: sort scope = this folder or the whole app) ----

    /** Stored as by*2 + (1 if ascending). Returns null when the folder has no sort of its own. */
    fun folderSort(folderKey: String): Pair<Int, Boolean>? {
        val v = sp.getInt("fsort_$folderKey", -1)
        return if (v < 0) null else Pair(v / 2, v % 2 == 1)
    }

    fun setFolderSort(folderKey: String, by: Int, asc: Boolean) {
        sp.edit().putInt("fsort_$folderKey", by * 2 + if (asc) 1 else 0).apply()
    }

    fun clearFolderSort(folderKey: String) { sp.edit().remove("fsort_$folderKey").apply() }

    /** Choosing "Whole app" removes every folder's own sort, so the app really sorts the same everywhere. */
    fun clearAllFolderSorts() {
        val e = sp.edit()
        sp.all.keys.filter { it.startsWith("fsort_") }.forEach { e.remove(it) }
        e.apply()
    }

    // ---- sort of the album list itself (owner rule: files new to old, folders by name) ----

    /** 0 date, 1 name, 2 size (item count). Default = name. */
    var albumSortBy: Int
        get() = sp.getInt("album_sort_by", 1)
        set(v) { sp.edit().putInt("album_sort_by", v).apply() }

    /** Default = A to Z. */
    var albumSortAsc: Boolean
        get() = sp.getBoolean("album_sort_asc", true)
        set(v) { sp.edit().putBoolean("album_sort_asc", v).apply() }

    // =====================================================================================
    // Options the owner can play with (Settings screen). Every key starts with "o_" so
    // "Reset options" can clear exactly these. Defaults are chosen to feel like the old app.
    // =====================================================================================

    private fun b(k: String, d: Boolean) = sp.getBoolean("o_$k", d)
    private fun sb(k: String, v: Boolean) { sp.edit().putBoolean("o_$k", v).apply() }
    private fun i(k: String, d: Int) = sp.getInt("o_$k", d)
    private fun si(k: String, v: Int) { sp.edit().putInt("o_$k", v).apply() }

    /** Removes every option above so all go back to their defaults. */
    fun resetOptions() {
        val e = sp.edit()
        sp.all.keys.filter { it.startsWith("o_") }.forEach { e.remove(it) }
        e.apply()
    }

    // look
    /** 0 dark, 1 AMOLED black, 2 light. */
    var theme: Int get() = i("theme", 0); set(v) = si("theme", v)
    /** Index into C.accentNames. */
    var accent: Int get() = i("accent", 0); set(v) = si("accent", v)
    /** 0 = automatic, otherwise 2..7 columns. Pinch in the grid changes it. */
    var gridCols: Int get() = i("grid_cols", 0); set(v) = si("grid_cols", v)
    /** 0 tight, 1 normal, 2 roomy. */
    var gridGap: Int get() = i("grid_gap", 1); set(v) = si("grid_gap", v)
    /** 0 square, 1 soft, 2 round. */
    var corners: Int get() = i("corners", 1); set(v) = si("corners", v)

    // grid behaviour
    var pinchGrid: Boolean get() = b("pinch_grid", true); set(v) = sb("pinch_grid", v)
    var dragSelect: Boolean get() = b("drag_select", true); set(v) = sb("drag_select", v)
    var filterChips: Boolean get() = b("filter_chips", true); set(v) = sb("filter_chips", v)
    var fastScroll: Boolean get() = b("fast_scroll", true); set(v) = sb("fast_scroll", v)
    var pinnedFirst: Boolean get() = b("pinned_first", true); set(v) = sb("pinned_first", v)
    /** Folders pinned by long-press (key = folder path or id). */
    var pinnedFolders: Set<String>
        get() = HashSet(sp.getStringSet("pinned_folders", emptySet()) ?: emptySet())
        set(v) { sp.edit().putStringSet("pinned_folders", HashSet(v)).apply() }

    // photo viewer
    var swipeUpDetails: Boolean get() = b("swipe_up", true); set(v) = sb("swipe_up", v)
    var swipeDownClose: Boolean get() = b("swipe_down", true); set(v) = sb("swipe_down", v)
    var doubleTapZoom: Boolean get() = b("dtap_zoom", true); set(v) = sb("dtap_zoom", v)

    // video player
    var videoSwipes: Boolean get() = b("video_swipes", true); set(v) = sb("video_swipes", v)
    /** Index into [skipSeconds]. */
    var videoSkip: Int get() = i("video_skip", 1); set(v) = si("video_skip", v)
    var videoHoldSpeed: Boolean get() = b("video_hold", true); set(v) = sb("video_hold", v)
    /** Index into [holdSpeeds]. */
    var videoHoldValue: Int get() = i("video_hold_value", 0); set(v) = si("video_hold_value", v)
    var videoPinchZoom: Boolean get() = b("video_pinch", true); set(v) = sb("video_pinch", v)

    // editor
    /** 0 compact, 1 normal, 2 tall. */
    var panelHeight: Int get() = i("panel_h", 1); set(v) = si("panel_h", v)
    var moreChip: Boolean get() = b("more_chip", false); set(v) = sb("more_chip", v)
    var oneSlider: Boolean get() = b("one_slider", false); set(v) = sb("one_slider", v)
    var hideRowsOnDrag: Boolean get() = b("hide_rows", false); set(v) = sb("hide_rows", v)

    // trash: 0 newest first, 1 soonest removal first
    var trashOrder: Int get() = i("trash_order", 0); set(v) = si("trash_order", v)

    companion object {
        val skipSeconds = intArrayOf(5, 10, 15, 30)
        val holdSpeeds = floatArrayOf(2f, 3f, 4f)
    }
}
