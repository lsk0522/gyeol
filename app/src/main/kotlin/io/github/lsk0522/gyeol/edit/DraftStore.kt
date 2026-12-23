package io.github.lsk0522.gyeol.edit

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.AtomicFile
import android.util.Log
import androidx.core.net.toUri
import io.github.lsk0522.gyeol.core.edit.Edits
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
    private val writing = Mutex()

    /** Newest first. Null only until they have been read. */
    val drafts: StateFlow<List<Draft>?> = state.asStateFlow()

    private val pictureCount = MutableStateFlow(0)

    /** Goes up each time a small picture was made, which is a while after its edits were kept. */
    val picturesMade: StateFlow<Int> = pictureCount.asStateFlow()

    init {
        scope.launch(Dispatchers.IO) {
            state.value = directory.listFiles { file -> file.extension == TEXT }.orEmpty()
                .mapNotNull(::read)
                .sortedByDescending { it.editedAt }
        }
    }

    suspend fun find(uri: Uri): Draft? = drafts.filterNotNull().first().find { it.uri == uri }

    /** Shows up in [drafts] at once and is written in the background. Unchanged edits remove what was there. */
    fun put(draft: Draft) {
        scope.launch {
            // Nothing may be written before what is already there has been read.
            drafts.filterNotNull().first()
            writing.withLock {
                val others = state.value.orEmpty().filter { it.uri != draft.uri }
                val all = if (draft.edits.isUnchanged) others else listOf(draft) + others
                state.value = all.take(LIMIT)
                withContext(Dispatchers.IO) {
                    if (draft.edits.isUnchanged) delete(draft.uri) else write(draft)
                    all.drop(LIMIT).forEach { delete(it.uri) }
                }
            }
        }
    }

    /** Forgets the edits of a photo. */
    fun remove(uri: Uri) = put(Draft(uri, Edits(), editedAt = 0))

    /** Makes and keeps a small picture for the list, if the photo has edits. Goes on when the screen is closed. */
    fun putPicture(uri: Uri, make: suspend () -> Bitmap?) {
        scope.launch {
            if (find(uri) == null) return@launch
            val picture = make() ?: return@launch
            writing.withLock {
                withContext(Dispatchers.IO) {
                    if (state.value.orEmpty().none { it.uri == uri }) return@withContext
                    try {
                        directory.mkdirs()
                        file(uri, PICTURE).outputStream().use { picture.compress(Bitmap.CompressFormat.JPEG, 85, it) }
                        pictureCount.value++
                    } catch (e: IOException) {
                        Log.w("Gyeol", "Could not keep a small picture", e)
                    }
                }
            }
        }
    }

    suspend fun picture(uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
        BitmapFactory.decodeFile(file(uri, PICTURE).path)
    }

    private fun write(draft: Draft) {
        val lines = listOf(draft.uri, draft.takenAt ?: "", draft.editedAt, draft.isSaved, draft.edits.encode())
        val file = AtomicFile(file(draft.uri, TEXT))
        try {
            directory.mkdirs()
            val out = file.startWrite()
            try {
                out.write(lines.joinToString("\n").toByteArray())
                file.finishWrite(out)
            } catch (e: IOException) {
                file.failWrite(out)
                throw e
            }
        } catch (e: IOException) {
            Log.w("Gyeol", "Could not keep the edits", e)
        }
    }

    private fun read(file: File): Draft? = try {
        val (uri, takenAt, editedAt, isSaved, edits) = AtomicFile(file).readFully().decodeToString().split("\n", limit = 5)
        Draft(uri.toUri(), Edits.decode(edits), editedAt.toLong(), takenAt.toLongOrNull(), isSaved.toBoolean())
    } catch (e: IOException) {
        Log.w("Gyeol", "Could not read $file", e)
        null
    } catch (e: RuntimeException) {
        // Too few lines or no number: written by something else, or damaged.
        Log.w("Gyeol", "Skipped $file", e)
        null
    }

    private fun delete(uri: Uri) {
        AtomicFile(file(uri, TEXT)).delete()
        file(uri, PICTURE).delete()
    }

    private fun file(uri: Uri, kind: String): File {
        val hash = MessageDigest.getInstance("SHA-256").digest(uri.toString().toByteArray())
        return File(directory, hash.take(16).joinToString("") { "%02x".format(it) } + ".$kind")
    }

    private companion object {
        const val TEXT = "txt"
        const val PICTURE = "jpg"
        const val LIMIT = 50
    }
}
