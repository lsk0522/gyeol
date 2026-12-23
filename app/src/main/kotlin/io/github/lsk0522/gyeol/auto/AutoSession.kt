package io.github.lsk0522.gyeol.auto

import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.retain.RetainObserver
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.core.graphics.scale
import androidx.core.net.toUri
import io.github.lsk0522.gyeol.core.auto.AutoSettings
import io.github.lsk0522.gyeol.core.auto.Choice
import io.github.lsk0522.gyeol.core.auto.PhotoFacts
import io.github.lsk0522.gyeol.core.auto.Plan
import io.github.lsk0522.gyeol.core.auto.Style
import io.github.lsk0522.gyeol.core.edit.Edits
import io.github.lsk0522.gyeol.core.edit.SaveOptions
import io.github.lsk0522.gyeol.edit.EditorTools
import io.github.lsk0522.gyeol.edit.GlException
import io.github.lsk0522.gyeol.edit.SaveException
import io.github.lsk0522.gyeol.edit.SaveState
import io.github.lsk0522.gyeol.library.EditablePhoto
import io.github.lsk0522.gyeol.library.openToEdit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * The parts of the app that correct photos by themselves.
 *
 * @property render makes the edited copy of a photo, as large as the photo it is given
 * @property save writes an edited copy to the gallery
 * @property delete takes such a copy out again
 */
class AutoTools(
    val editor: EditorTools,
    val reader: PhotoReader,
    val saver: BatchSaver,
    val render: suspend (EditablePhoto, Edits) -> Bitmap = { photo, edits -> editor.engine.render(photo, edits) },
    val save: suspend (SaveJob, SaveOptions, onProgress: (Float) -> Unit) -> Uri =
        { job, options, onProgress -> editor.saver.save(job.uri, job.edits, options, onProgress = onProgress) },
    val delete: suspend (Uri) -> Unit = { editor.saver.delete(it) },
)

/** A copy with its longer side at most [edge]. */
internal fun EditablePhoto.shrunk(edge: Int): EditablePhoto {
    val part = edge.toFloat() / maxOf(bitmap.width, bitmap.height)
    if (part >= 1) return this
    val small = bitmap.scale(
        (bitmap.width * part).roundToInt().coerceAtLeast(1), (bitmap.height * part).roundToInt().coerceAtLeast(1),
    )
    return EditablePhoto(small, width, height)
}

/**
 * @property edits what the photo at [uri] was saved with
 * @property isAutomatic whether the app saved it by itself
 */
data class SavedCopy(val uri: Uri, val edits: Edits, val isAutomatic: Boolean = false)

/**
 * What has to be known about a photo to come back to it later.
 *
 * @property saved the copy made last
 * @property choosing false while a photo that was corrected at once has not been touched
 */
data class AutoMemory(val choice: Choice = Choice(), val saved: SavedCopy? = null, val choosing: Boolean = true) {
    fun encode(): List<String?> =
        listOf(choice.encode(), saved?.uri?.toString(), saved?.edits?.encode(), saved?.isAutomatic.toString(), choosing.toString())

    companion object {
        fun decode(parts: List<String?>) = AutoMemory(
            Choice.decode(parts[0].orEmpty()),
            parts[1]?.let { SavedCopy(it.toUri(), Edits.decode(parts[2].orEmpty()), parts[3].toBoolean()) },
            parts[4].toBoolean(),
        )
    }
}

/** The photo before and after, both cut and turned the same way. */
class Comparison(val before: Bitmap, val after: Bitmap)

/** One photo that is corrected automatically. It stays while the screen is turned. */
@Stable
class AutoSession(
    private val tools: AutoTools,
    val uri: Uri,
    private val settings: AutoSettings,
    start: AutoMemory,
) : RetainObserver {
    private val scope: CoroutineScope = MainScope()

    var memory by mutableStateOf(start)
        private set
    val choice: Choice get() = memory.choice

    private var photo by mutableStateOf<EditablePhoto?>(null)

    /** Null while the photo is being read. */
    var facts by mutableStateOf<PhotoFacts?>(null)
        private set
    var isUnreadable by mutableStateOf(false)
        private set

    /** Whether this phone cannot draw the result. */
    var hasFailed by mutableStateOf(false)
        private set

    val plan: Plan? by derivedStateOf { facts?.plan(choice, settings) }

    var comparison by mutableStateOf<Comparison?>(null)
        private set

    /** Small pictures of the styles. */
    var samples by mutableStateOf<Map<Style, Bitmap>>(emptyMap())
        private set

    var saveState by mutableStateOf<SaveState>(SaveState.Idle)
        private set
    private var saving: Job? = null

    /** Whether the photo as it is now has been saved. */
    val isSaved: Boolean get() = memory.saved?.edits.let { it != null && it == plan?.edits }

    init {
        scope.launch {
            val opened = tools.editor.resolver.openToEdit(uri, PREVIEW_EDGE)
            if (opened == null) {
                isUnreadable = true
                return@launch
            }
            photo = opened
            comparison = Comparison(opened.bitmap, opened.bitmap)
            facts = tools.reader.read(uri, opened, settings.usesAi)
            launch { drawResults(opened) }
            launch { drawSamples(withContext(Dispatchers.Default) { opened.shrunk(SAMPLE_EDGE) }) }
        }
    }

    /** The strength can move faster than photos are drawn, so only the newest one is. */
    private suspend fun drawResults(photo: EditablePhoto) {
        var cut: Pair<Edits, Bitmap> = Edits() to photo.bitmap
        snapshotFlow { plan?.edits }.filterNotNull().conflate().collect { edits ->
            try {
                val after = tools.render(photo, edits)
                val justCut = Edits().with(edits.crop)
                if (cut.first != justCut) {
                    cut = justCut to if (justCut.isUnchanged) photo.bitmap else tools.render(photo, justCut)
                }
                comparison = Comparison(cut.second, after)
            } catch (e: GlException) {
                Log.w("Gyeol", "Could not draw the corrected photo", e)
                hasFailed = true
            }
        }
    }

    private suspend fun drawSamples(photo: EditablePhoto) {
        // The strength is left out, or the pictures would keep changing under the finger.
        snapshotFlow { facts?.plan(choice.copy(style = null, strength = null), settings) }.filterNotNull()
            .collectLatest { plan ->
                for (style in Style.entries) {
                    try {
                        val sample = tools.render(photo, plan.edits(style, settings.currentTaste.strengthFor(style)))
                        samples = samples + (style to sample)
                    } catch (e: GlException) {
                        Log.w("Gyeol", "Could not draw a sample", e)
                        return@collectLatest
                    }
                }
            }
    }

    fun choose(choice: Choice) {
        if (saving?.isActive == true) return
        memory = memory.copy(choice = choice, choosing = true)
        saveState = SaveState.Idle
    }

    /** Shows the three styles instead of only the result. */
    fun showStyles() {
        memory = memory.copy(choosing = true)
    }

    /**
     * Saves the photo as it is now.
     *
     * A copy that the app had saved by itself is replaced, because the user just decided on another one.
     */
    fun save(options: SaveOptions, onSaved: (Plan) -> Unit = {}) {
        val plan = plan ?: return
        if (saving?.isActive == true) return
        saveState = SaveState.Working(0f)
        saving = scope.launch {
            saveState = try {
                val copy = tools.save(SaveJob(uri, plan.edits), options) { part ->
                    scope.launch { if (saveState is SaveState.Working) saveState = SaveState.Working(part) }
                }
                val before = memory.saved
                memory = memory.copy(
                    // The taste may change now, but not this photo.
                    choice = choice.copy(style = plan.style, strength = plan.strength),
                    saved = SavedCopy(copy, plan.edits, isAutomatic = !memory.choosing),
                )
                if (before?.isAutomatic == true) tools.delete(before.uri)
                onSaved(plan)
                SaveState.Saved
            } catch (e: SaveException) {
                Log.w("Gyeol", "Could not save", e)
                SaveState.Failed(e.problem)
            } catch (e: GlException) {
                Log.w("Gyeol", "Could not draw the photo to save", e)
                SaveState.Failed(null)
            }
        }
    }

    /** Stops saving, or takes the saved copy out of the gallery again. The original is not touched. */
    fun undoSave() {
        val wasSaving = saving
        val copy = memory.saved
        memory = memory.copy(saved = null, choosing = true)
        saveState = SaveState.Idle
        saving = scope.launch {
            if (wasSaving?.isActive == true) wasSaving.cancel() else if (copy != null) tools.delete(copy.uri)
        }
    }

    override fun onRetained() = Unit
    override fun onEnteredComposition() = Unit
    override fun onExitedComposition() = Unit
    override fun onUnused() = scope.cancel()
    override fun onRetired() = scope.cancel()

    private companion object {
        /** Enough for the screen, and quick to draw again while the strength moves. */
        const val PREVIEW_EDGE = 1600
        const val SAMPLE_EDGE = 360
    }
}
