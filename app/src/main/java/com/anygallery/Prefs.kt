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
}
