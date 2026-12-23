package io.github.lsk0522.gyeol.edit

import android.content.ContentResolver
import android.content.Intent
import android.content.res.Resources
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import android.util.LruCache
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.retain.RetainObserver
import androidx.compose.runtime.setValue
import io.github.lsk0522.gyeol.core.edit.Adjustment
import io.github.lsk0522.gyeol.core.edit.EditHistory
import io.github.lsk0522.gyeol.core.edit.LensData
import io.github.lsk0522.gyeol.core.edit.withLens
import io.github.lsk0522.gyeol.core.edit.Edits
import io.github.lsk0522.gyeol.core.edit.Part
import io.github.lsk0522.gyeol.core.edit.Picture
import io.github.lsk0522.gyeol.core.edit.RestoredValues
import io.github.lsk0522.gyeol.core.edit.SaveOptions
import io.github.lsk0522.gyeol.core.edit.Upright
import io.github.lsk0522.gyeol.core.edit.Version
import io.github.lsk0522.gyeol.core.edit.taking
import io.github.lsk0522.gyeol.core.edit.uprighted
import io.github.lsk0522.gyeol.core.edit.withoutAberration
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
    val histories: HistoryStore,
    val presets: PresetStore,
    val colorFiles: ColorFileStore,
    val preparer: Preparer = Preparer(null, null),
    val lenses: Lenses? = null,
    val merger: PhotoMerger? = null,
    val remaker: PhotoRemaker? = null,
) {
    /** Edits that were copied to be used on another photo. */
    var copied by mutableStateOf<Edits?>(null)
}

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
 * One photo being edited. It stays while the screen is turned, and each step is kept as it is taken.
 *
 * @param start edits to begin with instead of the ones that were kept
 * @param maxEdge how many pixels of the photo are worth showing on this phone
 */
@Stable
class EditorSession(
    val tools: EditorTools,
    val uri: Uri,
    val takenAt: Long?,
    start: Edits?,
    maxEdge: Int,
) : RetainObserver, EditTarget {
    private val scope: CoroutineScope = MainScope()

    /** What masks and repairs have to find out about the photo. */
    val places = PlaceWork(this, scope)

    var history by mutableStateOf(EditHistory())
        private set
    override val edits: Edits get() = history.current

    /** Newest first. */
    var versions by mutableStateOf<List<Version>>(emptyList())
        private set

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

    /** Whether the photo is being measured, for a change that goes by what is in it. */
    var isMeasuring by mutableStateOf(false)
        private set

    /** Whether the last try to set the photo upright found nothing to go by. */
    var hasNoLines by mutableStateOf(false)
        private set
    private var measuring: Job? = null

    private val pictures = LruCache<Edits, Bitmap>(PICTURES)
    private var small: EditablePhoto? = null

    init {
        scope.launch {
            // Picked files stay readable after a restart only when that is asked for.
            try {
                tools.resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (e: SecurityException) {
                Log.d("Gyeol", "$uri needs no lasting permission, or does not offer it: ${e.message}")
            }
            val first = start ?: tools.drafts.find(uri)?.edits ?: Edits()
            history = tools.histories.history(uri)?.change(first)?.commit() ?: EditHistory(first)
            versions = tools.histories.versions(uri)
            val opened = tools.resolver.openToEdit(uri, maxEdge)
            if (opened == null) {
                isUnreadable = true
            } else {
                preview = PhotoPreview(tools.resources, opened, tools.colorFiles::cube, tools.preparer)
                photo = opened
                if (start != null) keep()
            }
        }
    }

    override fun change(edits: Edits) {
        history = history.change(edits)
    }

    override fun commit() = step { it.commit() }

    fun undo() = step { it.undo() }

    fun redo() = step { it.redo() }

    /** Goes to one of [EditHistory.steps]. */
    fun goTo(step: Int) = step { it.goTo(step) }

    override fun apply(edits: Edits) = step { it.commit().change(edits).commit() }

    private fun step(change: (EditHistory) -> EditHistory) {
        hasNoLines = false
        val before = history
        history = change(before)
        if (history != before) keep()
    }

    private fun keep(isSaved: Boolean = false) {
        if (photo == null) return
        tools.drafts.put(Draft(uri, edits, System.currentTimeMillis(), takenAt, isSaved))
        tools.histories.put(uri, history)
    }

    /** Takes [parts] of the edits of another photo. */
    fun take(other: Edits, parts: Set<Part>) {
        val photo = photo ?: return
        val next = edits.taking(other, parts)
        apply(if (Part.FRAME in parts) next.with(next.crop.fittedTo(photo.width, photo.height)) else next)
    }

    fun keepVersion(name: String) = putVersions(listOf(Version(name, edits, System.currentTimeMillis())) + versions)

    fun rename(version: Version, name: String) = putVersions(versions.map { if (it == version) it.copy(name = name) else it })

    fun remove(version: Version) = putVersions(versions - version)

    private fun putVersions(all: List<Version>) {
        versions = all
        tools.histories.put(uri, all)
    }

    /** Sets lines that lean upright, going by what is in the photo. */
    fun setUpright(mode: Upright) {
        hasNoLines = false
        val photo = photo ?: return
        measure({ it.uprighted(mode, photo.picture, photo.width, photo.height) }) { hasNoLines = true }
    }

    fun removeAberration(isOn: Boolean) {
        val bitmap = photo?.bitmap ?: return
        if (!isOn) return apply(edits.with(Adjustment.ABERRATION, 0))
        measure({ edits ->
            edits.withoutAberration(bitmap.width, bitmap.height) { left, top, width, height ->
                val pixels = IntArray(width * height)
                bitmap.getPixels(pixels, 0, width, left, top, width, height)
                Picture(width, height, pixels)
            }
        })
    }

    /** What the file says about the lens. Null until [findLens] has looked. */
    var shot by mutableStateOf<Lenses.Shot?>(null)
        private set

    /** The lens that is corrected, or the one that would be. */
    var lens by mutableStateOf<LensData?>(null)
        private set

    /** Looks up the lens, for the page about it. */
    fun findLens() {
        val lenses = tools.lenses ?: return
        val chosen = edits[Adjustment.LENS]
        if (shot != null && (chosen == 0 || lens?.number == chosen)) return
        scope.launch {
            val found = shot ?: lenses.shot(tools.resolver, uri).also { shot = it }
            lens = (if (chosen != 0) lenses.find(chosen) else null) ?: lenses.match(found)
        }
    }

    /** Undoes what [lens] did to the photo. Null stops that. */
    fun correctLens(lens: LensData?) {
        if (lens == null) return apply(edits.with(Adjustment.LENS_PROFILE, 0))
        this.lens = lens
        val shot = shot
        val focal = shot?.focal ?: lens.usualFocal ?: return
        apply(edits.withLens(lens, focal, shot?.opening, shot?.crop))
    }

    /** Works out new edits away from the screen's thread. What the user changes meanwhile wins. */
    private fun measure(change: (Edits) -> Edits?, onNothing: () -> Unit = {}) {
        measuring?.cancel()
        isMeasuring = true
        measuring = scope.launch {
            val before = edits
            val after = withContext(Dispatchers.Default) { change(before) }
            isMeasuring = false
            if (after == null) onNothing() else if (edits == before) apply(after)
        }
    }

    /** Takes a photo that cannot be opened any more off the list of unfinished ones. */
    fun forget() = tools.drafts.remove(uri)

    fun save(options: SaveOptions) = work { onProgress ->
        val edits = edits
        tools.saver.save(uri, edits, options, onProgress = onProgress)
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

    /** A little picture of the photo with [edits], to choose by. Null when it cannot be made. */
    suspend fun picture(edits: Edits): Bitmap? {
        val photo = photo ?: return null
        // Without a graphics chip there is still the photo itself.
        return pictures[edits] ?: smallResult(photo, edits, PICTURE_EDGE)?.also { pictures.put(edits, it) } ?: small?.bitmap
    }

    private suspend fun smallResult(photo: EditablePhoto, edits: Edits, edge: Int): Bitmap? = try {
        val (width, height) = edits.crop.resultSize(photo.width, photo.height)
        val scale = minOf(edge.toFloat() / maxOf(width, height), photo.bitmap.width.toFloat() / photo.width)
        val smallWidth = (photo.width * scale).roundToInt().coerceAtLeast(1)
        val smallHeight = (photo.height * scale).roundToInt().coerceAtLeast(1)
        // A little picture is not worth starting the slow models.
        val known = if (tools.preparer.restorer?.knows(photo, edits) == false) edits.reset(RestoredValues) else edits
        val repaired = tools.preparer.repaired(photo, known)
        // Many pictures of the same size are asked for in a row.
        val source = small?.takeIf { it.source === repaired && it.bitmap.width == smallWidth && it.bitmap.height == smallHeight }
            ?: withContext(Dispatchers.Default) {
                repaired.shrunk(smallWidth, smallHeight)
            }.also { small = it }
        tools.engine.render(source, edits.withoutRepairs(), scale)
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
        const val PICTURE_EDGE = 300
        const val PICTURES = 48
    }
}
