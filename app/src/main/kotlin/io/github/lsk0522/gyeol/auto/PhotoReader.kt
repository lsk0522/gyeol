package io.github.lsk0522.gyeol.auto

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.graphics.scale
import androidx.exifinterface.media.ExifInterface
import io.github.lsk0522.gyeol.core.auto.Measures
import io.github.lsk0522.gyeol.core.auto.PhotoFacts
import io.github.lsk0522.gyeol.core.auto.Shot
import io.github.lsk0522.gyeol.core.edit.Picture
import io.github.lsk0522.gyeol.library.EditablePhoto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream
import kotlin.math.roundToInt

/** Finds out everything about a photo that a correction needs. Nothing leaves the phone. */
class PhotoReader(private val resolver: ContentResolver, private val eyes: Eyes) {
    /** @param photo what [uri] looks like. A small copy will do. */
    suspend fun read(uri: Uri, photo: EditablePhoto, usesAi: Boolean): PhotoFacts {
        val (pieces, shot) = withContext(Dispatchers.IO) { pieces(uri, photo) to shot(uri) }
        return read(photo, usesAi, pieces, shot)
    }

    /** Like the other one for a picture that has no file of its own, such as a frame of a video in full size. */
    suspend fun read(photo: EditablePhoto, usesAi: Boolean): PhotoFacts =
        read(photo, usesAi, withContext(Dispatchers.Default) { pieces(photo.bitmap) }, Shot())

    private suspend fun read(photo: EditablePhoto, usesAi: Boolean, pieces: List<Picture>, shot: Shot): PhotoFacts {
        val picture = withContext(Dispatchers.Default) { photo.bitmap.toPicture(Measures.EDGE) }
        val seen = if (usesAi) eyes.look(picture) else null
        return withContext(Dispatchers.Default) {
            val faces = seen?.faces.orEmpty()
            PhotoFacts(photo.width, photo.height, Measures.of(picture, pieces, faces), shot, seen?.guess, faces)
        }
    }

    /** Parts of the photo in full size, where its noise can still be seen. */
    private fun pieces(uri: Uri, photo: EditablePhoto): List<Picture> {
        // A copy that is hardly smaller shows the noise well enough.
        if (photo.bitmap.width >= photo.width * 0.9f) return pieces(photo.bitmap)
        return open(uri) { stream ->
            @Suppress("DEPRECATION") // The new one needs Android 12.
            val decoder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) BitmapRegionDecoder.newInstance(stream)
            else BitmapRegionDecoder.newInstance(stream, false)
            try {
                decoder?.let { places(it.width, it.height).mapNotNull { place -> it.decodeRegion(place, null)?.toPicture() } }
            } finally {
                decoder?.recycle()
            }
        }.orEmpty()
    }

    private fun pieces(bitmap: Bitmap) = places(bitmap.width, bitmap.height).map {
        Bitmap.createBitmap(bitmap, it.left, it.top, it.width(), it.height()).toPicture()
    }

    /** One place in the middle and one in each corner of the inner half. */
    private fun places(width: Int, height: Int): List<Rect> {
        val edge = minOf(Measures.PIECE, width, height)
        return listOf(0.5f to 0.5f, 0.25f to 0.25f, 0.75f to 0.25f, 0.25f to 0.75f, 0.75f to 0.75f).map { (x, y) ->
            val left = ((width - edge) * x).roundToInt()
            val top = ((height - edge) * y).roundToInt()
            Rect(left, top, left + edge, top + edge)
        }.distinct()
    }

    private fun shot(uri: Uri): Shot = open(uri) { stream ->
        val details = ExifInterface(stream)
        Shot(
            iso = details.getAttributeInt(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY, 0).takeIf { it > 0 },
            seconds = details.getAttributeDouble(ExifInterface.TAG_EXPOSURE_TIME, 0.0).takeIf { it > 0 }?.toFloat(),
        )
    } ?: Shot()

    /** Null when the file cannot be read this way, which only makes the reading a little less exact. */
    private fun <T> open(uri: Uri, read: (InputStream) -> T): T? = try {
        resolver.openInputStream(uri)?.use(read)
    } catch (e: IOException) {
        Log.i("Gyeol", "Nothing more to learn from $uri", e)
        null
    } catch (e: SecurityException) {
        Log.w("Gyeol", "No longer allowed to open $uri", e)
        null
    }
}

/** The pixels of a copy whose longer side is at most [maxEdge]. */
internal fun Bitmap.toPicture(maxEdge: Int = Int.MAX_VALUE): Picture {
    val part = maxEdge.toFloat() / maxOf(width, height)
    val small = if (part >= 1) this
    else scale((width * part).roundToInt().coerceAtLeast(1), (height * part).roundToInt().coerceAtLeast(1))
    val pixels = IntArray(small.width * small.height)
    small.getPixels(pixels, 0, small.width, 0, 0, small.width, small.height)
    return Picture(small.width, small.height, pixels)
}
