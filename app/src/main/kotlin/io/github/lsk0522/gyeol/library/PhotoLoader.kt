package io.github.lsk0522.gyeol.library

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Opens a photo upright, shrunk so its longer side is at most [maxEdge] pixels.
 *
 * Null when the file is damaged, gone, or no longer allowed. Works for the gallery and for picked files alike.
 */
suspend fun ContentResolver.loadPhoto(uri: Uri, maxEdge: Int): Bitmap? = withContext(Dispatchers.IO) {
    try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) decodeModern(uri, maxEdge) else decodeLegacy(uri, maxEdge)
    } catch (e: IOException) {
        Log.w("Gyeol", "Could not open $uri", e)
        null
    } catch (e: SecurityException) {
        Log.w("Gyeol", "No longer allowed to open $uri", e)
        null
    }
}

@RequiresApi(Build.VERSION_CODES.P)
private fun ContentResolver.decodeModern(uri: Uri, maxEdge: Int): Bitmap =
    ImageDecoder.decodeBitmap(ImageDecoder.createSource(this, uri)) { decoder, info, _ ->
        val longest = maxOf(info.size.width, info.size.height)
        if (longest > maxEdge) {
            decoder.setTargetSize(
                (info.size.width.toLong() * maxEdge / longest).toInt().coerceAtLeast(1),
                (info.size.height.toLong() * maxEdge / longest).toInt().coerceAtLeast(1),
            )
        }
    }

private fun ContentResolver.decodeLegacy(uri: Uri, maxEdge: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    val longest = maxOf(bounds.outWidth, bounds.outHeight)
    if (longest <= 0) return null

    val options = BitmapFactory.Options()
    // Halving while reading saves the memory that the full photo would need.
    while (longest / (options.inSampleSize.coerceAtLeast(1) * 2) >= maxEdge) {
        options.inSampleSize = options.inSampleSize.coerceAtLeast(1) * 2
    }
    val bitmap = openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) } ?: return null

    val change = openInputStream(uri)?.use(::uprightMatrix) ?: Matrix()
    val scale = maxEdge.toFloat() / maxOf(bitmap.width, bitmap.height)
    if (scale < 1) change.postScale(scale, scale)
    if (change.isIdentity) return bitmap
    return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, change, true)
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
