package com.anygallery

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore

/** Reads photos and videos from MediaStore. Blocking: call from a background thread. */
object MediaRepository {

    fun loadAll(ctx: Context): List<MediaItem> {
        val out = ArrayList<MediaItem>()
        query(ctx, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, false, out)
        query(ctx, MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, out)
        out.sortByDescending { it.dateMs } // newest first
        return out
    }

    /**
     * Groups items into folders. [customDirs] = folders the user created in the app; they are listed
     * even when empty (MediaStore only knows folders that contain media).
     */
    fun buckets(items: List<MediaItem>, customDirs: Set<String> = emptySet()): List<Bucket> {
        val out = ArrayList<Bucket>()
        val seen = HashSet<String>()
        for ((id, list) in items.groupBy { it.bucketId }) {
            val cover = list.maxByOrNull { it.dateMs }
            out.add(Bucket(id, list[0].bucketName, list.size, cover, list[0].dir))
            list[0].dir?.let { seen.add(it) }
        }
        for (d in customDirs) {
            if (seen.contains(d) || !java.io.File(d).isDirectory) continue
            out.add(Bucket(d.hashCode().toLong(), d.substringAfterLast('/'), 0, null, d))
        }
        return out
    }

    private fun query(ctx: Context, base: Uri, video: Boolean, out: MutableList<MediaItem>) {
        // Column names are plain strings so they work on every Android version.
        // What: the one extra column. How: the named constants only on API 29+, the same text below it.
        // Why: these constants are listed as API 29, so lint wants a version guard.
        val extra = when {
            Build.VERSION.SDK_INT >= 29 -> if (video) MediaStore.MediaColumns.DURATION else MediaStore.MediaColumns.ORIENTATION
            else -> if (video) "duration" else "orientation"
        }
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_MODIFIED,
            "datetaken",
            "bucket_id",
            "bucket_display_name",
            MediaStore.MediaColumns.DATA,
            extra
        )
        // What: a failed read gives an empty / partial list. How: try around the query.
        // Why: callers run on background threads, where an exception closes the app.
        try { ctx.contentResolver.query(base, projection, null, null, null)?.use { c ->
            val iId = c.getColumnIndexOrThrow(projection[0])
            val iName = c.getColumnIndexOrThrow(projection[1])
            val iMime = c.getColumnIndexOrThrow(projection[2])
            val iSize = c.getColumnIndexOrThrow(projection[3])
            val iMod = c.getColumnIndexOrThrow(projection[4])
            val iTaken = c.getColumnIndexOrThrow(projection[5])
            val iBid = c.getColumnIndexOrThrow(projection[6])
            val iBname = c.getColumnIndexOrThrow(projection[7])
            val iData = c.getColumnIndexOrThrow(projection[8])
            val iExtra = c.getColumnIndexOrThrow(projection[9])
            while (c.moveToNext()) {
                val size = c.getLong(iSize)
                if (size <= 0) continue
                val taken = c.getLong(iTaken)
                val date = if (taken > 0) taken else c.getLong(iMod) * 1000
                val extraVal = c.getLong(iExtra)
                out.add(
                    MediaItem(
                        uri = ContentUris.withAppendedId(base, c.getLong(iId)),
                        name = c.getString(iName) ?: "item",
                        mime = c.getString(iMime) ?: if (video) "video/*" else "image/*",
                        size = size,
                        dateMs = date,
                        bucketId = c.getLong(iBid),
                        bucketName = c.getString(iBname) ?: "Unknown",
                        path = c.getString(iData),
                        isVideo = video,
                        durationMs = if (video) extraVal else 0L,
                        orientation = if (video) 0 else extraVal.toInt()
                    )
                )
            }
        } } catch (e: Exception) { android.util.Log.w("AnyGallery", "Could not read media", e) }
    }
}
