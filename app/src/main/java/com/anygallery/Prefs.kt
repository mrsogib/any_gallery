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
}
