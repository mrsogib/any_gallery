package com.anygallery

import android.graphics.Bitmap
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.widget.ImageView
import androidx.annotation.RequiresApi
import java.util.concurrent.Executors

/**
 * Loads pictures on background threads and puts them into ImageViews.
 * WHY the tag check: RecyclerView re-uses views while scrolling; a slow load must not
 * paint a picture into a view that now shows another item.
 */
object Thumbs {
    private val cache = object : LruCache<String, Bitmap>(
        maxOf(4 * 1024 * 1024L, Runtime.getRuntime().maxMemory() / 8).toInt()
    ) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
    private val pool = Executors.newFixedThreadPool(3)
    private val main = Handler(Looper.getMainLooper())

    fun cached(key: String): Bitmap? = cache.get(key)

    /** Forget all small pictures (used after a file was replaced by an edit). */
    fun clear() = cache.evictAll()

    /** Small cached bitmap (grid thumbnails, trash thumbnails). */
    fun load(view: ImageView, key: String, decode: () -> Bitmap?) {
        view.tag = key
        val hit = cache.get(key)
        if (hit != null) { view.setImageBitmap(hit); return }
        view.setImageDrawable(null)
        pool.execute {
            val bmp = try { decode() } catch (t: Throwable) { null }
            if (bmp != null) cache.put(key, bmp)
            main.post { if (view.tag == key && bmp != null) view.setImageBitmap(bmp) }
        }
    }

    /** Big picture for the full screen viewer (not cached: too large). */
    fun loadFull(view: ImageView, key: String, decode: () -> Drawable?) {
        view.tag = key
        pool.execute {
            val d = try { decode() } catch (t: Throwable) { null }
            main.post {
                if (view.tag == key && d != null) {
                    view.setImageDrawable(d)
                    if (Build.VERSION.SDK_INT >= 28) startIfAnimated(d)
                }
            }
        }
    }

    @RequiresApi(28)
    private fun startIfAnimated(d: Drawable) {
        if (d is AnimatedImageDrawable) d.start() // GIF / animated WebP
    }
}
