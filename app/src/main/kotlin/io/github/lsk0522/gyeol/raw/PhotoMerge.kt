package io.github.lsk0522.gyeol.raw

import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.os.Build
import androidx.core.graphics.createBitmap
import io.github.lsk0522.gyeol.core.file.PhotoFacts
import io.github.lsk0522.gyeol.core.file.PictureColors
import io.github.lsk0522.gyeol.core.file.TiffWriter
import io.github.lsk0522.gyeol.core.file.writeDng
import io.github.lsk0522.gyeol.library.EditablePhoto
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer

/** Makes one photo out of several. Everything but [stop] and [progress] belongs to one thread. */
class PhotoMerge(private val isWide: Boolean) : Closeable {
    enum class Problem { NONE, NO_MATCH, NO_MEMORY, STOPPED }

    /** How a wide view is laid onto flat paper. The order is known to the native part. */
    enum class Shape { ROUND, CYLINDER, FLAT }

    private val address = create().also { if (it == 0L) throw OutOfMemoryError("No room to merge photos") }

    /** @param focal how far away the view seems, in pixels of the photo's bitmap, or 0 when nobody knows */
    fun add(photo: EditablePhoto, focal: Float) {
        val done = add(address, photo.bitmap, photo.fine?.values, photo.fine?.headroom ?: 1f, focal, isWide && !photo.isWide)
        if (!done) throw OutOfMemoryError("No room for another photo")
    }

    /** One photo with the light of all. @param cleans how eagerly things that moved are taken from one photo, 0 to 3 */
    fun mergeLight(aligns: Boolean, cleans: Int): Problem = Problem.entries[run(address, -1, 1, aligns, cleans, false, 0)]

    /** One wide photo. @param together how many photos in a row show the same with different light */
    fun mergeViews(shape: Shape, together: Int, crops: Boolean, mostPixels: Long): Problem =
        Problem.entries[run(address, shape.ordinal, together, true, 2, crops, mostPixels)]

    val width: Int get() = width(address)
    val height: Int get() = height(address)

    /** How many of the photos are in the result. Those that do not belong to the others are left out. */
    val used: Int get() = used(address)
    val progress: Float get() = progress(address)

    fun stop() = stop(address)

    private val colors get() = if (isWide) PictureColors.DISPLAY_P3 else PictureColors.SRGB

    /** The result with at most [edge] pixels along each side. */
    fun picture(edge: Int): Bitmap {
        val part = minOf(1f, edge.toFloat() / maxOf(width, height))
        val across = (width * part).toInt().coerceAtLeast(1)
        val down = (height * part).toInt().coerceAtLeast(1)
        val room = if (isWide && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            createBitmap(across, down, colorSpace = ColorSpace.get(ColorSpace.Named.DISPLAY_P3))
        } else {
            createBitmap(across, down)
        }
        check(shrink(address, room)) { "No pixels" }
        return room
    }

    /** Keeps all of the light, so that it can be edited like a raw photo. */
    fun writeDng(file: File, facts: PhotoFacts, onProgress: (Float) -> Unit) {
        val small = picture(PREVIEW)
        val preview = ByteArrayOutputStream().also { small.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
        val width = width
        val height = height
        val rows = sequence {
            for (top in 0 until height step ROWS) {
                val part = ByteArray(minOf(ROWS, height - top) * width * 6)
                rows(address, top, part)
                yield(part)
                onProgress(top.toFloat() / height)
            }
        }
        val start = file.outputStream().buffered(1 shl 16).use { out ->
            writeDng(width, height, ROWS, rows, headroom(address), colors, preview, small.width, small.height, facts) { out.write(it) }
        }
        RandomAccessFile(file, "rw").use {
            it.seek(TiffWriter.START_AT)
            it.write(start)
        }
    }

    override fun close() = destroy(address)

    private companion object {
        const val ROWS = 64
        const val PREVIEW = 1024

        init {
            System.loadLibrary("gyeolraw")
        }

        @JvmStatic private external fun create(): Long

        @JvmStatic private external fun destroy(address: Long)

        @JvmStatic
        private external fun add(
            address: Long, bitmap: Bitmap, fine: ByteBuffer?, headroom: Float, focal: Float, widens: Boolean,
        ): Boolean

        @JvmStatic
        private external fun run(
            address: Long, shape: Int, together: Int, aligns: Boolean, cleans: Int, crops: Boolean, mostPixels: Long,
        ): Int

        @JvmStatic private external fun progress(address: Long): Float

        @JvmStatic private external fun stop(address: Long)

        @JvmStatic private external fun width(address: Long): Int

        @JvmStatic private external fun height(address: Long): Int

        @JvmStatic private external fun used(address: Long): Int

        @JvmStatic private external fun headroom(address: Long): Float

        @JvmStatic private external fun rows(address: Long, top: Int, into: ByteArray)

        @JvmStatic private external fun shrink(address: Long, bitmap: Bitmap): Boolean
    }
}
