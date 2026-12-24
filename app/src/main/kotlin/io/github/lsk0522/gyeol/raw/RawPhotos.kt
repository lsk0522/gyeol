package io.github.lsk0522.gyeol.raw

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ColorSpace
import android.net.Uri
import android.os.Build
import android.util.Log
import android.util.Size
import androidx.core.graphics.createBitmap
import io.github.lsk0522.gyeol.core.RAW_START
import io.github.lsk0522.gyeol.core.couldBeRaw
import io.github.lsk0522.gyeol.core.edit.Picture
import io.github.lsk0522.gyeol.core.edit.RawTone
import io.github.lsk0522.gyeol.library.EditablePhoto
import io.github.lsk0522.gyeol.library.toPicture
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/** Whether the file at [uri] holds what a sensor saw. It can still turn out to be of an unknown kind. */
fun ContentResolver.isRaw(uri: Uri): Boolean = try {
    openInputStream(uri)?.use { file ->
        val start = ByteArray(RAW_START)
        var count = 0
        while (count < start.size) count += file.read(start, count, start.size - count).also { if (it < 0) return false }
        couldBeRaw(start)
    } ?: false
} catch (e: IOException) {
    Log.w("Gyeol", "Could not look into $uri", e)
    false
} catch (e: SecurityException) {
    Log.w("Gyeol", "No longer allowed to look into $uri", e)
    false
}

/** The size of the full raw photo at [uri], or null when it is none that can be developed. */
internal suspend fun ContentResolver.rawSize(uri: Uri): Size? = withContext(Dispatchers.IO) {
    if (!isRaw(uri)) null else withRaw(uri, { true }) { Size(it.fullWidth, it.fullHeight) }
}

/**
 * Develops the raw photo at [uri] with its longer side at most [maxEdge] pixels.
 *
 * Null when it is none, or one that only Android itself may know. Canceling stops it.
 */
internal suspend fun ContentResolver.developRaw(uri: Uri, maxEdge: Int): EditablePhoto? = withContext(Dispatchers.IO) {
    if (!isRaw(uri)) return@withContext null
    val developed = withRaw(uri, { isActive }) { raw ->
        val isWide = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
        if (!raw.develop(maxEdge, isWide)) return@withRaw null
        val plain = if (isWide) {
            createBitmap(raw.width, raw.height, colorSpace = ColorSpace.get(ColorSpace.Named.DISPLAY_P3))
        } else {
            createBitmap(raw.width, raw.height)
        }
        plain.setHasAlpha(false)
        val tone = if (raw.isOwn) RawTone.ofLight(raw.baselineExposure)
        else RawTone.of(raw.brightness(), raw.preview()?.let(::smallPicture))
        val fine = raw.finish(tone, plain) ?: return@withRaw null
        EditablePhoto(plain, raw.fullWidth, raw.fullHeight, fine)
    }
    ensureActive()
    developed
}

private fun <T> ContentResolver.withRaw(uri: Uri, goesOn: () -> Boolean, work: (RawFile) -> T?): T? = try {
    openFileDescriptor(uri, "r")?.use { file ->
        RawFile.open(file.fd) { goesOn() }?.use(work)
    }
} catch (e: IOException) {
    Log.w("Gyeol", "Could not open $uri", e)
    null
} catch (e: SecurityException) {
    Log.w("Gyeol", "No longer allowed to open $uri", e)
    null
}

/** Only its brightness matters, so it need not be large. */
private fun smallPicture(file: ByteArray): Picture? {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(file, 0, file.size, options)
    options.inJustDecodeBounds = false
    options.inSampleSize = (maxOf(options.outWidth, options.outHeight) / 512).coerceAtLeast(1)
    options.inPreferredConfig = Bitmap.Config.ARGB_8888
    return BitmapFactory.decodeByteArray(file, 0, file.size, options)?.toPicture()
}
