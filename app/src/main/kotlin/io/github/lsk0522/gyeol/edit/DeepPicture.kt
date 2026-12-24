package io.github.lsk0522.gyeol.edit

import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import androidx.core.graphics.createBitmap
import io.github.lsk0522.gyeol.core.edit.toLight
import io.github.lsk0522.gyeol.core.file.PhotoFacts
import io.github.lsk0522.gyeol.core.file.PictureColors
import io.github.lsk0522.gyeol.core.file.Rows
import io.github.lsk0522.gyeol.core.file.TiffWriter
import io.github.lsk0522.gyeol.core.file.writeDng
import io.github.lsk0522.gyeol.core.file.writeTiff
import io.github.lsk0522.gyeol.raw.PhotoParts
import io.github.lsk0522.gyeol.raw.RawFile
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import kotlin.math.roundToInt

/**
 * An edited photo with 16 bits for each red, green and blue, for files that hold that much.
 *
 * Its memory is not Android's own, because a large photo needs more than an app gets there.
 */
class DeepPicture(val width: Int, val height: Int, val colors: PictureColors) : Closeable {
    private val values: ByteBuffer =
        (PhotoParts.allocate(width.toLong() * height * BYTES) ?: throw OutOfMemoryError("$width x $height"))
            .order(ByteOrder.LITTLE_ENDIAN)

    /** Takes over the pixels of [part] from a drawn piece that starts at [left] and [top]. */
    fun put(pixels: FloatBuffer, pieceWidth: Int, left: Int, top: Int, part: Rect) {
        for (y in part.top until part.bottom) {
            var from = ((y - top) * pieceWidth + part.left - left) * 4
            var to = (y * width + part.left) * BYTES
            repeat(part.width()) {
                for (color in 0 until 3) {
                    values.putShort(to + 2 * color, (pixels.get(from + color).coerceIn(0f, 1f) * 65535).roundToInt().toShort())
                }
                from += 4
                to += BYTES
            }
        }
    }

    /** Lays [picture] on top, with its left and top edge there. */
    fun draw(picture: Bitmap, left: Int, top: Int) {
        val row = IntArray(picture.width)
        for (y in maxOf(top, 0) until minOf(top + picture.height, height)) {
            picture.getPixels(row, 0, picture.width, 0, y - top, picture.width, 1)
            for (x in maxOf(left, 0) until minOf(left + picture.width, width)) {
                val pixel = row[x - left]
                val covers = pixel ushr 24
                if (covers == 0) continue
                val at = (y * width + x) * BYTES
                for (color in 0 until 3) {
                    val above = (pixel shr 16 - 8 * color and 0xFF) * 257
                    val below = values.getShort(at + 2 * color).toInt() and 0xFFFF
                    values.putShort(at + 2 * color, ((below * (255 - covers) + above * covers) / 255).toShort())
                }
            }
        }
    }

    private fun rows(change: ((Int) -> Int)?): Rows = sequence {
        for (top in 0 until height step ROWS) {
            val part = ByteArray(minOf(ROWS, height - top) * width * BYTES)
            values.duplicate().apply { position(top * width * BYTES) }.get(part)
            if (change != null) {
                for (at in part.indices step 2) {
                    val new = change((part[at].toInt() and 0xFF) or (part[at + 1].toInt() and 0xFF shl 8))
                    part[at] = new.toByte()
                    part[at + 1] = (new shr 8).toByte()
                }
            }
            yield(part)
        }
    }

    fun writeTiff(file: File, facts: PhotoFacts, onProgress: (Float) -> Unit = {}) = write(file) { out ->
        writeTiff(width, height, ROWS, told(rows(null), onProgress), colors, facts, ::packed) { out.write(it) }
    }

    /** Writes what is seen as light, so that raw converters show it in the same way. */
    fun writeDng(file: File, facts: PhotoFacts, onProgress: (Float) -> Unit = {}) = write(file) { out ->
        val light = ShortArray(65536) { (toLight(it / 65535f) * 65535).roundToInt().toShort() }
        val small = small(PREVIEW)
        val preview = ByteArrayOutputStream().also { small.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
        writeDng(
            width, height, ROWS, told(rows { light[it].toInt() }, onProgress), 1f, colors, preview, small.width, small.height, facts,
        ) { out.write(it) }
    }

    private fun told(rows: Rows, onProgress: (Float) -> Unit): Rows =
        rows.onEachIndexed { index, _ -> onProgress((index * ROWS).toFloat() / height) }

    /** A copy that is at most [edge] pixels long. */
    fun small(edge: Int): Bitmap {
        val step = (maxOf(width, height) + edge - 1) / edge
        val across = maxOf(width / step, 1)
        val down = maxOf(height / step, 1)
        val pixels = IntArray(across * down) {
            val at = (it / across * step * width + it % across * step) * BYTES
            fun byte(color: Int) = values.get(at + 2 * color + 1).toInt() and 0xFF
            0xFF shl 24 or (byte(0) shl 16) or (byte(1) shl 8) or byte(2)
        }
        val room = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && colors == PictureColors.DISPLAY_P3) {
            createBitmap(across, down, colorSpace = android.graphics.ColorSpace.get(android.graphics.ColorSpace.Named.DISPLAY_P3))
        } else {
            createBitmap(across, down)
        }
        // Setting pixels would turn the colours, copying them does not.
        val bytes = ByteBuffer.allocate(pixels.size * 4)
        for (pixel in pixels) bytes.putInt(pixel shl 8 or 0xFF)
        bytes.rewind()
        room.copyPixelsFromBuffer(bytes)
        return room
    }

    override fun close() = RawFile.release(values)

    private companion object {
        const val BYTES = 6
        const val ROWS = 64
        const val PREVIEW = 1024

        fun packed(bytes: ByteArray): ByteArray {
            val deflater = Deflater(Deflater.BEST_SPEED)
            val room = ByteArrayOutputStream(bytes.size)
            DeflaterOutputStream(room, deflater, 1 shl 16).use { it.write(bytes) }
            deflater.end()
            return room.toByteArray()
        }

        fun write(file: File, make: (java.io.OutputStream) -> ByteArray) {
            val start = file.outputStream().buffered(1 shl 16).use(make)
            RandomAccessFile(file, "rw").use {
                it.seek(TiffWriter.START_AT)
                it.write(start)
            }
        }
    }
}
