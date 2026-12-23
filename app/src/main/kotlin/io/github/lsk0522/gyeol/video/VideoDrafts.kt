package io.github.lsk0522.gyeol.video

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import androidx.core.net.toUri
import io.github.lsk0522.gyeol.core.video.VideoEdits
import io.github.lsk0522.gyeol.edit.asFileName
import io.github.lsk0522.gyeol.edit.deleteWhole
import io.github.lsk0522.gyeol.edit.readWhole
import io.github.lsk0522.gyeol.edit.replaceText
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * A video that is being edited.
 *
 * @property uri the file it was begun with, which stands for all of it
 * @property isSaved whether it was saved like this, so there is nothing left to finish
 */
data class VideoDraft(
    val uri: Uri, val edits: VideoEdits, val editedAt: Long, val takenAt: Long? = null, val isSaved: Boolean = false,
)

/** Keeps edited videos on the phone, each as a small text file and a picture for the list. */
class VideoDrafts(private val directory: File, scope: CoroutineScope) {
    private val state = MutableStateFlow<List<VideoDraft>?>(null)

    /** Newest first. Null only until they have been read. */
    val drafts: StateFlow<List<VideoDraft>?> = state.asStateFlow()

    /** Done one after the other, so an older edit never replaces a newer one. */
    private val changes = Channel<() -> Unit>(Channel.UNLIMITED)

    init {
        scope.launch(Dispatchers.IO) {
            state.value = directory.listFiles { file -> file.extension == TEXT }.orEmpty()
                .mapNotNull(::read)
                .sortedByDescending { it.editedAt }
            for (change in changes) change()
        }
    }

    suspend fun find(uri: Uri): VideoDraft? = drafts.filterNotNull().first().find { it.uri == uri }

    /** Unchanged edits remove what was there. */
    fun put(draft: VideoDraft, picture: Bitmap?) {
        changes.trySend {
            if (draft.edits.isUnchanged) {
                delete(draft.uri)
            } else {
                val all = listOf(draft) + state.value.orEmpty().filter { it.uri != draft.uri }
                write(draft, picture)
                state.value = all.take(LIMIT)
                all.drop(LIMIT).forEach { delete(it.uri) }
            }
        }
    }

    /** Nothing is left to finish, unless the video was changed again since. */
    fun markSaved(uri: Uri, edits: VideoEdits) {
        changes.trySend {
            val saved = state.value.orEmpty().find { it.uri == uri && it.edits == edits }?.copy(isSaved = true) ?: return@trySend
            write(saved, null)
            state.value = state.value.orEmpty().map { if (it.uri == uri) saved else it }
        }
    }

    fun remove(uri: Uri) {
        changes.trySend { delete(uri) }
    }

    suspend fun picture(uri: Uri): Bitmap? = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(file(uri, PICTURE).path) }

    private fun write(draft: VideoDraft, picture: Bitmap?) {
        val lines = listOf(draft.uri, draft.takenAt ?: "", draft.editedAt, draft.isSaved, draft.edits.encode())
        file(draft.uri, TEXT).replaceText(lines.joinToString("\n"))
        try {
            picture?.let { file(draft.uri, PICTURE).outputStream().use { out -> it.compress(Bitmap.CompressFormat.JPEG, 85, out) } }
        } catch (e: IOException) {
            Log.w("Gyeol", "Could not keep a small picture", e)
        }
    }

    private fun read(file: File): VideoDraft? = try {
        file.readWhole()?.split("\n", limit = 5)?.let { (uri, takenAt, editedAt, isSaved, edits) ->
            VideoEdits.decode(edits)?.let {
                VideoDraft(uri.toUri(), it, editedAt.toLong(), takenAt.toLongOrNull(), isSaved.toBoolean())
            }
        }
    } catch (e: RuntimeException) {
        // Too few lines or no number: written by something else, or damaged.
        Log.w("Gyeol", "Skipped $file", e)
        null
    }

    private fun delete(uri: Uri) {
        state.value = state.value.orEmpty().filter { it.uri != uri }
        file(uri, TEXT).deleteWhole()
        file(uri, PICTURE).delete()
    }

    private fun file(uri: Uri, kind: String) = File(directory, "${uri.asFileName()}.$kind")

    private companion object {
        const val TEXT = "txt"
        const val PICTURE = "jpg"
        const val LIMIT = 30
    }
}
