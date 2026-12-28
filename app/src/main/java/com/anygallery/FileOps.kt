package com.anygallery

import android.content.Context
import android.media.MediaScannerConnection
import java.io.File

/**
 * Copy / move / rename / create folder.
 * WHY plain File operations: the owner's phone has "All files access", so real files can be handled
 * directly (fast, no per-file dialog). Blocking - call from a background thread.
 */
object FileOps {

    /** A name that does not exist yet in [dir] ("photo (1).jpg", "photo (2).jpg" ...). */
    fun uniqueFile(dir: File, name: String): File {
        var f = File(dir, name)
        val base = f.nameWithoutExtension
        val ext = if (f.extension.isEmpty()) "" else "." + f.extension
        var n = 1
        while (f.exists()) { f = File(dir, "$base ($n)$ext"); n++ }
        return f
    }

    private fun scan(ctx: Context, path: String) {
        MediaScannerConnection.scanFile(ctx, arrayOf(path), null, null)
    }

    /** What: copy that leaves no half file. How: delete [dst] on any error. Why: one shared, safe copy for the app. */
    private fun copyFile(src: File, dst: File): Boolean = try {
        src.inputStream().use { i -> dst.outputStream().use { o -> i.copyTo(o, 1 shl 16) } }
        if (dst.length() == src.length()) true else { dst.delete(); false }
    } catch (e: Exception) { dst.delete(); false }

    /** Fast rename, else copy then delete (SD card). Also used by TrashManager. */
    fun moveFile(src: File, dst: File): Boolean {
        if (src.renameTo(dst)) return true
        if (!copyFile(src, dst)) return false
        if (src.delete()) return true
        dst.delete()
        return false
    }

    /** Copies or moves items into [destDir]. Returns how many worked. */
    fun transfer(ctx: Context, items: List<MediaItem>, destDir: File, move: Boolean): Int {
        if (!destDir.exists()) destDir.mkdirs()
        var done = 0
        for (item in items) {
            val path = item.path ?: continue
            val src = File(path)
            if (!src.exists() || src.parentFile?.absolutePath == destDir.absolutePath) continue
            val dst = uniqueFile(destDir, item.name)
            val ok = if (move) moveFile(src, dst) else copyFile(src, dst)
            if (!ok) continue
            done++
            scan(ctx, dst.absolutePath)
            if (move) {
                try { ctx.contentResolver.delete(item.uri, null, null) } catch (e: Exception) { /* scanner below */ }
                scan(ctx, path)
                Favs.rename(ctx, path, dst.absolutePath)
            }
        }
        return done
    }

    /** Renames one file (keeps the extension if the user leaves it out). */
    fun rename(ctx: Context, item: MediaItem, newName: String): Boolean {
        val path = item.path ?: return false
        val src = File(path)
        var name = newName.trim().replace("/", "")
        if (name.isEmpty()) return false
        if (!name.contains('.') && src.extension.isNotEmpty()) name += "." + src.extension
        val dst = File(src.parentFile, name)
        if (dst.exists() || !src.renameTo(dst)) return false
        try { ctx.contentResolver.delete(item.uri, null, null) } catch (e: Exception) { }
        scan(ctx, path)
        scan(ctx, dst.absolutePath)
        Favs.rename(ctx, path, dst.absolutePath)
        return true
    }

    /** Permanently deletes a real file (only used for files over 3 GB, after the user confirmed). */
    fun deleteForever(ctx: Context, item: MediaItem): Boolean {
        val path = item.path ?: return false
        val ok = File(path).delete()
        try { ctx.contentResolver.delete(item.uri, null, null) } catch (e: Exception) { }
        scan(ctx, path)
        return ok
    }
}
