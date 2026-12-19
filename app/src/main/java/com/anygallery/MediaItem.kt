package com.anygallery

import android.net.Uri

/** One photo or video known to the phone's MediaStore (the system media database). */
data class MediaItem(
    val uri: Uri,
    val name: String,
    val mime: String,
    val size: Long,
    val dateMs: Long,
    val bucketId: Long,       // folder id
    val bucketName: String,   // folder name
    val path: String?,        // real file path (used for the Trash move); can be null on some phones
    val isVideo: Boolean,
    val durationMs: Long,
    val orientation: Int      // degrees, only used for old Android thumbnails
) {
    /** Images and videos can share the same numeric id, so the full uri text is our unique key. */
    val key: String get() = uri.toString()
}

/** A folder (album) of media. */
data class Bucket(val id: Long, val name: String, val count: Int, val cover: MediaItem)

/** Gives the viewer screen the list to page through (avoids passing thousands of items in an Intent). */
object ViewerSession {
    var items: List<MediaItem> = emptyList()
}
