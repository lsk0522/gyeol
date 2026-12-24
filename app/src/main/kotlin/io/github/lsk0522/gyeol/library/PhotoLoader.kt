package io.github.lsk0522.gyeol.library

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.util.Log
import android.util.Size
import androidx.annotation.RequiresApi
import androidx.core.graphics.scale
import androidx.exifinterface.media.ExifInterface
import io.github.lsk0522.gyeol.core.edit.LocalMaps
import io.github.lsk0522.gyeol.core.edit.Picture
import io.github.lsk0522.gyeol.raw.FinePixels
import io.github.lsk0522.gyeol.raw.developRaw
import io.github.lsk0522.gyeol.raw.rawSize
import java.io.IOException
import java.io.InputStream
import java.lang.ref.SoftReference
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Opens a photo upright, shrunk so its longer side is at most [maxEdge] pixels.
 *
 * Null when the file is damaged, gone, or no longer allowed. Works for the gallery and for picked files alike.
 */
suspend fun ContentResolver.loadPhoto(uri: Uri, maxEdge: Int): Bitmap? = load(uri, maxEdge, toEdit = false)?.bitmap

/**
 * A photo whose pixels can be worked on.
 *
 * @property width the size of the full photo once upright, which [bitmap] can be a smaller copy of
 * @property fine the same pixels with all that a raw photo knows. [bitmap] is then what it looks like before any edit.
 * @property source a larger copy of the same photo that this one was made from
 */
class EditablePhoto(
    val bitmap: Bitmap, val width: Int, val height: Int, val fine: FinePixels? = null, val source: EditablePhoto? = null,
) {
    /** Whether its colours are Display P3. Everything else is turned into sRGB when it is opened. */
    val isWide: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
        bitmap.colorSpace == ColorSpace.get(ColorSpace.Named.DISPLAY_P3)

    /** A small copy for measuring. */
    val picture: Picture by lazy {
        val scale = minOf(1f, LocalMaps.EDGE.toFloat() / maxOf(bitmap.width, bitmap.height))
        val small = bitmap.scale(
            (bitmap.width * scale).roundToInt().coerceAtLeast(1),
            (bitmap.height * scale).roundToInt().coerceAtLeast(1),
        )
        small.toPicture()
    }

    private var knownMaps = SoftReference<LocalMaps>(null)

    /** Takes a moment to work out, so ask for it away from the screen's thread. Its 25 MB go first when memory is short. */
    val maps: LocalMaps
        @Synchronized get() = knownMaps.get() ?: LocalMaps.of(picture).also { knownMaps = SoftReference(it) }

    /** The same photo with fewer pixels to work on. */
    fun shrunk(width: Int, height: Int) =
        EditablePhoto(bitmap.scale(width, height), this.width, this.height, fine?.shrunk(width, height), source = this)
}

internal fun Bitmap.toPicture(): Picture {
    val pixels = IntArray(width * height)
    getPixels(pixels, 0, width, 0, 0, width, height)
    return Picture(width, height, pixels)
}

/**
 * Like [loadPhoto], with everything the editor needs.
 *
 * @param canChange whether its pixels are going to be painted over
 */
suspend fun ContentResolver.openToEdit(uri: Uri, maxEdge: Int = Int.MAX_VALUE, canChange: Boolean = false): EditablePhoto? =
    developRaw(uri, maxEdge) ?: load(uri, maxEdge, toEdit = true, canChange)

/** The size of the full photo once upright, or null when it cannot be opened. */
suspend fun ContentResolver.sizeToEdit(uri: Uri): Size? =
    rawSize(uri) ?: load(uri, maxEdge = 64, toEdit = true)?.let { Size(it.width, it.height) }

private suspend fun ContentResolver.load(
    uri: Uri, maxEdge: Int, toEdit: Boolean, canChange: Boolean = false,
) = withContext(Dispatchers.IO) {
    try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            decodeModern(uri, maxEdge, toEdit, canChange)
        } else {
            decodeLegacy(uri, maxEdge, canChange)
        }
    } catch (e: IOException) {
        Log.w("Gyeol", "Could not open $uri", e)
        null
    } catch (e: SecurityException) {
        Log.w("Gyeol", "No longer allowed to open $uri", e)
        null
    }
}

@RequiresApi(Build.VERSION_CODES.P)
private fun ContentResolver.decodeModern(uri: Uri, maxEdge: Int, toEdit: Boolean, canChange: Boolean): EditablePhoto {
    var full = Size(0, 0)
    val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(this, uri)) { decoder, info, _ ->
        full = info.size
        if (toEdit) {
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.isMutableRequired = canChange
            if (info.colorSpace != ColorSpace.get(ColorSpace.Named.DISPLAY_P3)) {
                decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
            }
        }
        val longest = maxOf(info.size.width, info.size.height)
        if (longest > maxEdge) {
            decoder.setTargetSize(
                (info.size.width.toLong() * maxEdge / longest).toInt().coerceAtLeast(1),
                (info.size.height.toLong() * maxEdge / longest).toInt().coerceAtLeast(1),
            )
        }
    }
    return EditablePhoto(if (toEdit) bitmap.withPlainPixels() else bitmap, full.width, full.height)
}

/** Photos with more than eight bits per colour open in other formats, which cannot all be edited. */
private fun Bitmap.withPlainPixels(): Bitmap {
    if (config == Bitmap.Config.ARGB_8888) return this
    val plain = copy(Bitmap.Config.ARGB_8888, false)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) plain.gainmap = gainmap
    return plain
}

private fun ContentResolver.decodeLegacy(uri: Uri, maxEdge: Int, canChange: Boolean): EditablePhoto? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    val longest = maxOf(bounds.outWidth, bounds.outHeight)
    if (longest <= 0) return null

    val options = BitmapFactory.Options().apply { inMutable = canChange }
    // Halving while reading saves the memory that the full photo would need.
    while (longest / (options.inSampleSize.coerceAtLeast(1) * 2) >= maxEdge) {
        options.inSampleSize = options.inSampleSize.coerceAtLeast(1) * 2
    }
    val bitmap = openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) } ?: return null

    val change = openInputStream(uri)?.use(::uprightMatrix) ?: Matrix()
    // A quarter turn is the only thing here that leaves nothing on the diagonal.
    val isSideways = FloatArray(9).also(change::getValues)[Matrix.MSCALE_X] == 0f
    fun opened(bitmap: Bitmap) =
        if (isSideways) EditablePhoto(bitmap, bounds.outHeight, bounds.outWidth)
        else EditablePhoto(bitmap, bounds.outWidth, bounds.outHeight)

    val scale = maxEdge.toFloat() / maxOf(bitmap.width, bitmap.height)
    if (scale < 1) change.postScale(scale, scale)
    if (change.isIdentity) return opened(bitmap)
    return opened(Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, change, true))
}

/** Undoes the way the camera was held. Newer Android versions do this themselves. */
private fun uprightMatrix(photo: InputStream): Matrix {
    val orientation = try {
        ExifInterface(photo).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    } catch (_: IOException) {
        ExifInterface.ORIENTATION_NORMAL // Not every format can carry this.
    }
    return Matrix().apply {
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> postScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> postRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { postRotate(90f); postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_90 -> postRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> { postRotate(270f); postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_270 -> postRotate(270f)
        }
    }
}
