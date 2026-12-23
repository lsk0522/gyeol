package io.github.lsk0522.gyeol.edit

import android.graphics.Bitmap
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.lsk0522.gyeol.core.edit.Adjustment
import io.github.lsk0522.gyeol.core.edit.Mask
import io.github.lsk0522.gyeol.core.edit.Person
import io.github.lsk0522.gyeol.core.edit.Picture
import io.github.lsk0522.gyeol.core.edit.Point
import io.github.lsk0522.gyeol.core.edit.Repair
import io.github.lsk0522.gyeol.core.edit.Shape
import io.github.lsk0522.gyeol.core.edit.Stroke
import io.github.lsk0522.gyeol.core.edit.Thing
import io.github.lsk0522.gyeol.core.edit.bystanders
import io.github.lsk0522.gyeol.core.edit.eraseOf
import io.github.lsk0522.gyeol.core.edit.placeToCover
import io.github.lsk0522.gyeol.core.edit.placement
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** @property isEmpty whether the mask is nowhere */
class MaskPicture(val bitmap: Bitmap, val isEmpty: Boolean)

/** What has to look at the photo before a mask or a repair can be made. It goes on while the screen is turned. */
@Stable
class PlaceWork(private val session: EditorSession, private val scope: CoroutineScope) {
    private val preparer get() = session.tools.preparer
    private var running by mutableIntStateOf(0)

    /** Places that were turned down. */
    private val tried = HashMap<Stroke, MutableList<Pair<Int, Int>>>()

    val isBusy: Boolean get() = running > 0

    /** What was painted to be erased, until it is. */
    var painted by mutableStateOf<List<Stroke>>(emptyList())

    /** The thing that was touched to be erased. */
    var touched by mutableStateOf<Shape.Touched?>(null)
    val hasMarks: Boolean get() = painted.isNotEmpty() || touched != null

    fun forgetMarks() {
        painted = emptyList()
        touched = null
    }

    /** Everyone in the photo, from left to right. Null until they were looked for. */
    var everyone by mutableStateOf<List<Person>?>(null)
        private set

    /** The places among [everyone] of those who are to be taken away. */
    var leaving by mutableStateOf<Set<Int>>(emptySet())

    /** Looks for people, and chooses those who only happened to be there. */
    fun findBystanders() = launch {
        val gone = gone()
        val found = people()
        everyone = found
        leaving = bystanders(found).toSet() - gone
    }

    /** Those who were taken away already. */
    fun gone(): Set<Int> =
        session.edits.repairs.mapNotNull { ((it as? Repair.Erase)?.found as? Shape.Person)?.number }.toSet()

    /** Takes away everyone who was chosen. */
    fun eraseLeaving() {
        val found = everyone ?: return
        val repairs = leaving.sorted().filter { it in found.indices }.map { eraseOf(found, it) }
        leaving = emptySet()
        if (repairs.isNotEmpty()) session.apply(session.edits.withRepairs(session.edits.repairs + repairs))
    }

    suspend fun countDust(): Int = session.photo?.let { preparer.countDust(it, session.edits) } ?: 0

    /** Takes away what was painted or touched. */
    fun erase(): Repair.Erase? {
        if (!hasMarks) return null
        val erase = Repair.Erase(painted, touched)
        forgetMarks()
        session.apply(session.edits.withRepairs(session.edits.repairs + erase))
        return erase
    }

    /** A small square picture of the photo with [mask] in [tint]. */
    suspend fun picture(mask: Mask, tint: Int): MaskPicture? {
        val photo = session.photo ?: return null
        val cover = preparer.cover(photo, mask) ?: return null
        val edits = session.edits
        return withContext(Dispatchers.Default) {
            val (width, height) = edits.crop.resultSize(photo.width, photo.height)
            val square = minOf(width, height).toFloat()
            val placement = edits.placement(photo.width, photo.height)
            val pixels = photo.picture.small(tint) { column, row ->
                val x = 0.5f + (column - 0.5f) * square / width
                val y = 0.5f + (row - 0.5f) * square / height
                val at = placement.x(x, y) to placement.y(x, y)
                at to cover.at(at.first, at.second)
            }
            MaskPicture(pixels, isEmpty = cover.values.none { it > 0.1f })
        }
    }

    /** A small square picture of [person]. */
    suspend fun picture(person: Person): Bitmap? = session.photo?.let { photo ->
        withContext(Dispatchers.Default) {
            val all = person.all
            val places = all.values.indices.filter { all.values[it] > 0.5f }
            if (places.isEmpty()) return@withContext null
            val left = places.minOf { it % all.width }
            val right = places.maxOf { it % all.width }
            val top = places.first() / all.width
            val bottom = places.last() / all.width
            val wide = (right - left + 1f) / all.width * photo.width
            val high = (bottom - top + 1f) / all.height * photo.height
            // All of a standing person would be tiny, so it is about the upper part.
            val edge = (minOf(maxOf(wide, high), wide * 1.6f) * 1.1f).coerceAtMost(minOf(photo.width, photo.height).toFloat())
            val startX = ((left + right + 1f) / 2 / all.width * photo.width - edge / 2).coerceIn(0f, photo.width - edge)
            val startY = (top.toFloat() / all.height * photo.height - edge * 0.05f).coerceIn(0f, photo.height - edge)
            photo.picture.small(0) { column, row ->
                ((startX + column * edge) / photo.width to (startY + row * edge) / photo.height) to 0f
            }
        }
    }

    /** From left to right. */
    suspend fun people(): List<Person> = session.photo?.let { preparer.findings(it).people() }.orEmpty()

    /** What there is of a landscape. */
    suspend fun things(): List<Thing> =
        session.photo?.let { photo -> preparer.findings(photo).things() }.orEmpty().let { found -> Thing.Landscape.filter { it in found } }

    /** How many faces and how many blemishes on them were found. */
    suspend fun countSpots(): Pair<Int, Int>? = session.photo?.let { preparer.countSpots(it, session.edits) }

    /** Keeps what the photo is about sharp. */
    fun focusOnSubject() = launch {
        val (focus, range) = session.photo?.let { preparer.focus(it) } ?: return@launch
        val next = session.edits.with(Adjustment.LENS_BLUR_FOCUS to focus, Adjustment.LENS_BLUR_RANGE to range)
        // The finger may still be on the slider that this began with.
        if (session.edits == session.history.settled) session.apply(next) else session.change(next)
    }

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

private const val SMALL_EDGE = 128

/** A square of [SMALL_EDGE] pixels. [from] says where each comes from, 0 to 1 each way, and how much of [tint] it gets. */
private fun Picture.small(tint: Int, from: (Float, Float) -> Pair<Pair<Float, Float>, Float>): Bitmap {
    val pixels = IntArray(SMALL_EDGE * SMALL_EDGE) { place ->
        val (at, part) = from((place % SMALL_EDGE + 0.5f) / SMALL_EDGE, (place / SMALL_EDGE + 0.5f) / SMALL_EDGE)
        // The four pixels around it, because the photo has a few for each of these.
        fun pixel(right: Int, down: Int): Int {
            val column = (at.first * width + right - 0.5f).toInt().coerceIn(0, width - 1)
            val row = (at.second * height + down - 0.5f).toInt().coerceIn(0, height - 1)
            return pixels[row * width + column]
        }
        val around = intArrayOf(pixel(0, 0), pixel(1, 0), pixel(0, 1), pixel(1, 1))
        fun level(shift: Int): Int {
            val own = around.sumOf { it shr shift and 0xFF } / 4f
            return (own + ((tint shr shift and 0xFF) - own) * part * 0.55f).toInt()
        }
        0xFF shl 24 or (level(16) shl 16) or (level(8) shl 8) or level(0)
    }
    return Bitmap.createBitmap(pixels, SMALL_EDGE, SMALL_EDGE, Bitmap.Config.ARGB_8888)
}
