package io.github.lsk0522.gyeol.edit

import android.content.ContentResolver
import android.content.Intent
import android.content.res.Resources
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.retain.RetainObserver
import androidx.compose.runtime.setValue
import androidx.core.graphics.scale
import io.github.lsk0522.gyeol.core.edit.EditHistory
import io.github.lsk0522.gyeol.core.edit.Edits
import io.github.lsk0522.gyeol.core.edit.SaveOptions
import io.github.lsk0522.gyeol.library.EditablePhoto
import io.github.lsk0522.gyeol.library.openToEdit
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The parts of the app that the editor works with. */
class EditorTools(
    val resolver: ContentResolver,
    val resources: Resources,
    val drafts: DraftStore,
    val engine: PhotoEngine,
    val saver: PhotoSaver,
)

/** What became of the last wish to save or share. */
sealed interface SaveState {
    data object Idle : SaveState
    data class Working(val progress: Float) : SaveState
    data object Saved : SaveState

    /** A copy is ready at [uri] and waits to be given to another app. */
    data class ReadyToShare(val uri: Uri, val mimeType: String) : SaveState

    /** @property problem null when the graphics chip gave up */
    data class Failed(val problem: SaveProblem?) : SaveState
}

/**
 * One photo being edited. It stays while the screen is turned, and each step is kept in [DraftStore] as it is taken.
 *
 * @param start edits to begin with instead of the ones that were kept
 * @param maxEdge how many pixels of the photo are worth showing on this phone
 */
@Stable
class EditorSession(
    private val tools: EditorTools,
    val uri: Uri,
    val takenAt: Long?,
    start: Edits?,
    maxEdge: Int,
) : RetainObserver {
    private val scope: CoroutineScope = MainScope()

    var history by mutableStateOf(EditHistory())
        private set
    val edits: Edits get() = history.current

    /** Null while it is being opened. */
    var photo by mutableStateOf<EditablePhoto?>(null)
        private set
    var preview by mutableStateOf<PhotoPreview?>(null)
        private set

    /** Whether the file could not be opened. */
    var isUnreadable by mutableStateOf(false)
        private set

    var saveState by mutableStateOf<SaveState>(SaveState.Idle)
        private set
    private var saving: Job? = null

    init {
        scope.launch {
            // Picked files stay readable after a restart only when that is asked for.
            try {
                tools.resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (e: SecurityException) {
                Log.d("Gyeol", "$uri needs no lasting permission, or does not offer it: ${e.message}")
            }
            val first = start ?: tools.drafts.find(uri)?.edits ?: Edits()
            history = EditHistory(first)
            val opened = tools.resolver.openToEdit(uri, maxEdge)
            if (opened == null) {
                isUnreadable = true
            } else {
                preview = PhotoPreview(tools.resources, opened)
                photo = opened
                if (start != null) keep()
            }
        }
    }

    /** Shows [edits] right away. They become a step of their own with [commit]. */
    fun change(edits: Edits) {
        history = history.change(edits)
    }

    fun commit() = step { it.commit() }

    fun undo() = step { it.undo() }

    fun redo() = step { it.redo() }

    /** Changes and commits in one go, for buttons. */
    fun apply(edits: Edits) = step { it.commit().change(edits).commit() }

    private fun step(change: (EditHistory) -> EditHistory) {
        val before = history
        history = change(before)
        if (history != before) keep()
    }

    private fun keep(isSaved: Boolean = false) {
        if (photo == null) return
        tools.drafts.put(Draft(uri, edits, System.currentTimeMillis(), takenAt, isSaved))
    }

    /** Takes a photo that cannot be opened any more off the list of unfinished ones. */
    fun forget() = tools.drafts.remove(uri)

    fun save(options: SaveOptions) = work { onProgress ->
        val edits = edits
        tools.saver.save(uri, edits, options, onProgress)
        // Nothing is left to finish.
        if (edits == this.edits) keep(isSaved = true)
        SaveState.Saved
    }

    fun share(options: SaveOptions) = work { onProgress ->
        SaveState.ReadyToShare(tools.saver.copyToShare(uri, edits, options, onProgress), options.format.mimeType)
    }

    /** Goes on although the screen is turned, but not after the editor is left. */
    private fun work(make: suspend (onProgress: (Float) -> Unit) -> SaveState) {
        if (saving?.isActive == true) return
        commit()
        saveState = SaveState.Working(0f)
        saving = scope.launch {
            saveState = try {
                // Progress is told on whichever thread did the work.
                make { part -> scope.launch { if (saveState is SaveState.Working) saveState = SaveState.Working(part) } }
            } catch (e: SaveException) {
                Log.w("Gyeol", "Could not save", e)
                SaveState.Failed(e.problem)
            } catch (e: GlException) {
                Log.w("Gyeol", "Could not draw the photo to save", e)
                SaveState.Failed(null)
            }
        }
    }

    /** Stops what is being saved, or puts away how it ended. */
    fun clearSaveState() {
        saving?.cancel()
        saving = null
        saveState = SaveState.Idle
    }

    suspend fun hasLocation(): Boolean = tools.saver.hasLocation(uri)

    /** The edited photo with its longer side near [edge] pixels, or null when it cannot be made. */
    suspend fun smallResult(edge: Int): Bitmap? = photo?.let { smallResult(it, edits, edge) }

    private suspend fun smallResult(photo: EditablePhoto, edits: Edits, edge: Int): Bitmap? = try {
        val (width, height) = edits.crop.resultSize(photo.width, photo.height)
        val scale = minOf(edge.toFloat() / maxOf(width, height), photo.bitmap.width.toFloat() / photo.width)
        val small = withContext(Dispatchers.Default) {
            val bitmap = photo.bitmap.scale(
                (photo.width * scale).roundToInt().coerceAtLeast(1), (photo.height * scale).roundToInt().coerceAtLeast(1),
            )
            EditablePhoto(bitmap, photo.width, photo.height)
        }
        tools.engine.render(small, edits, scale)
    } catch (e: GlException) {
        Log.w("Gyeol", "Could not make a small picture", e)
        null
    }

    override fun onRetained() = Unit
    override fun onEnteredComposition() = Unit
    override fun onExitedComposition() = Unit
    override fun onUnused() = close()

    override fun onRetired() {
        commit()
        val photo = photo
        val edits = edits
        if (photo != null) tools.drafts.putPicture(uri) { smallResult(photo, edits, LIST_EDGE) }
        close()
    }

    private fun close() {
        scope.cancel()
        preview?.close()
    }

    private companion object {
        const val LIST_EDGE = 256
    }
}
