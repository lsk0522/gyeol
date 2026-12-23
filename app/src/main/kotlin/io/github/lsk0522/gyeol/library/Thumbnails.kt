package io.github.lsk0522.gyeol.library

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import android.os.OperationCanceledException
import android.provider.MediaStore
import android.util.Log
import android.util.LruCache
import android.util.Size
import androidx.annotation.RequiresApi
import io.github.lsk0522.gyeol.core.MediaItem
import io.github.lsk0522.gyeol.core.MediaKind
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

val MediaItem.uri: Uri get() = ContentUris.withAppendedId(kind.collection, id)

/** Small pictures for the lists. Android makes and keeps them, which is far quicker than opening the originals. */
class Thumbnails(private val context: Context) {
    private data class Key(val id: Long, val version: Long, val large: Boolean)

    private val cache = object : LruCache<Key, Bitmap>((Runtime.getRuntime().maxMemory() / 6 / 1024).toInt()) {
        override fun sizeOf(key: Key, value: Bitmap) = value.byteCount / 1024
    }

    // Fast scrolling asks for hundreds at once; a few at a time keeps the phone responsive.
    private val dispatcher = Dispatchers.IO.limitedParallelism(4)

    /** The picture if it is already in memory, so a list can draw it without a blank frame. */
    fun cached(item: MediaItem, large: Boolean = false): Bitmap? = cache[item.key(large)]

    /** Gives the memory back. What is on the screen stays there. */
    fun forget() = cache.evictAll()

    /** Null when the file is damaged or has just been deleted. */
    suspend fun load(item: MediaItem, large: Boolean = false): Bitmap? = cached(item, large) ?: withContext(dispatcher) {
        val bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            suspendCancellableCoroutine { result ->
                val signal = CancellationSignal()
                result.invokeOnCancellation { signal.cancel() }
                result.resume(loadModern(item, if (large) LARGE else SMALL, signal))
            }
        } else {
            loadLegacy(item, large)
        }
        bitmap?.also { cache.put(item.key(large), it) }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun loadModern(item: MediaItem, edge: Int, signal: CancellationSignal): Bitmap? = try {
        context.contentResolver.loadThumbnail(item.uri, Size(edge, edge), signal)
    } catch (e: IOException) {
        Log.w("Gyeol", "No thumbnail for ${item.id}", e)
        null
    } catch (_: OperationCanceledException) {
        null // Scrolled past before it was ready.
    }

    @Suppress("DEPRECATION") // The only way before Android 10.
    private suspend fun loadLegacy(item: MediaItem, large: Boolean): Bitmap? {
        val resolver = context.contentResolver
        if (large && item.kind == MediaKind.PHOTO) return resolver.loadPhoto(item.uri, LARGE)
        if (item.kind == MediaKind.VIDEO) {
            return MediaStore.Video.Thumbnails.getThumbnail(resolver, item.id, MediaStore.Video.Thumbnails.MINI_KIND, null)
        }
        val bitmap =
            MediaStore.Images.Thumbnails.getThumbnail(resolver, item.id, MediaStore.Images.Thumbnails.MINI_KIND, null)
                ?: return null
        // These old thumbnails ignore how the camera was held.
        val degrees = resolver.query(item.uri, arrayOf(MediaStore.Images.ImageColumns.ORIENTATION), null, null, null)
            ?.use { if (it.moveToFirst()) it.getInt(0) else 0 } ?: 0
        if (degrees == 0) return bitmap
        val turn = Matrix().apply { postRotate(degrees.toFloat()) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, turn, true)
    }

    private fun MediaItem.key(large: Boolean) = Key(id, version, large)

    private companion object {
        const val SMALL = 512
        const val LARGE = 1024
    }
}
