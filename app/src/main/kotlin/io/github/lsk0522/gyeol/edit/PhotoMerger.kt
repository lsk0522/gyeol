package io.github.lsk0522.gyeol.edit

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.core.content.getSystemService
import androidx.exifinterface.media.ExifInterface
import io.github.lsk0522.gyeol.core.edit.Brackets
import io.github.lsk0522.gyeol.library.openToEdit
import io.github.lsk0522.gyeol.raw.PhotoMerge
import java.io.File
import java.io.IOException
import kotlin.math.hypot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** What is made of several photos. */
sealed interface MergePlan {
    /** @property cleans how eagerly things that moved are taken from one photo, 0 to 3 */
    data class Light(val aligns: Boolean = true, val cleans: Int = 2) : MergePlan

    /** @property crops whether the uneven rim is left out */
    data class Views(val shape: PhotoMerge.Shape = PhotoMerge.Shape.CYLINDER, val crops: Boolean = true) : MergePlan
}

class MergeException(val problem: PhotoMerge.Problem) : Exception(problem.name)

/** Merges photos and saves the result to the gallery. */
open class PhotoMerger(private val context: Context, private val saver: PhotoSaver) {
    private val oneAtATime = Mutex()

    /**
     * What the files say about how they were taken.
     *
     * @property order the photos from the first to the last
     * @property together how many in a row show the same
     */
    class Taken(val order: List<Uri>, val focal: Map<Uri, Float>, val differ: Boolean, val together: Int)

    open suspend fun taken(photos: List<Uri>): Taken = withContext(Dispatchers.IO) {
        class Known(val uri: Uri, val time: String, val light: Float?, val focal: Float)
        val all = photos.map { uri ->
            val exif = try {
                context.contentResolver.openInputStream(uri)?.use(::ExifInterface)
            } catch (e: IOException) {
                Log.w("Gyeol", "Could not read how $uri was taken", e)
                null
            } catch (e: SecurityException) {
                Log.w("Gyeol", "No longer allowed to read $uri", e)
                null
            }
            fun number(tag: String) = exif?.getAttributeDouble(tag, 0.0)?.toFloat()?.takeIf { it > 0 }
            Known(
                uri,
                exif?.run { getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL).orEmpty() + getAttribute(ExifInterface.TAG_SUBSEC_TIME_ORIGINAL).orEmpty() }.orEmpty(),
                Brackets.light(
                    number(ExifInterface.TAG_EXPOSURE_TIME), number(ExifInterface.TAG_F_NUMBER), number(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY),
                ),
                number(ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM) ?: 0f,
            )
        }.sortedBy { it.time }
        val light = all.map { it.light }
        Taken(all.map { it.uri }, all.associate { it.uri to it.focal }, Brackets.differ(light), Brackets.together(light))
    }

    /** A small picture of what will come out, and how many of the photos are in it. */
    open suspend fun preview(taken: Taken, plan: MergePlan, onProgress: (Float) -> Unit): Pair<Bitmap, Int> =
        merge(taken, plan, SMALL, onProgress) { it.picture(SMALL) to it.used * if (plan is MergePlan.Views) taken.together else 1 }

    /** Merges the photos as large as they are, or as this phone can, and gives back where the result is. */
    suspend fun save(taken: Taken, plan: MergePlan, onProgress: (Float) -> Unit): Uri {
        val directory = File(context.cacheDir, "merging")
        try {
            return merge(taken, plan, largestEdge(taken.order.size), { onProgress(it * MERGED) }) { made ->
                saver.saveMerged(taken.order.first(), if (plan is MergePlan.Light) "HDR" else "Pano", directory) { file, facts ->
                    made.writeDng(file, facts) { onProgress(MERGED + (1 - MERGED) * it) }
                }
            }
        } finally {
            withContext(Dispatchers.IO) { directory.deleteRecursively() }
        }
    }

    private suspend fun <T> merge(
        taken: Taken, plan: MergePlan, edge: Int, onProgress: (Float) -> Unit, use: suspend (PhotoMerge) -> T,
    ): T = oneAtATime.withLock {
        withContext(Dispatchers.Default) {
            // The first photo decides which colours there are, but none may lose any.
            val wide = taken.order.any { uri -> context.contentResolver.openToEdit(uri, 64)?.isWide == true }
            PhotoMerge(wide).use { merge ->
                taken.order.forEachIndexed { index, uri ->
                    currentCoroutineContext().ensureActive()
                    val photo = context.contentResolver.openToEdit(uri, edge) ?: throw SaveException(SaveProblem.UNREADABLE)
                    // Counted against the diagonal of film, as makers do.
                    val focal = (taken.focal[uri] ?: 0f) * hypot(photo.bitmap.width.toFloat(), photo.bitmap.height.toFloat()) / 43.27f
                    merge.add(photo, focal)
                    photo.bitmap.recycle()
                    photo.fine?.close()
                    onProgress(OPENED * (index + 1) / taken.order.size)
                }
                val problem = coroutineScope {
                    val teller = launch(Dispatchers.Default) {
                        try {
                            while (true) {
                                onProgress(OPENED + (1 - OPENED) * merge.progress)
                                delay(100)
                            }
                        } finally {
                            // Whoever stops waiting also stops the work.
                            merge.stop()
                        }
                    }
                    val problem = when (plan) {
                        is MergePlan.Light -> merge.mergeLight(plan.aligns, plan.cleans)
                        is MergePlan.Views -> merge.mergeViews(plan.shape, taken.together, plan.crops, if (edge == SMALL) 2_000_000 else MOST_PIXELS)
                    }
                    teller.cancel()
                    problem
                }
                currentCoroutineContext().ensureActive()
                if (problem != PhotoMerge.Problem.NONE) throw MergeException(problem)
                use(merge)
            }
        }
    }

    /** How large the photos can be opened, so that all of them and the result fit into memory. */
    private fun largestEdge(count: Int): Int {
        val memory = ActivityManager.MemoryInfo().also { context.getSystemService<ActivityManager>()?.getMemoryInfo(it) }
        val pixels = memory.availMem * 0.5 / (count + 3) / 6
        // For photos with the usual shape.
        return Math.sqrt(pixels.coerceIn(1e6, 50e6) * 4 / 3).toInt()
    }

    companion object {
        /** More than these would take a phone too long. */
        const val MOST = 20
        private const val SMALL = 1400
        private const val OPENED = 0.3f
        private const val MERGED = 0.85f
        private const val MOST_PIXELS = 80_000_000L
    }
}
