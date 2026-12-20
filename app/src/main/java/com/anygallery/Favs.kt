package com.anygallery

import android.content.Context

/** Favourites list, remembered in the app's own settings (the photo files are never touched). */
object Favs {
    private var set: MutableSet<String>? = null

    private fun get(ctx: Context): MutableSet<String> {
        if (set == null) set = HashSet(Prefs(ctx).favourites)
        return set!!
    }

    fun isFav(ctx: Context, item: MediaItem) = get(ctx).contains(item.favKey)

    /** Marks all [items] as favourite (fav = true) or not. */
    fun set(ctx: Context, items: List<MediaItem>, fav: Boolean) {
        val s = get(ctx)
        for (i in items) if (fav) s.add(i.favKey) else s.remove(i.favKey)
        Prefs(ctx).favourites = s
    }

    /** Flips one item. Returns the new state. */
    fun toggle(ctx: Context, item: MediaItem): Boolean {
        val now = !isFav(ctx, item)
        set(ctx, listOf(item), now)
        return now
    }

    /** Keeps a favourite when its file moves or is renamed. */
    fun rename(ctx: Context, oldKey: String, newKey: String) {
        val s = get(ctx)
        if (s.remove(oldKey)) { s.add(newKey); Prefs(ctx).favourites = s }
    }
}
