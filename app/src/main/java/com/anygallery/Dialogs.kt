package com.anygallery

import android.app.Activity
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.os.Environment
import android.text.format.DateFormat
import android.text.format.Formatter
import android.widget.EditText
import androidx.appcompat.app.AlertDialog
import java.io.File
import java.util.Date

/** Small reusable dialogs. */
object Dialogs {

    /** Asks for one line of text. */
    fun prompt(a: Activity, title: String, initial: String, ok: String = "OK", cb: (String) -> Unit) {
        val input = EditText(a).apply {
            setText(initial); setSelection(initial.length); setSingleLine(); setTextColor(C.TEXT)
        }
        AlertDialog.Builder(a).setTitle(title).setView(input)
            .setPositiveButton(ok) { _, _ -> cb(input.text.toString()) }
            .setNegativeButton("Cancel", null).show()
    }

    /**
     * Pick a destination folder for Copy / Move. First entry creates a new folder
     * (under Pictures, remembered so it also shows while empty).
     */
    fun pickFolder(a: Activity, buckets: List<Bucket>, title: String, cb: (File) -> Unit) {
        val usable = buckets.filter { it.dir != null }
        val names = arrayOf("+  New folder\u2026") + usable.map { it.name }.toTypedArray()
        AlertDialog.Builder(a).setTitle(title).setItems(names) { _, which ->
            if (which == 0) {
                prompt(a, "New folder", "", "Create") { n ->
                    val name = n.trim().replace("/", "")
                    if (name.isEmpty()) return@prompt
                    val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), name)
                    if (!dir.exists() && !dir.mkdirs()) { a.toast("Could not create the folder."); return@prompt }
                    val p = Prefs(a); p.customFolders = p.customFolders + dir.absolutePath
                    cb(dir)
                }
            } else cb(File(usable[which - 1].dir!!))
        }.setNegativeButton("Cancel", null).show()
    }

    /** Name, place, size, resolution and date of one item. */
    fun info(a: Activity, item: MediaItem) {
        var res = ""
        try {
            if (item.isVideo) {
                val r = MediaMetadataRetriever()
                r.setDataSource(a, item.uri)
                val w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                val h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                r.release()
                res = "$w \u00D7 $h  \u00B7  ${formatTime(item.durationMs)}"
            } else {
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                a.contentResolver.openInputStream(item.uri)?.use { BitmapFactory.decodeStream(it, null, o) }
                if (o.outWidth > 0) res = "${o.outWidth} \u00D7 ${o.outHeight}  (${"%.1f".format(o.outWidth * o.outHeight / 1_000_000.0)} MP)"
            }
        } catch (e: Exception) { }
        val text = buildString {
            append("Name: ${item.name}\n")
            append("Type: ${item.mime}\n")
            append("Size: ${Formatter.formatFileSize(a, item.size)}\n")
            if (res.isNotEmpty()) append("Resolution: $res\n")
            append("Date: ${DateFormat.format("d MMM yyyy, HH:mm", Date(item.dateMs))}\n")
            append("Folder: ${item.dir ?: item.bucketName}")
        }
        AlertDialog.Builder(a).setTitle("Details").setMessage(text).setPositiveButton("OK", null).show()
    }
}
