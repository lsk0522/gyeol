package io.github.lsk0522.gyeol.core.edit

import io.github.lsk0522.gyeol.core.auto.Face
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Turns, scales and moves: from a place in one picture to the same place of the face in another one, in pixels. */
class FaceWay(private val along: Float, private val across: Float, private val x: Float, private val y: Float) {
    fun x(x: Float, y: Float) = along * x - across * y + this.x
    fun y(x: Float, y: Float) = across * x + along * y + this.y
    fun moved(right: Float, down: Float) = FaceWay(along, across, x + right, y + down)

    companion object {
        /** The best fit between places that belong together. */
        fun between(from: List<Pair<Float, Float>>, to: List<Pair<Float, Float>>): FaceWay {
            val fromX = from.map { it.first }.average().toFloat()
            val fromY = from.map { it.second }.average().toFloat()
            val toX = to.map { it.first }.average().toFloat()
            val toY = to.map { it.second }.average().toFloat()
            var dot = 0f
            var cross = 0f
            var size = 0f
            for (i in from.indices) {
                val ax = from[i].first - fromX
                val ay = from[i].second - fromY
                val bx = to[i].first - toX
                val by = to[i].second - toY
                dot += ax * bx + ay * by
                cross += ax * by - ay * bx
                size += ax * ax + ay * ay
            }
            val along = dot / size.coerceAtLeast(1e-6f)
            val across = cross / size.coerceAtLeast(1e-6f)
            return FaceWay(along, across, toX - along * fromX + across * fromY, toY - across * fromX - along * fromY)
        }
    }
}

/** Of [others], the face that is most likely the same person as [face], in photos taken right after each other. */
fun sameFace(face: Face, others: List<Face>): Face? {
    val size = face.right - face.left
    return others.filter { it.marks != null }.minByOrNull { it.awayFrom(face) }?.takeIf {
        // People move a little between two photos, but do not jump.
        it.awayFrom(face) < size * 1.2f && (it.right - it.left) / size in 0.6f..1.6f
    }
}

private fun Face.awayFrom(other: Face) =
    hypot((left + right - other.left - other.right) / 2, (top + bottom - other.top - other.bottom) / 2)

/**
 * Takes the eyes of one face from another photo of the same person.
 *
 * @param mine the face in this photo, which must have marks like [theirs] in [other]
 * @return the part that changed and where it goes, or null when the faces cannot be laid over each other
 */
fun Pixels.withEyesFrom(other: Picture, mine: Face, theirs: Face): Pair<Picture, PixelBox>? {
    val here = mine.marks ?: return null
    val there = theirs.marks ?: return null
    fun Pair<Float, Float>.inPixels(width: Int, height: Int) = first * width to second * height
    val goal = listOf(here.eye, here.otherEye, here.nose, here.mouth).map { it.inPixels(width, height) }
    val source = listOf(there.eye, there.otherEye, there.nose, there.mouth).map { it.inPixels(other.width, other.height) }
    val (one, two) = goal
    val apart = hypot(two.first - one.first, two.second - one.second)
    if (apart < 6) return null
    val middleX = (one.first + two.first) / 2
    val middleY = (one.second + two.second) / 2
    // Along the line between the eyes, which may be tilted.
    val alongX = (two.first - one.first) / apart
    val alongY = (two.second - one.second) / apart
    val reach = apart * 1.45f
    val box = PixelBox((middleX - reach).toInt(), (middleY - reach).toInt(), (2 * reach).toInt(), (2 * reach).toInt()).inside(width, height)
    val now = read(box.left, box.top, box.width, box.height)
    val cover = Cover(box.width, box.height, FloatArray(box.width * box.height) { i ->
        val dx = box.left + i % box.width + 0.5f - middleX
        val dy = box.top + i / box.width + 0.5f - middleY
        val along = (dx * alongX + dy * alongY) / (apart * 1.02f)
        val across = (dy * alongX - dx * alongY) / (apart * 0.5f)
        1 - smooth(0.62f, 1f, sqrt(sqrt(along * along * along * along + across * across * across * across)))
    })
    val way = now.settled(other, FaceWay.between(goal, source), box, cover, apart)
    val eyes = IntArray(now.pixels.size) { i ->
        val x = box.left + i % box.width + 0.5f
        val y = box.top + i / box.width + 0.5f
        other.between(way.x(x, y) - 0.5f, way.y(x, y) - 0.5f)
    }
    return now.withPlaced(Picture(box.width, box.height, eyes), cover) to box
}

/** Moves [way] a little until the skin around the eyes fits best. */
private fun Picture.settled(other: Picture, way: FaceWay, box: PixelBox, cover: Cover, apart: Float): FaceWay {
    val step = maxOf(1, (apart / 24).roundToInt())
    val places = (0 until height step step).flatMap { y -> (0 until width step step).map { x -> x to y } }
        .filter { (x, y) -> cover.values[y * width + x] in 0.02f..0.75f }
    fun Int.level() = 0.3f * (this shr 16 and 0xFF) + 0.59f * (this shr 8 and 0xFF) + 0.11f * (this and 0xFF)
    fun misfit(try_: FaceWay): Float {
        var sum = 0f
        val differences = FloatArray(places.size) { i ->
            val (x, y) = places[i]
            val atX = box.left + x + 0.5f
            val atY = box.top + y + 0.5f
            pixels[y * width + x].level() - other.between(try_.x(atX, atY) - 0.5f, try_.y(atX, atY) - 0.5f).level()
        }
        // The light may differ between the photos, so only how it differs from place to place counts.
        val mean = differences.average().toFloat()
        for (difference in differences) sum += minOf(abs(difference - mean), 40f)
        return sum
    }
    var best = way
    var lowest = if (places.isEmpty()) return way else misfit(way)
    var stride = apart * 0.06f
    repeat(4) {
        val from = best
        for (down in -2..2) for (right in -2..2) {
            val next = from.moved(right * stride, down * stride)
            // Far away needs a clearly better fit.
            val misfit = misfit(next) * (1 + 0.004f * (abs(right) + abs(down)))
            if (misfit < lowest) {
                lowest = misfit
                best = next
            }
        }
        stride /= 2.5f
    }
    return best
}

/** Between the four pixels around a place. Beyond the rim, the last ones go on. */
private fun Picture.between(x: Float, y: Float): Int {
    val left = kotlin.math.floor(x).toInt()
    val top = kotlin.math.floor(y).toInt()
    val across = x - left
    val down = y - top
    fun pixel(column: Int, row: Int) = pixels[row.coerceIn(0, height - 1) * width + column.coerceIn(0, width - 1)]
    val a = pixel(left, top)
    val b = pixel(left + 1, top)
    val c = pixel(left, top + 1)
    val d = pixel(left + 1, top + 1)
    var result = 0xFF shl 24
    for (bits in intArrayOf(16, 8, 0)) {
        fun Int.part() = (this shr bits and 0xFF).toFloat()
        val upper = a.part() + (b.part() - a.part()) * across
        val lower = c.part() + (d.part() - c.part()) * across
        result = result or ((upper + (lower - upper) * down + 0.5f).toInt() shl bits)
    }
    return result
}

/** This picture with [other] put in where [cover] says so, in the colours of what is around there. */
private fun Picture.withPlaced(other: Picture, cover: Cover): Picture {
    val shift = differences(other, cover)
    val result = IntArray(pixels.size) { i ->
        val part = cover.values[i]
        if (part <= 0f) return@IntArray pixels[i]
        var pixel = pixels[i] and (0xFF shl 24)
        for (channel in 0..2) {
            val bits = 16 - 8 * channel
            val mine = pixels[i] shr bits and 0xFF
            val theirs = (other.pixels[i] shr bits and 0xFF) + shift[channel].values[i]
            pixel = pixel or ((mine + (theirs - mine) * part + 0.5f).toInt().coerceIn(0, 255) shl bits)
        }
        pixel
    }
    return Picture(width, height, result)
}

/**
 * How much this differs from [other] around the paint, carried on smoothly into the painted places.
 *
 * Added to [other], it keeps its texture but gets the colours of this one (as in Perez, Gangnet and Blake, "Poisson
 * Image Editing").
 */
private fun Picture.differences(other: Picture, cover: Cover): List<Cover> {
    val shrink = minOf(1f, HEALING_EDGE / maxOf(width, height))
    val smallWidth = (width * shrink).roundToInt().coerceAtLeast(1)
    val smallHeight = (height * shrink).roundToInt().coerceAtLeast(1)
    val known = cover.map { if (it < 0.02f) 1f else 0f }
    val weights = known.resized(smallWidth, smallHeight)
    return (0..2).map { channel ->
        val bits = 16 - 8 * channel
        val apart = Cover(width, height, FloatArray(pixels.size) {
            known.values[it] * ((pixels[it] shr bits and 0xFF) - (other.pixels[it] shr bits and 0xFF))
        })
        carriedOn(apart.resized(smallWidth, smallHeight), weights).resized(width, height)
    }
}
