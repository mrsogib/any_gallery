package com.anygallery

import android.graphics.Bitmap
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer

/**
 * Undo / Redo for the editor.
 * WHY on disk: a 12-megapixel picture is ~50 MB in memory. Keeping 10+ undo steps in RAM would crash
 * old phones, so each step is written to the app cache folder as raw pixels and read back when needed.
 */
class History(private val dir: File, private val maxSteps: Int = 12) {

    private class Step(val file: File, val w: Int, val h: Int)

    private val undo = ArrayList<Step>()
    private val redo = ArrayList<Step>()
    private var counter = 0

    val canUndo get() = undo.isNotEmpty()
    val canRedo get() = redo.isNotEmpty()

    init { dir.mkdirs(); dir.listFiles()?.forEach { it.delete() } }  // start clean every edit session

    private fun write(b: Bitmap): Step {
        val f = File(dir, "step_${counter++}.raw")
        val rows = 128
        val ints = IntArray(b.width * rows)
        FileOutputStream(f).channel.use { ch ->
            var y = 0
            while (y < b.height) {
                val n = minOf(rows, b.height - y)
                b.getPixels(ints, 0, b.width, 0, y, b.width, n)
                val buf = ByteBuffer.allocate(b.width * n * 4)
                buf.asIntBuffer().put(ints, 0, b.width * n)
                while (buf.hasRemaining()) ch.write(buf)   // one write may store only a part
                y += n
            }
        }
        return Step(f, b.width, b.height)
    }

    private fun read(s: Step): Bitmap {
        val b = Bitmap.createBitmap(s.w, s.h, Bitmap.Config.ARGB_8888)
        val rows = 128
        val ints = IntArray(s.w * rows)
        FileInputStream(s.file).channel.use { ch ->
            var y = 0
            while (y < s.h) {
                val n = minOf(rows, s.h - y)
                val buf = ByteBuffer.allocate(s.w * n * 4)
                while (buf.hasRemaining()) if (ch.read(buf) < 0) break
                buf.flip()
                buf.asIntBuffer().get(ints, 0, s.w * n)
                b.setPixels(ints, 0, s.w, 0, y, s.w, n)
                y += n
            }
        }
        s.file.delete()
        return b
    }

    /** Remember [before] (the picture as it was) so it can be restored. Clears Redo. */
    fun push(before: Bitmap) {
        redo.forEach { it.file.delete() }
        redo.clear()
        undo.add(write(before))
        while (undo.size > maxSteps) undo.removeAt(0).file.delete()
    }

    /** Returns the previous picture, remembering [current] for Redo. */
    fun undo(current: Bitmap): Bitmap? {
        if (undo.isEmpty()) return null
        redo.add(write(current))
        return read(undo.removeAt(undo.size - 1))
    }

    fun redo(current: Bitmap): Bitmap? {
        if (redo.isEmpty()) return null
        undo.add(write(current))
        return read(redo.removeAt(redo.size - 1))
    }

    fun clear() {
        (undo + redo).forEach { it.file.delete() }
        undo.clear(); redo.clear()
    }
}
