package io.github.lsk0522.gyeol.edit

import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.retain.RetainObserver
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.lsk0522.gyeol.core.auto.Face
import io.github.lsk0522.gyeol.core.edit.Cover
import io.github.lsk0522.gyeol.core.edit.Edits
import io.github.lsk0522.gyeol.core.edit.MarginShape
import io.github.lsk0522.gyeol.core.edit.Motion
import io.github.lsk0522.gyeol.core.edit.MotionKind
import io.github.lsk0522.gyeol.library.EditablePhoto
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Something new that is made out of the photo as it is edited now. It goes on while the screen is turned. */
@Stable
abstract class RemakeSession(protected val remaker: PhotoRemaker, protected val uri: Uri, protected val edits: Edits) : RetainObserver {
    protected val scope: CoroutineScope = MainScope()

    /** The photo to begin with, small. Null until it is there. */
    var photo by mutableStateOf<EditablePhoto?>(null)
        private set

    /** What will come out. */
    var picture by mutableStateOf<Bitmap?>(null)
        protected set
    var isWorking by mutableStateOf(true)
        private set

    /** How far saving is, or null while nothing is saved. */
    var saving by mutableStateOf<Float?>(null)
        private set
    var problem by mutableStateOf<SaveProblem?>(null)
        private set
    private var work: Job? = null

    init {
        // After the class that this belongs to is complete.
        scope.launch {
            delay(1)
            work {
                photo = remaker.shown(uri, edits) ?: throw SaveException(SaveProblem.UNREADABLE)
                picture = photo?.bitmap
                begin()
            }
        }
    }

    protected abstract suspend fun begin()

    /** Works on what is shown. Whatever was under way is no longer wanted. */
    protected fun work(what: suspend () -> Unit) {
        work?.cancel()
        isWorking = true
        run { what() }
    }

    protected fun save(onDone: (Uri) -> Unit, what: suspend (tell: (Float) -> Unit) -> Uri) {
        work?.cancel()
        saving = 0f
        run { onDone(what { part -> scope.launch { if (saving != null) saving = part } }) }
    }

    fun stop() {
        work?.cancel()
        saving = null
        isWorking = false
    }

    private fun run(what: suspend () -> Unit) {
        problem = null
        work = scope.launch {
            try {
                what()
            } catch (e: SaveException) {
                Log.w("Gyeol", "Could not make it", e)
                problem = e.problem
            } catch (e: GlException) {
                Log.w("Gyeol", "The graphics chip gave up", e)
                problem = SaveProblem.NOT_WRITTEN
            } catch (e: OutOfMemoryError) {
                problem = SaveProblem.TOO_LARGE
            }
            saving = null
            isWorking = false
        }
    }

    override fun onRetained() = Unit
    override fun onEnteredComposition() = Unit
    override fun onExitedComposition() = Unit
    override fun onRetired() = scope.cancel()
    override fun onUnused() = scope.cancel()
}

/** More room around the photo. */
class MarginSession(remaker: PhotoRemaker, uri: Uri, edits: Edits) : RemakeSession(remaker, uri, edits) {
    var shape by mutableStateOf(MarginShape.AROUND)
        private set
    var amount by mutableStateOf(10)
        private set

    fun isPossible(shape: MarginShape): Boolean =
        photo?.let { remaker.margins(shape, amount, it.width, it.height) }?.isEmpty == false

    override suspend fun begin() = widen()

    private suspend fun widen() {
        val photo = photo?.bitmap ?: return
        val margins = remaker.margins(shape, amount, photo.width, photo.height) ?: return
        picture = remaker.widened(photo, margins) {}
    }

    fun choose(shape: MarginShape) {
        this.shape = shape
        work { widen() }
    }

    fun choose(amount: Int) {
        this.amount = amount
        work {
            // The finger may still be moving.
            delay(300)
            widen()
        }
    }

    fun save(onDone: (Uri) -> Unit) = save(onDone) { tell -> remaker.saveWidened(uri, edits, shape, amount, tell) }
}

/** Open eyes from another photo of the same moment. */
class EyesSession(remaker: PhotoRemaker, uri: Uri, edits: Edits, private val takenAt: Long?) : RemakeSession(remaker, uri, edits) {
    /** Those in the photo, from left to right. Null until they were looked for. */
    var faces by mutableStateOf<List<Face>?>(null)
        private set
    var donors by mutableStateOf<List<Donor>>(emptyList())
        private set

    /** The place of the chosen one among [faces]. */
    var face by mutableStateOf(0)

    /** Whose eyes each face gets. */
    var choices by mutableStateOf<Map<Int, EyeChoice>>(emptyMap())
        private set

    /** Whether the last photos that were added had nobody of this one in them. */
    var foundNobody by mutableStateOf(false)
        private set

    override suspend fun begin() {
        val found = photo?.let { remaker.facesIn(it) }.orEmpty().sortedBy { it.left }
        faces = found
        if (found.isNotEmpty() && takenAt != null) look(remaker.shotsAround(uri, takenAt))
    }

    fun add(photos: List<Uri>) = work {
        foundNobody = false
        val before = donors.size
        look(photos.filter { new -> new != uri && donors.none { it.uri == new } })
        foundNobody = donors.size == before
    }

    private suspend fun look(photos: List<Uri>) {
        for (photo in photos) {
            val donor = remaker.donor(photo, edits) ?: continue
            if (faces.orEmpty().any { remaker.choiceFor(it, donor) != null }) donors += donor
        }
    }

    /** What the chosen face can get. */
    fun offers(): List<EyeChoice> {
        val mine = faces?.getOrNull(face) ?: return emptyList()
        return donors.mapNotNull { remaker.choiceFor(mine, it) }
    }

    fun choose(choice: EyeChoice?) {
        choices = if (choice == null) choices - face else choices + (face to choice)
        val photo = photo?.bitmap ?: return
        work { picture = if (choices.isEmpty()) photo else remaker.withEyes(photo, choices.values) }
    }

    fun save(onDone: (Uri) -> Unit) = save(onDone) { tell -> remaker.saveEyes(uri, edits, choices.values, tell) }
}

/** A short video that moves over the photo. */
class MotionSession(remaker: PhotoRemaker, uri: Uri, edits: Edits) : RemakeSession(remaker, uri, edits) {
    var motion by mutableStateOf(Motion())
        private set
    var depth by mutableStateOf<Cover?>(null)
        private set

    /** Whether the model could not say how near anything is. */
    var hasNoDepth by mutableStateOf(false)
        private set
    var isSaved by mutableStateOf(false)
        private set

    override suspend fun begin() = Unit

    fun choose(motion: Motion) {
        val needsDepth = motion.kind == MotionKind.DEEP && depth == null
        this.motion = motion
        isSaved = false
        if (needsDepth) work {
            depth = photo?.let { remaker.depth(it) }
            hasNoDepth = depth == null
        }
    }

    fun save() {
        isSaved = false
        save({ isSaved = true }) { tell -> remaker.saveMotion(uri, edits, motion, tell) }
    }
}
