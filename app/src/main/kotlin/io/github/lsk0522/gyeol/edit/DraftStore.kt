package io.github.lsk0522.gyeol.edit

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import androidx.core.net.toUri
import io.github.lsk0522.gyeol.core.edit.Edits
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Edits that were started on a photo.
 *
 * @property takenAt null when only the file is known, as for a picked photo
 * @property isSaved whether the photo was saved like this, so there is nothing left to finish
 */
data class Draft(
    val uri: Uri,
    val edits: Edits,
    val editedAt: Long,
    val takenAt: Long? = null,
    val isSaved: Boolean = false,
)

/**
 * Keeps the edits of each photo on the phone, so closing the app loses nothing.
 *
 * Each photo has one small text file with its address, times and [Edits.encode], and a small picture for the list.
 */
class DraftStore(private val directory: File, private val scope: CoroutineScope) {
    private val state = MutableStateFlow<List<Draft>?>(null)

    /** Newest first. Null only until they have been read. */
    val drafts: StateFlow<List<Draft>?> = state.asStateFlow()

    private val pictureCount = MutableStateFlow(0)

    /** Goes up each time a small picture was made, which is a while after its edits were kept. */
    val picturesMade: StateFlow<Int> = pictureCount.asStateFlow()

    /** Done one after the other, in the order they were asked for, so an older edit never replaces a newer one. */
    private val changes = Channel<suspend () -> Unit>(Channel.UNLIMITED)

    init {
        scope.launch(Dispatchers.IO) {
            state.value = directory.listFiles { file -> file.extension == TEXT }.orEmpty()
                .mapNotNull(::read)
                .sortedByDescending { it.editedAt }
            for (change in changes) change()
        }
    }

    suspend fun find(uri: Uri): Draft? = drafts.filterNotNull().first().find { it.uri == uri }

    /** Shows up in [drafts] right after, and is then written. Unchanged edits remove what was there. */
    fun put(draft: Draft) {
        changes.trySend {
            val others = state.value.orEmpty().filter { it.uri != draft.uri }
            val all = if (draft.edits.isUnchanged) others else listOf(draft) + others
            state.value = all.take(LIMIT)
            if (draft.edits.isUnchanged) delete(draft.uri) else write(draft)
            all.drop(LIMIT).forEach { delete(it.uri) }
        }
    }

    /** Forgets the edits of a photo. */
    fun remove(uri: Uri) = put(Draft(uri, Edits(), editedAt = 0))

    /** Makes and keeps a small picture for the list, if the photo has edits. Goes on when the screen is closed. */
    fun putPicture(uri: Uri, make: suspend () -> Bitmap?) {
        changes.trySend {
            if (hasDraft(uri)) scope.launch { make()?.let { picture -> changes.trySend { writePicture(uri, picture) } } }
        }
    }

    private fun hasDraft(uri: Uri) = state.value.orEmpty().any { it.uri == uri }

    private fun writePicture(uri: Uri, picture: Bitmap) {
        // Its edits can be gone by now.
        if (!hasDraft(uri)) return
        try {
            directory.mkdirs()
            file(uri, PICTURE).outputStream().use { picture.compress(Bitmap.CompressFormat.JPEG, 85, it) }
            pictureCount.value++
        } catch (e: IOException) {
            Log.w("Gyeol", "Could not keep a small picture", e)
        }
    }

    suspend fun picture(uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
        BitmapFactory.decodeFile(file(uri, PICTURE).path)
    }

    private fun write(draft: Draft) {
        val lines = listOf(draft.uri, draft.takenAt ?: "", draft.editedAt, draft.isSaved, draft.edits.encode())
        file(draft.uri, TEXT).replaceText(lines.joinToString("\n"))
    }

    private fun read(file: File): Draft? = try {
        file.readWhole()?.split("\n", limit = 5)?.let { (uri, takenAt, editedAt, isSaved, edits) ->
            Draft(uri.toUri(), Edits.decode(edits), editedAt.toLong(), takenAt.toLongOrNull(), isSaved.toBoolean())
        }
    } catch (e: RuntimeException) {
        // Too few lines or no number: written by something else, or damaged.
        Log.w("Gyeol", "Skipped $file", e)
        null
    }

    private fun delete(uri: Uri) {
        file(uri, TEXT).deleteWhole()
        file(uri, PICTURE).delete()
    }

    private fun file(uri: Uri, kind: String) = File(directory, "${uri.asFileName()}.$kind")

    private companion object {
        const val TEXT = "txt"
        const val PICTURE = "jpg"
        const val LIMIT = 50
    }
}
