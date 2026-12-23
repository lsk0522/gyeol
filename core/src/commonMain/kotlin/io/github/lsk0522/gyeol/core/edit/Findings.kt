package io.github.lsk0522.gyeol.core.edit

import io.github.lsk0522.gyeol.core.auto.Face
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt

// Turns the raw answers of the image models into covers with edges that lie on those of the photo.

/**
 * A model's coarse answer laid over [this], with its edges moved to where the colours change.
 *
 * @param step how many pixels of the picture one place of the model is wide
 */
fun Picture.refined(raw: Cover, step: Float = maxOf(width, height) / maxOf(raw.width, raw.height).toFloat()): Cover {
    val radius = (step * 1.5f).roundToInt().coerceAtLeast(2)
    val followed = withEdges(raw.resized(width, height), radius, 0.0004f)
    // Following edges leaves a little of everything everywhere.
    return followed.map { ((it - 0.15f) / 0.7f).coerceIn(0f, 1f) }
}

/** Depth from 0 for the furthest place to 1 for the nearest, whatever the scale of [raw]. */
fun Picture.depthOf(raw: Cover): Cover {
    val sorted = raw.values.sortedArray()
    val low = sorted[sorted.size / 100]
    val high = sorted[sorted.size - 1 - sorted.size / 100]
    val even = raw.map { ((it - low) / (high - low).coerceAtLeast(1e-6f)).coerceIn(0f, 1f) }
    val step = maxOf(width, height) / maxOf(raw.width, raw.height).toFloat()
    return withEdges(even.resized(width, height), (step * 1.5f).roundToInt().coerceAtLeast(2), 0.0004f)
}

/** Reads the answer of the model that knows 32 kinds of places (trained on ADE20K). */
object PlaceReader {
    const val KINDS = 32

    private val Kinds = mapOf(
        Thing.SKY to listOf(3),
        Thing.PLANTS to listOf(5, 10, 18),
        Thing.ROADS to listOf(7, 12),
        Thing.MOUNTAINS to listOf(17),
        Thing.WATER to listOf(22, 27),
        Thing.BUILDINGS to listOf(1, 2, 26),
        Thing.GROUND to listOf(14, 30),
    )

    /** What takes up enough of the photo to be offered. */
    private const val WORTH_IT = 0.01f

    /** @param scores [KINDS] numbers for each place, the largest for the likeliest kind */
    fun read(width: Int, height: Int, scores: FloatArray): Map<Thing, Cover> {
        val covers = Kinds.keys.associateWith { Cover(width, height) }
        val likely = FloatArray(KINDS)
        for (place in 0 until width * height) {
            var highest = Float.NEGATIVE_INFINITY
            for (kind in 0 until KINDS) highest = maxOf(highest, scores[place * KINDS + kind])
            var total = 0f
            for (kind in 0 until KINDS) {
                likely[kind] = exp(scores[place * KINDS + kind] - highest)
                total += likely[kind]
            }
            for ((thing, kinds) in Kinds) covers.getValue(thing).values[place] = kinds.sumOf { likely[it].toDouble() }.toFloat() / total
        }
        return covers.filterValues { cover -> cover.values.count { it > 0.5f } >= WORTH_IT * cover.values.size }
    }
}

/**
 * One person in a photo.
 *
 * @property all where the person is, with everything they wear
 * @property parts where each part of them is
 * @property face null for someone who looks away
 */
class Person(val all: Cover, val parts: Map<BodyPart, Cover>, val face: Face?) {
    /** How much of the photo the person takes up, 0 to 1. */
    val size: Float by lazy { all.values.average().toFloat() }

    /** The same person with [more] places that are theirs too. What is not skin or hair there is something they wear. */
    fun with(more: Cover): Person {
        val whole = all.with(more) { a, b -> maxOf(a, b) }
        val clothes = Cover(all.width, all.height, FloatArray(all.values.size) { i ->
            val rest = whole.values[i] - Bare.sumOf { parts.getValue(it).values[i].toDouble() }.toFloat()
            maxOf(parts.getValue(BodyPart.CLOTHES).values[i], rest).coerceIn(0f, 1f)
        })
        return Person(whole, parts + (BodyPart.CLOTHES to clothes), face)
    }

    private companion object {
        val Bare = listOf(BodyPart.FACE, BodyPart.SKIN, BodyPart.HAIR)
    }

    /** The middle of the person from left to right, 0 to 1. */
    val x: Float by lazy {
        face?.let { (it.left + it.right) / 2 } ?: run {
            var sum = 0f
            var total = 0f
            all.values.forEachIndexed { i, value ->
                sum += value * (i % all.width + 0.5f) / all.width
                total += value
            }
            if (total == 0f) 0.5f else sum / total
        }
    }
}

/** Tells people apart in the answer of the model that knows the parts of a body. */
object PeopleReader {
    /** What each of the model's numbers is about: background, hair, body, face, clothes, other things. */
    const val KINDS = 6
    private val Parts = mapOf(BodyPart.HAIR to 1, BodyPart.SKIN to 2, BodyPart.FACE to 3, BodyPart.CLOTHES to 4)
    const val MOST = 8

    /** How likely each kind is at each place, [KINDS] numbers for each. */
    fun likelihoods(scores: FloatArray): FloatArray {
        val result = FloatArray(scores.size)
        for (at in scores.indices step KINDS) {
            var highest = Float.NEGATIVE_INFINITY
            for (kind in 0 until KINDS) highest = maxOf(highest, scores[at + kind])
            var total = 0f
            for (kind in 0 until KINDS) {
                result[at + kind] = exp(scores[at + kind] - highest)
                total += result[at + kind]
            }
            for (kind in 0 until KINDS) result[at + kind] /= total
        }
        return result
    }

    /**
     * People from left to right.
     *
     * @param kinds one cover for each of the [KINDS], all of the same size
     * @param faces what the face model found
     * @param depth how near everything is, which keeps apart people who stand in front of each other
     */
    fun read(kinds: List<Cover>, faces: List<Face>, depth: Cover?): List<Person> {
        val width = kinds[0].width
        val height = kinds[0].height
        val body = Cover(width, height, FloatArray(width * height) { i -> 1 - kinds[0].values[i] })
        val patches = patches(body)
        /** Only skin and hair, which rocks and birds do not have. */
        val bare = Cover(width, height, FloatArray(width * height) { i -> kinds[1].values[i] + kinds[2].values[i] + kinds[3].values[i] })
        val known = faces.filter { bare.within(it) > 0.6f }.sortedByDescending { it.area }.take(MOST)
        val nearness = depth?.resized(width, height)
        val levels = known.map { face -> nearness?.at((face.left + face.right) / 2, (face.top + face.bottom) / 2) }

        /** The place of the face that the pixel belongs to, or -1 for a body without one. */
        val owners = IntArray(width * height) { -1 }
        val facesIn = known.indices.groupBy { patches.at(known[it]) }
        for (i in owners.indices) {
            val patch = patches.numbers[i]
            if (patch == 0) continue
            val candidates = facesIn[patch] ?: continue
            owners[i] = if (candidates.size == 1) candidates[0] else candidates.minBy { candidate ->
                val face = known[candidate]
                val size = maxOf(face.right - face.left, 1e-3f)
                val across = ((i % width + 0.5f) / width - (face.left + face.right) / 2) / size
                val down = ((i / width + 0.5f) / height - (face.top + face.bottom) / 2) / size
                // Bodies hang down from their faces, so sideways counts for more.
                val apart = levels[candidate]?.let { abs(it - nearness!!.values[i]) } ?: 0f
                abs(across) + (if (down < 0) 1.5f else 0.15f) * abs(down) + 8 * apart
            }
        }

        val largest = patches.sizes.maxOrNull() ?: 0
        val withoutFace = patches.sizes.indices.filter { patch ->
            patch > 0 && patch !in facesIn && patches.sizes[patch] > maxOf(width * height / 250, largest / 20) &&
                looksHuman(patches, patch, kinds)
        }.sortedByDescending { patches.sizes[it] }.take(MOST - known.size)

        fun person(face: Face?, isTheirs: (Int) -> Boolean): Person {
            fun only(cover: Cover) = Cover(width, height, FloatArray(width * height) { if (isTheirs(it)) cover.values[it] else 0f })
            return Person(only(body), Parts.mapValues { (_, kind) -> only(kinds[kind]) }, face)
        }
        val people = known.indices.map { number -> person(known[number]) { owners[it] == number } } +
            withoutFace.map { patch -> person(null) { patches.numbers[it] == patch } }
        return people.sortedBy { it.x }
    }

    /** The average inside of a face. */
    private fun Cover.within(face: Face): Float {
        var sum = 0f
        for (row in 1..5) for (column in 1..5) {
            sum += at(face.left + (face.right - face.left) * column / 6, face.top + (face.bottom - face.top) * row / 6)
        }
        return sum / 25
    }

    /** Whether some of a patch is surely skin or a face. Clothes alone can be anything. */
    private fun looksHuman(patches: Patches, patch: Int, kinds: List<Cover>): Boolean {
        var skin = 0
        var face = 0
        for (i in patches.numbers.indices) {
            if (patches.numbers[i] != patch) continue
            if (kinds[2].values[i] + kinds[3].values[i] > 0.6f) skin++
            if (kinds[3].values[i] > 0.7f) face++
        }
        return skin > patches.sizes[patch] / 50 || face > patches.sizes[patch] / 200
    }

    private class Patches(val width: Int, val height: Int, val numbers: IntArray, val sizes: List<Int>) {
        /** The patch around the middle of a face. */
        fun at(face: Face): Int {
            val x = ((face.left + face.right) / 2 * width).toInt().coerceIn(0, width - 1)
            val y = ((face.top + face.bottom) / 2 * height).toInt().coerceIn(0, height - 1)
            return numbers[y * width + x]
        }
    }

    /** Numbers the places that hang together, starting at 1. */
    private fun patches(body: Cover): Patches {
        val width = body.width
        val height = body.height
        val numbers = IntArray(width * height)
        val sizes = mutableListOf(0)
        val waiting = IntArray(width * height)
        // A little beyond the certain places, so that the soft rim belongs to someone too.
        fun isIn(at: Int) = body.values[at] > 0.25f
        for (start in numbers.indices) {
            if (numbers[start] != 0 || !isIn(start)) continue
            val number = sizes.size
            var count = 0
            var next = 0
            waiting[count++] = start
            numbers[start] = number
            while (next < count) {
                val at = waiting[next++]
                val x = at % width
                val y = at / width
                fun visit(other: Int) {
                    if (numbers[other] == 0 && isIn(other)) {
                        numbers[other] = number
                        waiting[count++] = other
                    }
                }
                if (x > 0) visit(at - 1)
                if (x < width - 1) visit(at + 1)
                if (y > 0) visit(at - width)
                if (y < height - 1) visit(at + width)
            }
            sizes += count
        }
        return Patches(width, height, numbers, sizes)
    }
}
