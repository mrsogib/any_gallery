package com.anygallery

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream

/**
 * Saves a NEW file (edited photo / trimmed video) into Pictures/AnyGallery or Movies/AnyGallery.
 * WHY a new copy: the original is never overwritten, so an edit can never destroy a photo.
 */
object MediaSaver {

    /** [write] must write all bytes to the stream. Throws on failure. */
    fun save(ctx: Context, isVideo: Boolean, displayName: String, mime: String, write: (OutputStream) -> Unit): Uri {
        val rootDir = if (isVideo) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES
        if (Build.VERSION.SDK_INT >= 29) {
            // Android 10+: ask MediaStore to create the file (no storage permission needed).
            val resolver = ctx.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, "$rootDir/AnyGallery")
                put(MediaStore.MediaColumns.IS_PENDING, 1) // hidden until fully written
            }
            val collection = if (isVideo) MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            else MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val uri = resolver.insert(collection, values) ?: throw IOException("Could not create file")
            try {
                val os = resolver.openOutputStream(uri) ?: throw IOException("Could not open file")
                os.use { write(it) }
                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                return uri
            } catch (e: Exception) {
                resolver.delete(uri, null, null) // do not leave a broken half file
                throw e
            }
        } else {
            // Android 6-9: write the file ourselves, then tell MediaStore about it.
            val dir = File(Environment.getExternalStoragePublicDirectory(rootDir), "AnyGallery")
            if (!dir.exists() && !dir.mkdirs()) throw IOException("Could not create folder")
            val file = FileOps.uniqueFile(dir, displayName)   // never overwrite an earlier save
            try { FileOutputStream(file).use { write(it) } }
            catch (e: Exception) { file.delete(); throw e }   // do not leave a broken half file
            MediaScannerConnection.scanFile(ctx, arrayOf(file.absolutePath), arrayOf(mime), null)
            return Uri.fromFile(file)
        }
    }
}
