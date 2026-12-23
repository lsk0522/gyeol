package io.github.lsk0522.gyeol.raw

import android.graphics.Bitmap
import android.util.Log
import androidx.annotation.Keep
import io.github.lsk0522.gyeol.core.edit.HeldBack
import io.github.lsk0522.gyeol.core.edit.RawTone
import io.github.lsk0522.gyeol.core.file.GYEOL_CAMERA
import java.io.Closeable
import java.nio.ByteBuffer

/**
 * A photo as the sensor saw it, read by the native part of the app in `src/main/cpp`.
 *
 * Belongs to one thread at a time.
 *
 * @property goesOn is told how far the work is, from 0 to 1, and stops it by saying false
 */
class RawFile private constructor(private val address: Long, private val goesOn: (Float) -> Boolean) : Closeable {
    /** The size of the full photo once upright. */
    val fullWidth: Int = fullWidth(address)
    val fullHeight: Int = fullHeight(address)

    /** Whether this app made the file, and not a camera. */
    val isOwn: Boolean = cameraName(address) == GYEOL_CAMERA

    /** Stops of light that belong on top of what the file says. */
    val baselineExposure: Float = baselineExposure(address)

    /** The size of what [develop] made. */
    val width: Int get() = width(address)
    val height: Int get() = height(address)

    /** The finished picture that the camera made, as a JPG file. */
    fun preview(): ByteArray? = preview(address)

    /** Works out the colours with the longer side at most [maxEdge] pixels. False when the file cannot be read. */
    fun develop(maxEdge: Int, isWide: Boolean): Boolean {
        val error = develop(address, maxEdge, isWide)
        if (error == NO_MEMORY || error == NO_MEMORY_FOR_ALL) throw OutOfMemoryError("Not enough memory for $fullWidth x $fullHeight")
        if (error != 0) Log.w("Gyeol", "Could not develop the photo: error $error")
        return error == 0
    }

    /** For [RawTone.of]. */
    fun brightness(): IntArray = brightness(address)

    /** Fills [plain], which has to be as large as the developed photo, and hands over the same with finer steps. */
    fun finish(tone: RawTone, plain: Bitmap): FinePixels? =
        finish(address, tone.fine(), tone.plain(), plain)?.let { FinePixels(it, width, height, tone.headroom) }

    override fun close() = close(address)

    @Keep // Called from the native part.
    private fun goesOn(part: Float): Boolean = goesOn.invoke(part)

    private external fun fullWidth(address: Long): Int
    private external fun fullHeight(address: Long): Int
    private external fun cameraName(address: Long): String
    private external fun baselineExposure(address: Long): Float
    private external fun width(address: Long): Int
    private external fun height(address: Long): Int
    private external fun preview(address: Long): ByteArray?
    private external fun develop(address: Long, maxEdge: Int, isWide: Boolean): Int
    private external fun brightness(address: Long): IntArray
    private external fun finish(address: Long, fine: ShortArray, plain: ByteArray, bitmap: Bitmap): ByteBuffer?
    private external fun close(address: Long)

    companion object {
        private const val NO_MEMORY = -100007
        private const val NO_MEMORY_FOR_ALL = -100009

        /** Whether this phone has the kind of processor that the native part was made for. */
        private val works: Boolean by lazy {
            try {
                System.loadLibrary("gyeolraw")
                true
            } catch (e: UnsatisfiedLinkError) {
                Log.w("Gyeol", "Raw photos cannot be read here", e)
                false
            }
        }

        /**
         * Null when [file] holds no raw photo, or one of an unknown kind.
         *
         * @param file the number of an open file, which is needed until [develop] is done
         */
        fun open(file: Int, goesOn: (Float) -> Boolean = { true }): RawFile? {
            if (!works) return null
            return open(file).takeIf { it != 0L }?.let { RawFile(it, goesOn) }
        }

        @JvmStatic
        private external fun open(file: Int): Long

        @JvmStatic
        internal external fun shrink(pixels: ByteBuffer, width: Int, height: Int, newWidth: Int, newHeight: Int): ByteBuffer?

        @JvmStatic
        internal external fun release(pixels: ByteBuffer)

        @JvmStatic
        internal external fun adopt(
            pixels: ByteBuffer, width: Int, height: Int, bitmap: Bitmap, plain: ByteArray, fine: ShortArray, inPlace: Boolean,
        ): ByteBuffer?
    }
}

/**
 * The pixels of a photo with finer steps and brighter whites than a bitmap can hold: red, green and blue of each as
 * half floats. They are stored values like those of a bitmap, but go on above 1.
 *
 * @property headroom the brightest light in it, where 1 is the white of a screen
 */
class FinePixels internal constructor(val values: ByteBuffer, val width: Int, val height: Int, val headroom: Float) :
    Closeable {
    fun shrunk(width: Int, height: Int): FinePixels? =
        RawFile.shrink(values, this.width, this.height, width, height)?.let { FinePixels(it, width, height, headroom) }

    /**
     * The same with whatever was painted into [bitmap], which was [plain][RawTone.plain] before.
     *
     * @param isCopy whether these pixels have to stay as they are
     */
    fun with(bitmap: Bitmap, isCopy: Boolean): FinePixels? {
        val pixels = RawFile.adopt(
            values, width, height, bitmap, HeldBack.plainOfFine(headroom), HeldBack.fineOfPlain(headroom), !isCopy,
        ) ?: return null
        return if (isCopy) FinePixels(pixels, width, height, headroom) else this
    }

    private var isClosed = false

    /** Gives the memory back at once instead of when Android tidies up. Nobody may use the pixels after this. */
    @Synchronized
    override fun close() {
        if (!isClosed) RawFile.release(values)
        isClosed = true
    }

    // This memory is not Android's own, so nobody else gives it back. Whoever still draws the pixels keeps them alive.
    @Suppress("removal", "unused")
    protected fun finalize() = close()

    companion object {
        const val BYTES_PER_PIXEL = 6
    }
}
