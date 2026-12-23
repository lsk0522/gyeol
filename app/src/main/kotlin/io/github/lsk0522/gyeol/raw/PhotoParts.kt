package io.github.lsk0522.gyeol.raw

import android.graphics.Bitmap
import io.github.lsk0522.gyeol.library.EditablePhoto
import java.nio.ByteBuffer

/**
 * Hands parts of a photo to image models and takes them back, with all that a raw photo knows.
 *
 * The native part of the app does it, because Android turns wide colours into narrow ones for everybody else.
 */
internal object PhotoParts {
    init {
        System.loadLibrary("gyeolraw")
    }

    /**
     * Writes red, green and blue from 0 to 1 for each pixel into [into], and [extra] behind them unless it is null.
     *
     * The part can reach past the edges, where the photo goes on as in a mirror.
     */
    fun read(photo: EditablePhoto, left: Int, top: Int, width: Int, height: Int, extra: Float?, into: ByteBuffer) {
        check(read(photo.bitmap, photo.fine?.values, photo.headroom, left, top, width, height, extra ?: -1f, into)) { "No pixels" }
    }

    /**
     * Puts what a model [made] of a part of [photo] into [result], which is [scale] times as large.
     *
     * @param made in rows of [madeWidth] pixels, of which [skip] on each side are left out
     * @param left where it belongs in [result], and how large it is there
     */
    fun write(
        photo: EditablePhoto, scale: Int, made: ByteBuffer, madeWidth: Int, skip: Int,
        left: Int, top: Int, width: Int, height: Int, result: EditablePhoto,
    ) = check(
        write(
            photo.bitmap, photo.fine?.values, photo.headroom, scale, made, madeWidth, skip, left, top, width, height,
            result.bitmap, result.fine?.values,
        ),
    ) { "No pixels" }

    /** Fills [result] with [amount] of [other] and the rest of [photo]. It can be [other] itself. */
    fun mix(photo: EditablePhoto, other: EditablePhoto, amount: Float, result: EditablePhoto) = check(
        mix(photo.bitmap, photo.fine?.values, other.bitmap, other.fine?.values, amount, result.bitmap, result.fine?.values),
    ) { "No pixels" }

    /** Room for as much as [like] knows, in another size. */
    fun fine(like: FinePixels, width: Int, height: Int): FinePixels = FinePixels(
        allocate(width.toLong() * height * FinePixels.BYTES_PER_PIXEL) ?: throw OutOfMemoryError("$width x $height"),
        width, height, like.headroom,
    )

    private val EditablePhoto.headroom: Float get() = fine?.headroom ?: 1f

    @JvmStatic
    private external fun read(
        bitmap: Bitmap, fine: ByteBuffer?, headroom: Float, left: Int, top: Int, width: Int, height: Int,
        extra: Float, into: ByteBuffer,
    ): Boolean

    @JvmStatic
    private external fun write(
        bitmap: Bitmap, fine: ByteBuffer?, headroom: Float, scale: Int, made: ByteBuffer, madeWidth: Int, skip: Int,
        left: Int, top: Int, width: Int, height: Int, result: Bitmap, fineResult: ByteBuffer?,
    ): Boolean

    @JvmStatic
    private external fun mix(
        bitmap: Bitmap, fine: ByteBuffer?, other: Bitmap, fineOther: ByteBuffer?, amount: Float,
        result: Bitmap, fineResult: ByteBuffer?,
    ): Boolean

    @JvmStatic
    external fun allocate(bytes: Long): ByteBuffer?
}
