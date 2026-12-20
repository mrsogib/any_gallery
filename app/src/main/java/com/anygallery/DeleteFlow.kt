package com.anygallery

import android.app.Activity
import android.os.Build
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog

/**
 * The one place that decides HOW an item is deleted (owner rules):
 *  1. Default: moves to Any Gallery Trash WITHOUT asking.
 *  2. If the user switched on "Ask before moving to Trash", a confirm dialog comes first.
 *  3. Files over 3 GB cannot be trashed: they are deleted PERMANENTLY, after a confirmation dialog (owner rule).
 *  4. Without direct file access on Android 11+ it falls back to the Android system Trash
 *     (reversible, but Android shows its own confirmation).
 *
 * Create it as an Activity field (it registers an Activity result launcher).
 */
class DeleteFlow(
    private val activity: ComponentActivity,
    private val onDeleted: (List<MediaItem>) -> Unit
) {
    // lazy: the Activity has no Context yet while its fields are being created
    private val prefs by lazy { Prefs(activity) }
    private var pending: List<MediaItem> = emptyList()

    private val launcher = activity.registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) onDeleted(pending)
        pending = emptyList()
    }

    fun delete(items: List<MediaItem>) {
        if (items.isEmpty()) return
        if (prefs.askBeforeDelete) {
            AlertDialog.Builder(activity)
                .setMessage(if (items.size == 1) "Move this item to Trash?" else "Move ${items.size} items to Trash?")
                .setPositiveButton("Move to Trash") { _, _ -> performDelete(items) }
                .setNegativeButton("Cancel", null)
                .show()
        } else {
            performDelete(items)
        }
    }

    private fun performDelete(items: List<MediaItem>) {
        val (ok, tooBig) = items.partition { it.size <= TrashManager.MAX_BYTES }
        // Owner rule: files over 3 GB cannot go to Trash, so they are deleted permanently - but only after a confirmation.
        if (tooBig.isNotEmpty()) confirmPermanent(tooBig)
        if (ok.isEmpty()) return

        if (Perms.hasDirectAccess(activity) && ok.all { it.path != null }) {
            // Silent path: move the real files into our Trash folder on a background thread.
            Thread {
                val moved = TrashManager.moveToTrash(activity.applicationContext, ok)
                activity.runOnUiThread {
                    if (moved.size < ok.size) activity.toast("${ok.size - moved.size} item(s) could not be moved.")
                    if (moved.isNotEmpty()) onDeleted(moved)
                }
            }.start()
        } else if (Build.VERSION.SDK_INT >= 30) {
            // Fallback: Android's own reversible Trash (asks the user once per request).
            pending = ok
            try {
                val pi = MediaStore.createTrashRequest(activity.contentResolver, ok.map { it.uri }, true)
                launcher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
            } catch (e: Exception) {
                pending = emptyList()
                activity.toast("Could not move to Trash: ${e.message}")
            }
        } else {
            activity.toast("Storage permission is needed to move files to Trash.")
        }
    }

    /** Always asks first: this delete cannot be undone. */
    private fun confirmPermanent(list: List<MediaItem>) {
        AlertDialog.Builder(activity)
            .setTitle("File over 3 GB")
            .setMessage("${list.size} file(s) are bigger than 3 GB and cannot go to Trash.\nDelete ${if (list.size == 1) "it" else "them"} permanently? This cannot be undone.")
            .setPositiveButton("Delete permanently") { _, _ -> deletePermanently(list) }
            .setNegativeButton("Keep", null)
            .show()
    }

    private fun deletePermanently(list: List<MediaItem>) {
        if (Perms.hasDirectAccess(activity) && list.all { it.path != null }) {
            Thread {
                val done = list.filter { FileOps.deleteForever(activity.applicationContext, it) }
                activity.runOnUiThread { if (done.isNotEmpty()) onDeleted(done) else activity.toast("Could not delete.") }
            }.start()
        } else if (Build.VERSION.SDK_INT >= 30) {
            pending = list
            try {
                val pi = MediaStore.createDeleteRequest(activity.contentResolver, list.map { it.uri })
                launcher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
            } catch (e: Exception) { pending = emptyList(); activity.toast("Could not delete: ${e.message}") }
        } else activity.toast("Storage permission is needed to delete.")
    }
}
