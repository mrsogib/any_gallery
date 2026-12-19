package com.anygallery

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer

/**
 * Lossless video cutter (no re-encoding = fast, no quality loss, no extra library).
 * It copies the compressed video/audio samples from the source into a new MP4 file.
 *
 * Two modes (owner rule: "keep" or "discard" the selected part, nothing else):
 *  - keepInside = true  : the new file contains ONLY [startUs, endUs].
 *  - keepInside = false : the new file contains everything EXCEPT [startUs, endUs].
 *
 * Known trade-off: video can only be cut cleanly on keyframes (full pictures), so
 *  - Keep mode starts at the keyframe just BEFORE the chosen start (a little extra at the start).
 *  - Discard mode resumes at the first keyframe AFTER the chosen end (a little extra removed).
 *  This is written in README so future developers can switch to re-encoding (Media3 Transformer)
 *  if frame-exact cuts are ever required.
 */
object VideoTrimmer {

    private class Segment(val fromUs: Long, val toUs: Long, val seekMode: Int)

    /** Blocking. Call from a background thread. Throws if the video cannot be cut. */
    fun trim(ctx: Context, uri: Uri, out: File, startUs: Long, endUs: Long, keepInside: Boolean) {
        val ex = MediaExtractor()
        var muxer: MediaMuxer? = null
        var started = false
        try {
            ex.setDataSource(ctx, uri, null)
            muxer = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            // Choose the audio and video tracks and create matching tracks in the new file.
            val trackMap = HashMap<Int, Int>()
            var bufferSize = 4 * 1024 * 1024
            for (i in 0 until ex.trackCount) {
                val format = ex.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (!mime.startsWith("video/") && !mime.startsWith("audio/")) continue
                ex.selectTrack(i)
                trackMap[i] = muxer.addTrack(format)
                if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                    bufferSize = maxOf(bufferSize, format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE))
                }
            }
            if (trackMap.isEmpty()) throw IOException("No audio or video found")

            // Keep the phone-held-sideways information so the result is not rotated.
            val r = MediaMetadataRetriever()
            try {
                r.setDataSource(ctx, uri)
                r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull()
                    ?.let { muxer.setOrientationHint(it) }
            } finally {
                r.release()
            }

            muxer.start()
            started = true

            val segments = if (keepInside) {
                listOf(Segment(startUs, endUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC))
            } else {
                listOf(
                    Segment(0L, startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC),
                    Segment(endUs, Long.MAX_VALUE, MediaExtractor.SEEK_TO_NEXT_SYNC)
                )
            }

            val buffer = ByteBuffer.allocate(bufferSize)
            val info = MediaCodec.BufferInfo()
            var outBase = 0L     // where the next segment starts in the new file's timeline
            var written = 0

            for (seg in segments) {
                ex.seekTo(seg.fromUs, seg.seekMode)
                var first = -1L
                var last = 0L
                while (true) {
                    val t = ex.sampleTime
                    if (t < 0 || t >= seg.toUs) break          // end of file or end of this segment
                    val outTrack = trackMap[ex.sampleTrackIndex]
                    if (outTrack == null) { ex.advance(); continue }
                    buffer.clear()
                    val size = ex.readSampleData(buffer, 0)
                    if (size < 0) break
                    if (first < 0) first = t
                    val keyFlag = if ((ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                    // Shift times so each segment starts right after the previous one (no gap).
                    info.set(0, size, outBase + maxOf(0L, t - first), keyFlag)
                    muxer.writeSampleData(outTrack, buffer, info)
                    written++
                    last = maxOf(last, t - first)
                    ex.advance()
                }
                if (first >= 0) outBase += last + 33_000L   // ~1 frame of spacing
            }
            if (written == 0) throw IOException("Nothing left to save")
        } finally {
            try { if (started) muxer?.stop() } catch (_: Exception) {}
            try { muxer?.release() } catch (_: Exception) {}
            ex.release()
        }
    }
}
