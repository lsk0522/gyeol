package io.github.lsk0522.gyeol.core.video

import io.github.lsk0522.gyeol.core.auto.AutoSettings
import io.github.lsk0522.gyeol.core.auto.Choice
import io.github.lsk0522.gyeol.core.auto.Keep
import io.github.lsk0522.gyeol.core.auto.Measures
import io.github.lsk0522.gyeol.core.auto.PhotoFacts
import io.github.lsk0522.gyeol.core.auto.Plan
import io.github.lsk0522.gyeol.core.auto.Style
import io.github.lsk0522.gyeol.core.edit.Adjustment
import io.github.lsk0522.gyeol.core.edit.Edits
import io.github.lsk0522.gyeol.core.edit.Picture
import kotlin.math.abs

/** A still from a video. Small ones are enough to compare. */
class Still(val time: Long, val picture: Picture)

/** Finds the places where the camera was cut, and not only moved. */
object SceneFinder {
    /** How large the longer side of a [Still] should be. */
    const val EDGE = 160

    /** How many stills are looked at to begin with. Longer videos get wider gaps. */
    private const val MOST_STILLS = 90
    private const val SMALLEST_GAP = SECOND / 2

    /** A shorter scene is a flash or a mistake. */
    const val SHORTEST = 7 * SECOND / 10

    /** How different two stills must be to be different scenes. */
    const val DIFFERENT = 0.3f

    /** When to look first. */
    fun times(length: Long): List<Long> {
        val gap = maxOf(SMALLEST_GAP, length / MOST_STILLS)
        return (0 until length step gap).toList().let {
            // The end of a video is often black or cannot be read any more.
            val last = length - minOf(SECOND / 10, length / 2)
            if (last - it.last() > SMALLEST_GAP / 2) it + last else it
        }
    }

    /**
     * How different two stills are, from 0 to about 1.
     *
     * The colours tell places apart even when everything moves, and coarse squares see a cut between places of the
     * same colours.
     */
    fun difference(a: Picture, b: Picture): Float {
        val colorsA = colorsOf(a)
        val colorsB = colorsOf(b)
        val colors = colorsA.indices.sumOf { abs(colorsA[it] - colorsB[it]).toDouble() }.toFloat() / 2
        val squaresA = a.shrunk(SQUARES, SQUARES).pixels
        val squaresB = b.shrunk(SQUARES, SQUARES).pixels
        var moved = 0f
        for (i in squaresA.indices) for (shift in 0..16 step 8) {
            moved += abs((squaresA[i] shr shift and 0xFF) - (squaresB[i] shr shift and 0xFF))
        }
        val squares = moved / (squaresA.size * 3 * 255f)
        return 0.6f * colors + 0.4f * minOf(1f, squares * 4)
    }

    private const val SQUARES = 8

    /** How much of the picture has each of 64 colours. Neighbours share, so a little more light changes only a little. */
    private fun colorsOf(picture: Picture): FloatArray {
        val counts = FloatArray(64)
        for (pixel in picture.pixels) {
            val r = (pixel shr 16 and 0xFF) / 255f * 3
            val g = (pixel shr 8 and 0xFF) / 255f * 3
            val b = (pixel and 0xFF) / 255f * 3
            for (i in 0..7) {
                val high = Triple(i and 1, i shr 1 and 1, i shr 2 and 1)
                val rAt = minOf(r.toInt(), 2)
                val gAt = minOf(g.toInt(), 2)
                val bAt = minOf(b.toInt(), 2)
                val share = part(r - rAt, high.first) * part(g - gAt, high.second) * part(b - bAt, high.third)
                counts[((rAt + high.first) * 4 + gAt + high.second) * 4 + bAt + high.third] += share
            }
        }
        for (i in counts.indices) counts[i] /= picture.pixels.size
        return counts
    }

    private fun part(rest: Float, high: Int): Float = if (high == 1) rest else 1 - rest

    /**
     * The first moments of all scenes but the first.
     *
     * Between two stills that differ, it looks closer until the change lies between two frames. A pan changes
     * everything too, but bit by bit, so nothing is left of it when looked at closely.
     *
     * @param frame how long one frame is shown
     * @param look the frame that is shown at a time, or null when it cannot be read
     */
    fun cuts(stills: List<Still>, frame: Long, length: Long, look: (Long) -> Still?): List<Long> {
        val found = mutableListOf<Long>()
        fun search(a: Still, b: Still) {
            if (difference(a.picture, b.picture) < DIFFERENT) return
            if (b.time - a.time <= frame * 3 / 2) {
                found += b.time / 1000 * 1000
                return
            }
            val middle = look((a.time + b.time) / 2)
            if (middle == null) {
                // There is a change, although nobody can say when exactly.
                found += b.time / 1000 * 1000
                return
            }
            search(a, middle)
            search(middle, b)
        }
        stills.zipWithNext { a, b -> a to b }.forEach { (a, b) -> search(a, b) }
        val cuts = mutableListOf<Long>()
        for (cut in found.sorted()) {
            if (cut - (cuts.lastOrNull() ?: 0) >= SHORTEST && length - cut >= SHORTEST) cuts += cut
        }
        return cuts
    }
}

/** How a scene looks at one moment, to follow light that changes while the camera runs. */
class Glimpse(val time: Long, val measures: Measures)

/**
 * A part of a video without cuts.
 *
 * @property from in the time of the source, as [to]
 * @property still the moment that stands for all of it
 * @property facts what was found out about that moment
 * @property glimpses in order of time
 */
class Scene(val from: Long, val to: Long, val still: Long, val facts: PhotoFacts, val glimpses: List<Glimpse> = emptyList()) {
    fun plan(choice: Choice, settings: AutoSettings): Plan =
        // A tilt changes while a camera is carried, so one angle for all of it would be wrong most of the time.
        facts.plan(choice.copy(keep = Keep(choice.keep.light, tilt = true)), settings)

    /**
     * The look over time: a single one, unless the light changes a lot.
     *
     * Only the light follows, and slowly. Values that jump from frame to frame would make the video flicker.
     */
    fun keys(plan: Plan): List<Key> {
        if (plan.keep.light || glimpses.size < 3) return emptyList()
        val wanted = glimpses.map { glimpse ->
            val there = PhotoFacts(facts.width, facts.height, glimpse.measures, facts.shot, facts.guess, facts.faces)
            there.plan(Choice(plan.reading.subject, plan.style, plan.strength, plan.keep), AutoSettings()).edits
        }
        val smooth = Followed.associateWith { smoothed(wanted.map { edits -> edits[it] }) }
        val exposure = smooth.getValue(Adjustment.EXPOSURE)
        if (exposure.max() - exposure.min() < WORTH_FOLLOWING) return emptyList()
        return glimpses.mapIndexed { i, glimpse ->
            Key(glimpse.time, Followed.fold(plan.edits) { edits, it -> edits.with(it, smooth.getValue(it)[i]) })
        }
    }

    private fun smoothed(values: List<Int>): List<Int> = values.indices.map { i ->
        val before = values[(i - 1).coerceAtLeast(0)]
        val after = values[(i + 1).coerceAtMost(values.lastIndex)]
        (before + 2 * values[i] + after) / 4
    }

    private companion object {
        val Followed = listOf(Adjustment.EXPOSURE, Adjustment.HIGHLIGHTS, Adjustment.SHADOWS)

        /** In hundredths of a stop. Less is not seen as a change of light, but as flicker. */
        const val WORTH_FOLLOWING = 40
    }
}

/** What the user decided about a video. [scenes] has one choice for each scene. */
data class VideoChoice(val scenes: List<Choice>, val isSameEverywhere: Boolean = false) {
    /** With the same look everywhere, a new style or strength goes to all scenes. What a scene shows stays its own. */
    fun with(scene: Int, choice: Choice): VideoChoice = copy(
        scenes = scenes.mapIndexed { i, it ->
            if (i == scene) choice
            else if (isSameEverywhere) it.copy(style = choice.style, strength = choice.strength)
            else it
        },
    )

    /** The look of the scene that is being watched spreads to the others. */
    fun sameEverywhere(isOn: Boolean, style: Style, strength: Int): VideoChoice =
        if (isOn) VideoChoice(scenes.map { it.copy(style = style, strength = strength) }, true)
        else copy(isSameEverywhere = false)
}

/** The automatic correction of a whole video, one clip for each scene. */
fun corrected(source: Source, scenes: List<Scene>, plans: List<Plan>): VideoEdits =
    VideoEdits(
        listOf(source),
        scenes.zip(plans) { scene, plan -> Clip(0, scene.from, scene.to, plan.edits.with(Edits().crop), scene.keys(plan)) },
    )
