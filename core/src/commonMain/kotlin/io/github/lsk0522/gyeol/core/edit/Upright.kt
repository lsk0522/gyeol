package io.github.lsk0522.gyeol.core.edit

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/** What may be moved to set a leaning photo upright. */
enum class Upright { AUTO, LEVEL, VERTICAL, FULL }

/** A straight line between two places from 0 to 1. */
data class Segment(val x1: Float, val y1: Float, val x2: Float, val y2: Float)

/**
 * Sets walls and horizons straight, going by the straight lines in [picture], a small copy of the photo.
 *
 * The answer is nothing but values of the perspective sliders. Null when the photo has too few lines to go by.
 */
fun Edits.uprighted(mode: Upright, picture: Picture, photoWidth: Int, photoHeight: Int): Edits? {
    val (width, height) = crop.turnedSize(photoWidth, photoHeight)
    val lines = findLines(picture).map { seen(it, photoWidth, photoHeight) }.mapNotNull { it.asLine(width, height, 28.0) }
    val used = if (mode == Upright.VERTICAL) lines.filter { it.isUpright } else lines
    if (used.size < 3) return null
    val solved = solve(
        used, width, height, tilts = mode != Upright.LEVEL, swings = mode == Upright.AUTO || mode == Upright.FULL,
        surprise = 5.0,
        // A street that leads into the distance is not to be turned flat unless that is asked for.
        caution = if (mode == Upright.AUTO) 1e-5 else 1e-6,
    ) ?: return null
    // Taken all the way, tall buildings seem to lean backwards.
    val part = if (mode == Upright.AUTO) 0.85 else 1.0
    return with(solved.roll, solved.vertical * part, solved.horizontal * part, photoWidth, photoHeight)
}

/**
 * Sets the lines the user has drawn along walls and edges upright or level, whichever they are closer to.
 *
 * @param lines on the photo as [forGuides] shows it
 */
fun Edits.guided(lines: List<Segment>, photoWidth: Int, photoHeight: Int): Edits {
    val (width, height) = crop.turnedSize(photoWidth, photoHeight)
    val placement = forGuides().placement(photoWidth, photoHeight)
    val known = lines.mapNotNull { line ->
        val onPhoto = Segment(
            placement.x(line.x1, line.y1), placement.y(line.x1, line.y1),
            placement.x(line.x2, line.y2), placement.y(line.x2, line.y2),
        )
        seen(onPhoto, photoWidth, photoHeight).asLine(width, height, 45.0)
    }
    val solved = solve(
        known, width, height, tilts = known.count { it.isUpright } >= 2, swings = known.count { !it.isUpright } >= 2,
        surprise = 90.0, caution = 1e-8,
    ) ?: return this
    return with(solved.roll, solved.vertical, solved.horizontal, photoWidth, photoHeight)
}

/** The photo without its perspective, for drawing [guided] lines on. */
fun Edits.forGuides(): Edits = reset(
    listOf(Adjustment.WARP_VERTICAL, Adjustment.WARP_HORIZONTAL, Adjustment.WARP_ROTATE),
).with(crop.copy(angle = 0))

private fun Edits.with(roll: Double, vertical: Double, horizontal: Double, photoWidth: Int, photoHeight: Int): Edits =
    // The lines are straight as they are now, so turning the photo in the crop would tilt them again.
    with(crop.straightened(0, photoWidth, photoHeight)).with(
        Adjustment.WARP_ROTATE to roll.roundToInt(),
        Adjustment.WARP_VERTICAL to vertical.roundToInt(),
        Adjustment.WARP_HORIZONTAL to horizontal.roundToInt(),
    )

/** A line of the photo as it lies after the quarter turns, with the bending of the lens undone. */
private fun Edits.seen(line: Segment, photoWidth: Int, photoHeight: Int): Segment {
    val back = crop.turnsOnly(photoWidth, photoHeight).inverse()
    val lens = Placement(1f, 0f, 0f, 0f, 1f, 0f, bend = bend, aspect = photoWidth.toFloat() / photoHeight)
    fun place(x: Float, y: Float): Pair<Float, Float> {
        var u = x
        var v = y
        // Bending has no simple way back, but coming closer step by step works well.
        if (bend != 0f) repeat(8) {
            val du = x - lens.x(u, v)
            val dv = y - lens.y(u, v)
            u += du
            v += dv
        }
        return back.x(u.toDouble(), v.toDouble()).toFloat() to back.y(u.toDouble(), v.toDouble()).toFloat()
    }
    val (x1, y1) = place(line.x1, line.y1)
    val (x2, y2) = place(line.x2, line.y2)
    return Segment(x1, y1, x2, y2)
}

/** In pixels from the middle. */
private class Line(
    val x1: Double, val y1: Double, val x2: Double, val y2: Double, val isUpright: Boolean,
) {
    val length = hypot(x2 - x1, y2 - y1)
}

/** Null when it leans by more than [most] degrees, and so belongs to neither direction. */
private fun Segment.asLine(width: Int, height: Int, most: Double): Line? {
    val dx = (x2 - x1).toDouble() * width
    val dy = (y2 - y1).toDouble() * height
    if (dx == 0.0 && dy == 0.0) return null
    val isUpright = abs(dy) > abs(dx)
    val leaning = atan2(minOf(abs(dx), abs(dy)), maxOf(abs(dx), abs(dy))) * 180 / PI
    if (leaning > most) return null
    return Line(
        (x1 - 0.5) * width, (y1 - 0.5) * height, (x2 - 0.5) * width, (y2 - 0.5) * height, isUpright,
    )
}

private class Solved(val roll: Double, val vertical: Double, val horizontal: Double)

/**
 * Tries values, in ever smaller steps, until the lines are as straight as they get.
 *
 * @param surprise in degrees. A line much further off than this is taken for one that really leans, and counts little.
 * @param caution how much straighter the lines have to get to be worth another change
 */
private fun solve(
    lines: List<Line>, width: Int, height: Int, tilts: Boolean, swings: Boolean, surprise: Double, caution: Double,
): Solved? {
    val total = lines.sumOf { it.length }
    if (total == 0.0) return null
    fun cost(at: DoubleArray): Double {
        val back = tilt(at[0], at[1], at[2], width, height).inverse()
        var sum = 0.0
        for (line in lines) {
            if (back.depth(line.x1, line.y1) <= 0.0 || back.depth(line.x2, line.y2) <= 0.0) return Double.MAX_VALUE
            val dx = back.x(line.x2, line.y2) - back.x(line.x1, line.y1)
            val dy = back.y(line.x2, line.y2) - back.y(line.x1, line.y1)
            val off = if (line.isUpright) atan2(abs(dx), abs(dy)) else atan2(abs(dy), abs(dx))
            val degrees = (off * 180 / PI / surprise).let { it * it }
            sum += line.length * degrees / (1 + degrees)
        }
        return sum / total + caution * (at[0] * at[0] + at[1] * at[1] + at[2] * at[2])
    }
    val free = listOfNotNull(0, 1.takeIf { tilts }, 2.takeIf { swings })
    var best = DoubleArray(3)
    var lowest = cost(best)
    val first = lowest
    var step = 24.0
    while (step > 0.2) {
        var moved = false
        // Two values often have to move together: a photo that leans also seems to be seen from below.
        for (one in free) for (other in free) for (sign in doubleArrayOf(-1.0, 1.0)) for (with in doubleArrayOf(-1.0, 0.0, 1.0)) {
            if (one == other && with != 0.0) continue
            val next = best.copyOf()
            next[one] += sign * step
            if (one != other) next[other] += with * step
            if (next.any { abs(it) > 100 }) continue
            val found = cost(next)
            if (found < lowest) {
                lowest = found
                best = next
                moved = true
            }
        }
        if (!moved) step /= 2
    }
    return if (first == 0.0 || lowest < first) Solved(best[0], best[1], best[2]) else Solved(0.0, 0.0, 0.0)
}

/**
 * The straight edges of a picture, by joining neighbours whose brightness changes in the same direction
 * (after von Gioi and others, "LSD: a Line Segment Detector").
 */
fun findLines(source: Picture): List<Segment> {
    val shrink = minOf(1f, LINES_EDGE / maxOf(source.width, source.height))
    val picture = source.shrunk(
        (source.width * shrink).roundToInt().coerceAtLeast(8), (source.height * shrink).roundToInt().coerceAtLeast(8),
    )
    val width = picture.width
    val height = picture.height
    val grey = softened(
        FloatArray(width * height) { i ->
            val pixel = picture.pixels[i]
            RED_WEIGHT * (pixel shr 16 and 0xFF) + GREEN_WEIGHT * (pixel shr 8 and 0xFF) + BLUE_WEIGHT * (pixel and 0xFF)
        },
        width, height,
    )
    val strength = FloatArray(width * height)
    val direction = FloatArray(width * height)
    for (y in 0 until height - 1) for (x in 0 until width - 1) {
        val i = y * width + x
        val gx = (grey[i + 1] + grey[i + width + 1] - grey[i] - grey[i + width]) / 2
        val gy = (grey[i + width] + grey[i + width + 1] - grey[i] - grey[i + 1]) / 2
        strength[i] = hypot(gx, gy)
        direction[i] = atan2(gy, gx)
    }
    val used = BooleanArray(width * height) { strength[it] < FAINT }
    val shortest = maxOf(width, height) / 14f
    val found = ArrayList<Segment>()
    val region = IntArray(width * height)
    for (start in strength.indices.filter { !used[it] }.sortedByDescending { strength[it] }) {
        if (used[start]) continue
        var count = 1
        region[0] = start
        used[start] = true
        var sumX = cos(direction[start])
        var sumY = sin(direction[start])
        var at = 0
        while (at < count) {
            val middle = region[at++]
            val towards = atan2(sumY, sumX)
            for (dy in -1..1) for (dx in -1..1) {
                val x = middle % width + dx
                val y = middle / width + dy
                if (x !in 0 until width || y !in 0 until height) continue
                val next = y * width + x
                if (used[next]) continue
                val apart = abs(direction[next] - towards).let { minOf(it, 2 * PI.toFloat() - it) }
                if (apart > SAME_DIRECTION) continue
                used[next] = true
                region[count++] = next
                sumX += cos(direction[next])
                sumY += sin(direction[next])
            }
        }
        if (count >= shortest) lineThrough(region, count, strength, width, shortest)?.let {
            found += Segment(
                (it.x1 + 1) / width, (it.y1 + 1) / height, (it.x2 + 1) / width, (it.y2 + 1) / height,
            )
        }
    }
    return found
}

/** Blends neighbours, because slanted edges are stairs of pixels, and stairs have no direction. */
private fun softened(grey: FloatArray, width: Int, height: Int): FloatArray {
    fun blend(from: FloatArray, step: Int, isRim: (Int) -> Boolean) = FloatArray(from.size) {
        if (isRim(it)) from[it] else (from[it - step] + 2 * from[it] + from[it + step]) / 4
    }
    val sideways = blend(grey, 1) { it % width == 0 || it % width == width - 1 }
    return blend(sideways, width) { it < width || it >= width * (height - 1) }
}

/** The long axis of a region, or null when it is too short or not thin. */
private fun lineThrough(region: IntArray, count: Int, strength: FloatArray, width: Int, shortest: Float): Segment? {
    var total = 0.0
    var meanX = 0.0
    var meanY = 0.0
    for (i in 0 until count) {
        val weight = strength[region[i]].toDouble()
        total += weight
        meanX += weight * (region[i] % width)
        meanY += weight * (region[i] / width)
    }
    meanX /= total
    meanY /= total
    var xx = 0.0
    var xy = 0.0
    var yy = 0.0
    for (i in 0 until count) {
        val weight = strength[region[i]].toDouble()
        val dx = region[i] % width - meanX
        val dy = region[i] / width - meanY
        xx += weight * dx * dx
        xy += weight * dx * dy
        yy += weight * dy * dy
    }
    val angle = atan2(2 * xy, xx - yy) / 2
    val ux = cos(angle)
    val uy = sin(angle)
    var low = 0.0
    var high = 0.0
    var thick = 0.0
    for (i in 0 until count) {
        val dx = region[i] % width - meanX
        val dy = region[i] / width - meanY
        val along = dx * ux + dy * uy
        low = minOf(low, along)
        high = maxOf(high, along)
        thick = maxOf(thick, abs(dy * ux - dx * uy))
    }
    if (high - low < shortest || thick * 2 > maxOf(4.0, (high - low) / 10)) return null
    return Segment(
        (meanX + low * ux).toFloat(), (meanY + low * uy).toFloat(),
        (meanX + high * ux).toFloat(), (meanY + high * uy).toFloat(),
    )
}

private const val LINES_EDGE = 640f

/** Weaker changes, in levels of 255, are texture and noise. */
private const val FAINT = 7f

/** 22.5 degrees. */
private const val SAME_DIRECTION = 0.3927f
