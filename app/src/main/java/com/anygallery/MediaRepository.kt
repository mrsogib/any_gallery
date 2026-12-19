package com.anygallery

import android.content.ContentUris
import android.content.Context
import android.net.Uri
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

    /** Groups an already newest-first list into folders (first item of each = cover). */
    fun buckets(items: List<MediaItem>): List<Bucket> =
        items.groupBy { it.bucketId }
            .map { (id, list) -> Bucket(id, list[0].bucketName, list.size, list[0]) }
            .sortedByDescending { it.cover.dateMs }

    private fun query(ctx: Context, base: Uri, video: Boolean, out: MutableList<MediaItem>) {
        // Column names are plain strings so they work on every Android version.
        val extra = if (video) MediaStore.Video.Media.DURATION else MediaStore.Images.Media.ORIENTATION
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
        ctx.contentResolver.query(base, projection, null, null, null)?.use { c ->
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
        }
    }
}
