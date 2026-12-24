package io.github.lsk0522.gyeol.edit

import android.content.ContentResolver
import android.content.res.AssetManager
import android.net.Uri
import android.util.Log
import androidx.exifinterface.media.ExifInterface
import io.github.lsk0522.gyeol.core.edit.LensData
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Finds out what the lens of a photo did to it, from measurements that come with the app. */
class Lenses(private val assets: AssetManager) {
    private val all by lazy {
        try {
            assets.open("lenses.txt").bufferedReader().useLines(LensData::read)
        } catch (e: IOException) {
            Log.w("Gyeol", "No list of lenses", e)
            emptyList()
        }
    }

    suspend fun all(): List<LensData> = withContext(Dispatchers.IO) { all }

    suspend fun find(number: Int): LensData? = all().find { it.number == number }

    /**
     * How a photo was taken, as far as its file says.
     *
     * @property name what the camera calls its lens, or the camera itself when the lens cannot be changed
     * @property crop how many times smaller than film the sensor is
     */
    data class Shot(val name: String?, val focal: Float?, val opening: Float?, val crop: Float?)

    suspend fun shot(resolver: ContentResolver, uri: Uri): Shot = withContext(Dispatchers.IO) {
        val nothing = Shot(null, null, null, null)
        try {
            val exif = resolver.openInputStream(uri)?.use(::ExifInterface) ?: return@withContext nothing
            fun text(tag: String) = exif.getAttribute(tag)?.trim()?.takeIf { it.isNotEmpty() && it.any(Char::isLetterOrDigit) }
            val focal = exif.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH, 0.0).toFloat().takeIf { it > 0 }
            val onFilm = exif.getAttributeInt(ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM, 0).takeIf { it > 0 }
            val lens = text(ExifInterface.TAG_LENS_MODEL)
            val maker = text(ExifInterface.TAG_LENS_MAKE) ?: text(ExifInterface.TAG_MAKE)
            Shot(
                lens?.let { if (maker == null || it.startsWith(maker, ignoreCase = true)) it else "$maker $it" }
                    ?: text(ExifInterface.TAG_MODEL),
                focal, exif.getAttributeDouble(ExifInterface.TAG_F_NUMBER, 0.0).toFloat().takeIf { it > 0 },
                if (focal != null && onFilm != null) (onFilm / focal).takeIf { it in 0.5f..12f } else null,
            )
        } catch (e: IOException) {
            Log.w("Gyeol", "Could not read how $uri was taken", e)
            nothing
        } catch (e: SecurityException) {
            Log.w("Gyeol", "No longer allowed to read $uri", e)
            nothing
        }
    }

    /** The lens that [shot] was most likely taken with. */
    suspend fun match(shot: Shot): LensData? {
        val name = shot.name ?: return null
        return LensData.find(all(), name, shot.crop)
    }
}
