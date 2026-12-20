@file:OptIn(UnstableApi::class)

package com.anygallery

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import java.io.File

/**
 * Frame-exact video cutting (owner prefers exact over keyframe-snapped).
 * Uses Media3 Transformer: it re-encodes the video, so the cut lands on the exact millisecond.
 * Trade-off: slower than the lossless cutter (VideoTrimmer) and the video is compressed once more.
 * Discard mode = two clips (before and after the selection) joined into one file.
 * MUST be started from the main (UI) thread; the callbacks also come back on it.
 */
object ExactTrimmer {

    fun trim(
        ctx: Context, uri: Uri, out: File, startMs: Long, endMs: Long, durationMs: Long, keepInside: Boolean,
        done: () -> Unit, failed: (Exception) -> Unit
    ) {
        fun clip(from: Long, to: Long?): EditedMediaItem {
            val cc = MediaItem.ClippingConfiguration.Builder().setStartPositionMs(from).apply { if (to != null) setEndPositionMs(to) }.build()
            return EditedMediaItem.Builder(MediaItem.Builder().setUri(uri).setClippingConfiguration(cc).build()).build()
        }
        val parts = ArrayList<EditedMediaItem>()
        if (keepInside) {
            parts.add(clip(startMs, endMs))
        } else {
            if (startMs > 0) parts.add(clip(0, startMs))
            if (endMs < durationMs) parts.add(clip(endMs, null))
        }
        if (parts.isEmpty()) { failed(IllegalStateException("Nothing left to save")); return }
        val composition = Composition.Builder(EditedMediaItemSequence(parts)).build()
        val transformer = Transformer.Builder(ctx).addListener(object : Transformer.Listener {
            override fun onCompleted(composition: Composition, exportResult: ExportResult) { done() }
            override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) { failed(exportException) }
        }).build()
        transformer.start(composition, out.absolutePath)
    }
}
