package com.anygallery

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity

/**
 * Entry point for "open this photo/video with a gallery" requests from OTHER apps:
 * the stock camera's thumbnail / gallery button, file managers, chat apps (VIEW),
 * and the camera's REVIEW action. It has no screen: it finds the item, fills [ViewerSession]
 * with the other items of the same folder (so swiping works) and opens [ViewerActivity].
 */
class OpenActivity : AppCompatActivity() {

    private val permLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { go() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent.data == null) { finish(); return }
        if (Perms.hasRead(this)) go() else permLauncher.launch(Perms.readPermissions())
    }

    private fun go() {
        val uri = intent.data ?: run { finish(); return }
        Thread {
            // Without permission we still open the one photo the other app gave us access to.
            val all = if (Perms.hasRead(this)) MediaRepository.loadAll(applicationContext) else emptyList()
            val match = find(all, uri)
            val list = if (match != null) all.filter { it.bucketId == match.bucketId } else listOf(single(uri))
            val pos = if (match != null) list.indexOf(match).coerceAtLeast(0) else 0
            runOnUiThread {
                ViewerSession.items = list
                startActivity(Intent(this, ViewerActivity::class.java).putExtra("pos", pos)
                    .setData(uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))   // passes the other app's access on
                finish()
            }
        }.start()
    }

    /** Matches the incoming address with an item we already know (MediaStore id, or file path). */
    private fun find(all: List<MediaItem>, uri: Uri): MediaItem? {
        all.firstOrNull { it.key == uri.toString() }?.let { return it }
        if (uri.scheme == "file") return all.firstOrNull { it.path != null && it.path == uri.path }
        val id = uri.lastPathSegment ?: return null
        if (!id.all { it.isDigit() }) return null
        val video = uri.toString().contains("/video/")
        return all.firstOrNull { it.uri.lastPathSegment == id && it.isVideo == video }
    }

    /** A one-item list for addresses that are not in the media list (private camera folder, share links...). */
    private fun single(uri: Uri): MediaItem {
        var mime = intent.type
        if (mime == null || mime.endsWith("/*")) mime = contentResolver.getType(uri) ?: mime ?: "image/*"
        var name = uri.lastPathSegment ?: "Photo"
        var size = 0L
        runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use {
                if (it.moveToFirst()) {
                    it.getString(0)?.let { n -> name = n }
                    size = it.getLong(1)
                }
            }
        }
        val path = if (uri.scheme == "file") uri.path else null
        return MediaItem(uri, name, mime, size, System.currentTimeMillis(), 0L, "", path, mime.startsWith("video"), 0L, 0)
    }
}
