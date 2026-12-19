package com.anygallery

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.media.MediaMetadataRetriever
import android.os.Build
import android.util.Size
import androidx.annotation.RequiresApi
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.FileInputStream
import java.io.InputStream

/**
 * Picture loading helpers (thumbnails, full screen, editor).
 * EXIF = Exchangeable Image File Format: the tag inside a photo that says how it must be rotated.
 * WHY our own loader: keeps the app free of third-party libraries (simple, small).
 */
object ImageIO {

    // ---- sample size maths (BitmapFactory can only shrink by powers of two) ----

    /** Biggest shrink that still keeps the picture at least [target] px on both sides. */
    private fun sampleAtLeast(w: Int, h: Int, target: Int): Int {
        var s = 1
        while (w / (s * 2) >= target && h / (s * 2) >= target) s *= 2
        return s
    }

    /** Smallest shrink that makes the longest side <= [max]. */
    private fun sampleAtMost(w: Int, h: Int, max: Int): Int {
        var s = 1
        while (maxOf(w, h) / s > max) s *= 2
        return s
    }

    // ---- EXIF rotation ----

    private fun exifMatrix(open: () -> InputStream?): Matrix? {
        val orientation = try {
            open()?.use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }
        } catch (e: Exception) { null } ?: ExifInterface.ORIENTATION_NORMAL
        val m = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> m.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { m.postRotate(90f); m.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> { m.postRotate(-90f); m.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(-90f)
            else -> return null
        }
        return m
    }

    private fun applyMatrix(b: Bitmap, m: Matrix?): Bitmap =
        if (m == null) b else Bitmap.createBitmap(b, 0, 0, b.width, b.height, m, true)

    private fun scaleDown(b: Bitmap, size: Int): Bitmap {
        val longest = maxOf(b.width, b.height)
        if (longest <= size) return b
        val k = size.toFloat() / longest
        return Bitmap.createScaledBitmap(b, maxOf(1, (b.width * k).toInt()), maxOf(1, (b.height * k).toInt()), true)
    }

    // ---- decoding from a content uri ----

    private fun bounds(ctx: Context, uri: android.net.Uri): Pair<Int, Int>? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
        return if (o.outWidth > 0 && o.outHeight > 0) o.outWidth to o.outHeight else null
    }

    private fun decode(ctx: Context, uri: android.net.Uri, sample: Int): Bitmap? {
        val o = BitmapFactory.Options().apply { inSampleSize = sample }
        return ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
    }

    /** Picture at least [target] px, rotated correctly. */
    fun decodeAtLeast(ctx: Context, uri: android.net.Uri, target: Int): Bitmap? {
        val (w, h) = bounds(ctx, uri) ?: return null
        val b = decode(ctx, uri, sampleAtLeast(w, h, target)) ?: return null
        return applyMatrix(b, exifMatrix { ctx.contentResolver.openInputStream(uri) })
    }

    /** Picture for the editor: longest side <= [maxSide], rotated correctly. */
    fun decodeForEdit(ctx: Context, uri: android.net.Uri, maxSide: Int): Bitmap? {
        val (w, h) = bounds(ctx, uri) ?: return null
        val b = decode(ctx, uri, sampleAtMost(w, h, maxSide)) ?: return null
        return applyMatrix(b, exifMatrix { ctx.contentResolver.openInputStream(uri) })
    }

    // ---- thumbnails ----

    /** Grid thumbnail for a gallery item. */
    fun thumb(ctx: Context, item: MediaItem, sizePx: Int): Bitmap? {
        if (Build.VERSION.SDK_INT >= 29) {
            // Android 10+: the system makes correct thumbnails for images AND videos.
            return ctx.contentResolver.loadThumbnail(item.uri, Size(sizePx, sizePx), null)
        }
        if (item.isVideo) return videoFrame(sizePx) { it.setDataSource(ctx, item.uri) }
        val (w, h) = bounds(ctx, item.uri) ?: return null
        val b = decode(ctx, item.uri, sampleAtLeast(w, h, sizePx)) ?: return null
        if (item.orientation == 0) return b
        return applyMatrix(b, Matrix().apply { postRotate(item.orientation.toFloat()) })
    }

    /** Thumbnail for a file in our Trash folder. */
    fun thumbFromFile(path: String, isVideo: Boolean, sizePx: Int): Bitmap? {
        if (isVideo) return videoFrame(sizePx) { it.setDataSource(path) }
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, o)
        if (o.outWidth <= 0) return null
        val o2 = BitmapFactory.Options().apply { inSampleSize = sampleAtLeast(o.outWidth, o.outHeight, sizePx) }
        val b = BitmapFactory.decodeFile(path, o2) ?: return null
        return applyMatrix(b, exifMatrix { FileInputStream(File(path)) })
    }

    /** One frame of a video, shrunk to [size]. */
    private fun videoFrame(size: Int, setSource: (MediaMetadataRetriever) -> Unit): Bitmap? {
        val r = MediaMetadataRetriever()
        return try {
            setSource(r)
            val f = r.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: r.getFrameAtTime(0L) ?: return null
            scaleDown(f, size)
        } catch (e: Exception) {
            null
        } finally {
            try { r.release() } catch (_: Exception) {}
        }
    }

    // ---- full screen viewer ----

    /** Picture for the viewer. On Android 9+ also supports animated GIF/WebP and HEIC. */
    fun loadFull(ctx: Context, uri: android.net.Uri, targetSide: Int): Drawable? {
        if (Build.VERSION.SDK_INT >= 28) {
            try {
                return decodeWithDecoder(ctx, uri, targetSide)
            } catch (e: Exception) {
                // fall through to the classic decoder
            }
        }
        val b = decodeAtLeast(ctx, uri, targetSide) ?: return null
        return BitmapDrawable(ctx.resources, b)
    }

    @RequiresApi(28)
    private fun decodeWithDecoder(ctx: Context, uri: android.net.Uri, targetSide: Int): Drawable {
        val src = ImageDecoder.createSource(ctx.contentResolver, uri)
        return ImageDecoder.decodeDrawable(src) { decoder, info, _ ->
            val s = sampleAtLeast(info.size.width, info.size.height, targetSide)
            if (s > 1) decoder.setTargetSampleSize(s)
        }
    }
}
