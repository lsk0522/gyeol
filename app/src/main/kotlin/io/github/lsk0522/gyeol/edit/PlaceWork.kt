package io.github.lsk0522.gyeol.edit

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import io.github.lsk0522.gyeol.core.edit.Adjustment
import io.github.lsk0522.gyeol.core.edit.Cover
import io.github.lsk0522.gyeol.core.edit.Mask
import io.github.lsk0522.gyeol.core.edit.Person
import io.github.lsk0522.gyeol.core.edit.Point
import io.github.lsk0522.gyeol.core.edit.Repair
import io.github.lsk0522.gyeol.core.edit.Stroke
import io.github.lsk0522.gyeol.core.edit.Thing
import io.github.lsk0522.gyeol.core.edit.placeToCover
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What has to look at the photo before a mask or a repair can be made. It goes on while the screen is turned. */
@Stable
class PlaceWork(private val session: EditorSession, private val scope: CoroutineScope) {
    private val preparer get() = session.tools.preparer
    private var running by mutableIntStateOf(0)

    /** Places that were turned down. */
    private val tried = HashMap<Stroke, MutableList<Pair<Int, Int>>>()

    val isBusy: Boolean get() = running > 0

    /** Where [mask] is, or null when the photo is not open yet. */
    suspend fun cover(mask: Mask): Cover? = session.photo?.let { preparer.cover(it, mask) }

    /** From left to right. */
    suspend fun people(): List<Person> = session.photo?.let { preparer.findings(it).people() }.orEmpty()

    /** What there is of a landscape. */
    suspend fun things(): List<Thing> =
        session.photo?.let { photo -> preparer.findings(photo).things() }.orEmpty().let { found -> Thing.Landscape.filter { it in found } }

    /** How many faces and how many blemishes on them were found. */
    suspend fun countSpots(): Pair<Int, Int>? = session.photo?.let { preparer.countSpots(it, session.edits) }

    /** The focus and the range that keep what the photo is about sharp. */
    suspend fun focus(): Pair<Int, Int>? = session.photo?.let { preparer.focus(it) }

    /** Makes the place at [point] the sharpest one. */
    fun focusOn(point: Point) = launch {
        val near = session.photo?.let { preparer.findings(it).depth() }?.at(point.x, point.y) ?: return@launch
        session.apply(session.edits.with(Adjustment.LENS_BLUR_FOCUS, (near * 100 + 0.5f).toInt()))
    }

    /** Covers what was painted with a place that fits, and hands over the new repair. */
    fun cover(stroke: Stroke, heals: Boolean, opacity: Int = 100, onDone: (Repair.Patch) -> Unit = {}) = launch {
        val patch = placeFor(stroke, emptyList())?.let { (across, down) -> Repair.Patch(stroke, across, down, heals, opacity) }
        if (patch != null) {
            session.apply(session.edits.withRepairs(session.edits.repairs + patch))
            onDone(patch)
        }
    }

    /** Takes what covers [patch] from another place than now, a new one each time. */
    fun coverFromElsewhere(patch: Repair.Patch, onDone: (Repair.Patch) -> Unit) = launch {
        val seen = tried.getOrPut(patch.stroke) { mutableListOf() }
        seen += patch.across to patch.down
        val next = placeFor(patch.stroke, seen)?.let { (across, down) -> patch.copy(across = across, down = down) }
        if (next != null) {
            session.apply(session.edits.withRepairs(session.edits.repairs.map { if (it == patch) next else it }))
            onDone(next)
        }
    }

    private suspend fun placeFor(stroke: Stroke, without: List<Pair<Int, Int>>): Pair<Int, Int>? =
        session.photo?.let { withContext(Dispatchers.Default) { it.picture.placeToCover(stroke, without) } }

    /** Looks for eyes that shine red in the whole photo, or around [point]. */
    fun findRedEyes(point: Point? = null, onNothing: () -> Unit) = launch {
        val known = session.edits.repairs.filterIsInstance<Repair.RedEye>()
        val found = session.photo?.let { preparer.redEyes(it, point) }.orEmpty().filter { eye ->
            known.none { abs(it.middle.x - eye.middle.x) + abs(it.middle.y - eye.middle.y) < 0.01f }
        }
        if (found.isEmpty()) onNothing() else session.apply(session.edits.withRepairs(session.edits.repairs + found))
    }

    private fun launch(work: suspend CoroutineScope.() -> Unit) {
        running++
        scope.launch {
            try {
                work()
            } finally {
                running--
            }
        }
    }
}
