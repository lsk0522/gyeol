package io.github.lsk0522.gyeol.edit

import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import android.util.LruCache
import androidx.compose.runtime.Stable
import io.github.lsk0522.gyeol.core.edit.Edits
import io.github.lsk0522.gyeol.core.edit.Part
import io.github.lsk0522.gyeol.core.edit.RestoredValues
import io.github.lsk0522.gyeol.core.edit.Upright
import io.github.lsk0522.gyeol.core.edit.taking
import io.github.lsk0522.gyeol.library.EditablePhoto
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Something being edited: a photo, or the moment of a video that is being looked at. */
@Stable
interface EditorSession : EditTarget {
    val tools: EditorTools
    val uri: Uri

    /** Whether it is a video, which some tools cannot change. */
    val isVideo: Boolean get() = false

    /** Like [edits], without what a finger is changing right now. */
    val settled: Edits

    /** The unedited picture. Null while it is being opened. */
    val photo: EditablePhoto?
    val preview: Preview?

    /** Whether the file could not be opened. */
    val isUnreadable: Boolean

    /** Whether the picture is being measured, for a change that goes by what is in it. */
    val isMeasuring: Boolean

    /** Whether the last try to set the picture upright found nothing to go by. */
    val hasNoLines: Boolean

    /** The size of the whole result. A video keeps its size, and pictures of another shape are fitted into it. */
    val canvas: Pair<Int, Int>? get() = photo?.let { edits.crop.resultSize(it.width, it.height) }

    /** What masks and repairs have to find out about the picture. */
    val places: PlaceWork

    /** Sets lines that lean upright, going by what is in the picture. */
    fun setUpright(mode: Upright)

    fun removeAberration(isOn: Boolean)

    /** A little picture with [edits], to choose by. Null when it cannot be made. */
    suspend fun picture(edits: Edits): Bitmap?

    /** Takes [parts] of the edits of another photo. */
    fun take(other: Edits, parts: Set<Part>) {
        val photo = photo ?: return
        val next = edits.taking(other, parts)
        apply(if (Part.FRAME in parts) next.with(next.crop.fittedTo(photo.width, photo.height)) else next)
    }
}

/** Makes little pictures of an edited photo and remembers them. */
class SmallPictures(private val engine: PhotoEngine, private val preparer: Preparer = Preparer(null, null)) {
    private var of: EditablePhoto? = null
    private val made = LruCache<Edits, Bitmap>(REMEMBERED)
    private var small: EditablePhoto? = null

    /** A picture to choose by. Without a graphics chip there is still the photo itself. */
    suspend fun of(photo: EditablePhoto, edits: Edits): Bitmap? {
        forget(photo)
        return made[edits] ?: result(photo, edits, EDGE)?.also { if (of === photo) made.put(edits, it) } ?: small?.bitmap
    }

    private fun forget(photo: EditablePhoto) {
        if (of === photo) return
        of = photo
        small = null
        made.evictAll()
    }

    /** The edited photo with its longer side near [edge] pixels, or null when it cannot be made. */
    suspend fun result(photo: EditablePhoto, edits: Edits, edge: Int): Bitmap? = try {
        forget(photo)
        val (width, height) = edits.crop.resultSize(photo.width, photo.height)
        val scale = minOf(edge.toFloat() / maxOf(width, height), photo.bitmap.width.toFloat() / photo.width)
        val smallWidth = (photo.width * scale).roundToInt().coerceAtLeast(1)
        val smallHeight = (photo.height * scale).roundToInt().coerceAtLeast(1)
        // A little picture is not worth starting the slow models.
        val known = if (preparer.restorer?.knows(photo, edits) == false) edits.reset(RestoredValues) else edits
        val repaired = preparer.repaired(photo, known)
        // Many pictures of the same size are asked for in a row.
        val source = small?.takeIf { it.source === repaired && it.bitmap.width == smallWidth && it.bitmap.height == smallHeight }
            ?: withContext(Dispatchers.Default) {
                repaired.shrunk(smallWidth, smallHeight)
            }.also { if (of === photo) small = it }
        engine.render(source, edits.withoutRepairs(), scale)
    } catch (e: GlException) {
        Log.w("Gyeol", "Could not make a small picture", e)
        null
    }

    private companion object {
        const val EDGE = 300
        const val REMEMBERED = 48
    }
}
