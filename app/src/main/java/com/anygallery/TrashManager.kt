package com.anygallery

import android.content.Context
import android.media.MediaScannerConnection
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** One item sitting in Any Gallery's Trash. */
data class TrashEntry(
    val id: String,            // also the file name inside the trash folder
    val name: String,          // original display name
    val originalPath: String,  // where it goes back to on Restore
    val mime: String,
    val size: Long,
    val trashedAt: Long,       // time it was moved here (ms): each item keeps its OWN clock
    val isVideo: Boolean
)

/**
 * Any Gallery's own Trash (owner rules).
 *  - Delete from the gallery moves the file here. Nothing is deleted for good at that moment.
 *  - Files up to 3 GB are accepted (MAX_BYTES).
 *  - Each item is removed automatically ONLY when ITS OWN age reaches 45 days (RETENTION_DAYS).
 *    The 45 days are counted per item from when it was trashed, never "everything every 45 days".
 *
 * WHY our own folder instead of the Android system Trash: the system Trash always shows a
 * confirmation dialog and keeps items only 30 days. The owner wants silent + 45 days.
 *
 * Folder: <app external files dir>/trash/  holds the files (named by id), an index.json list
 * with the details, and a .nomedia file so the trash files never appear in other gallery apps.
 */
object TrashManager {
    const val MAX_BYTES = 3L * 1024 * 1024 * 1024   // 3 GB
    const val RETENTION_DAYS = 45
    private const val DAY_MS = 24L * 60 * 60 * 1000
    private val lock = Any()

    fun dir(ctx: Context): File {
        val base = ctx.getExternalFilesDir(null) ?: ctx.filesDir
        val d = File(base, "trash")
        if (!d.exists()) d.mkdirs()
        val nomedia = File(d, ".nomedia")
        if (!nomedia.exists()) runCatching { nomedia.createNewFile() }
        return d
    }

    fun fileFor(ctx: Context, e: TrashEntry): File = File(dir(ctx), e.id)

    /** Whole days left before this item is auto-removed (never below 0). */
    fun daysLeft(e: TrashEntry): Int {
        val left = e.trashedAt + RETENTION_DAYS * DAY_MS - System.currentTimeMillis()
        return if (left <= 0) 0 else ((left + DAY_MS - 1) / DAY_MS).toInt()
    }

    // ---------- index file (list of entries) ----------

    private fun indexFile(ctx: Context) = File(dir(ctx), "index.json")

    private fun readIndex(ctx: Context): MutableList<TrashEntry> {
        val f = indexFile(ctx)
        if (!f.exists()) return mutableListOf()
        return try {
            val arr = JSONArray(f.readText())
            MutableList(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                TrashEntry(
                    o.getString("id"), o.getString("name"), o.getString("path"), o.getString("mime"),
                    o.getLong("size"), o.getLong("at"), o.getBoolean("video")
                )
            }
        } catch (e: Exception) {
            mutableListOf()
        }
    }

    /** Writes to a temp file first, then renames: a crash can never leave a half-written index. */
    private fun writeIndex(ctx: Context, list: List<TrashEntry>) {
        val arr = JSONArray()
        for (e in list) {
            arr.put(JSONObject().apply {
                put("id", e.id); put("name", e.name); put("path", e.originalPath); put("mime", e.mime)
                put("size", e.size); put("at", e.trashedAt); put("video", e.isVideo)
            })
        }
        val tmp = File(dir(ctx), "index.json.tmp")
        tmp.writeText(arr.toString())
        if (!tmp.renameTo(indexFile(ctx))) {
            indexFile(ctx).delete()
            tmp.renameTo(indexFile(ctx))
        }
    }

    fun list(ctx: Context): List<TrashEntry> = synchronized(lock) {
        readIndex(ctx).sortedByDescending { it.trashedAt }
    }

    // ---------- moving files ----------

    /** Fast rename when on the same storage, otherwise copy then delete (SD card case). */
    private fun moveFile(src: File, dst: File): Boolean {
        if (src.renameTo(dst)) return true
        return try {
            src.inputStream().use { i -> dst.outputStream().use { o -> i.copyTo(o, 1 shl 16) } }
            if (dst.length() == src.length() && src.delete()) true else { dst.delete(); false }
        } catch (e: Exception) {
            dst.delete()
            false
        }
    }

    /** Tells Android the file path changed so the gallery lists update. */
    private fun scan(ctx: Context, path: String, mime: String?) {
        MediaScannerConnection.scanFile(ctx, arrayOf(path), if (mime != null) arrayOf(mime) else null, null)
    }

    /**
     * Moves items into Trash. Needs direct file access (see Perms.hasDirectAccess).
     * Returns the items that were really moved. Blocking: call from a background thread.
     */
    fun moveToTrash(ctx: Context, items: List<MediaItem>): List<MediaItem> = synchronized(lock) {
        val index = readIndex(ctx)
        val moved = ArrayList<MediaItem>()
        for (item in items) {
            val path = item.path ?: continue
            val src = File(path)
            if (!src.exists() || src.length() > MAX_BYTES) continue
            val id = UUID.randomUUID().toString()
            val dst = File(dir(ctx), id)
            if (!moveFile(src, dst)) continue
            index.add(TrashEntry(id, item.name, path, item.mime, dst.length(), System.currentTimeMillis(), item.isVideo))
            writeIndex(ctx, index) // save after EVERY item, so a crash cannot orphan a file
            moved.add(item)
            // Remove the old row from the system media list (the file is gone from there now).
            try { ctx.contentResolver.delete(item.uri, null, null) } catch (e: Exception) { /* scanner below */ }
            scan(ctx, path, null)
        }
        moved
    }

    /** Puts an item back where it came from (adds " (restored)" if that name is taken). */
    fun restore(ctx: Context, e: TrashEntry): Boolean = synchronized(lock) { restoreLocked(ctx, e) }

    private fun restoreLocked(ctx: Context, e: TrashEntry): Boolean {
        val src = fileFor(ctx, e)
        val index = readIndex(ctx)
        if (!src.exists()) { // file vanished: just forget the entry
            index.removeAll { it.id == e.id }
            writeIndex(ctx, index)
            return false
        }
        var dest = File(e.originalPath)
        dest.parentFile?.mkdirs()
        var n = 1
        while (dest.exists()) {
            val base = dest.nameWithoutExtension
            val ext = if (dest.extension.isEmpty()) "" else "." + dest.extension
            dest = File(dest.parentFile, "$base (restored${if (n > 1) " $n" else ""})$ext")
            n++
        }
        if (!moveFile(src, dest)) return false
        index.removeAll { it.id == e.id }
        writeIndex(ctx, index)
        scan(ctx, dest.absolutePath, e.mime)
        return true
    }

    /** The ONLY way to delete for good by hand. The Trash screen asks the user first. */
    fun deleteForever(ctx: Context, e: TrashEntry) = synchronized(lock) {
        fileFor(ctx, e).delete()
        val index = readIndex(ctx)
        index.removeAll { it.id == e.id }
        writeIndex(ctx, index)
    }

    /**
     * Auto clean-up. Removes only the items whose OWN age is 45 days or more.
     * Runs when the app opens. Younger items are never touched.
     * Returns how many were removed.
     */
    fun purgeExpired(ctx: Context): Int = synchronized(lock) {
        val now = System.currentTimeMillis()
        val index = readIndex(ctx)
        var removed = 0
        val it = index.iterator()
        while (it.hasNext()) {
            val e = it.next()
            val file = fileFor(ctx, e)
            val expired = now - e.trashedAt >= RETENTION_DAYS * DAY_MS
            if (expired || !file.exists()) {
                if (expired) file.delete()
                it.remove()
                removed++
            }
        }
        if (removed > 0) writeIndex(ctx, index)
        removed
    }
}
