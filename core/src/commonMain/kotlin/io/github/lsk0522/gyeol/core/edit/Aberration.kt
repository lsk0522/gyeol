package io.github.lsk0522.gyeol.core.edit

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** How much larger red and blue are read than green, for each step of [Adjustment.ABERRATION_RED]. */
const val ABERRATION_STEP = 2e-5f

/**
 * Measures how far the lens has moved red and blue away from green, which grows towards the edges of a photo.
 *
 * @param read gives a part of the photo from its left, top, width and height in pixels
 * @return these edits with the correction switched on
 */
fun Edits.withoutAberration(width: Int, height: Int, read: (Int, Int, Int, Int) -> Picture): Edits {
    val size = minOf(PATCH, width / 4, height / 4)
    if (size < 24) return with(Adjustment.ABERRATION, 1)
    val red = ArrayList<Pair<Float, Float>>()
    val blue = ArrayList<Pair<Float, Float>>()
    for (row in 0..4) for (column in 0..4) {
        // Near the middle there is nothing to see.
        if (row in 1..3 && column in 1..3) continue
        val left = (width - size) * column / 4
        val top = (height - size) * row / 4
        val dx = left + size / 2 - width / 2f
        val dy = top + size / 2 - height / 2f
        val distance = hypot(dx, dy)
        val patch = read(left, top, size, size)
        val green = patch.channel(8)
        for ((shift, found) in listOf(16 to red, 0 to blue)) {
            val (apart, trust) = shiftBetween(green, patch.channel(shift), size, dx / distance, dy / distance)
            if (trust > 0) found += apart / distance to trust
        }
    }
    return with(
        Adjustment.ABERRATION to 1,
        Adjustment.ABERRATION_RED to (middleOf(red) / ABERRATION_STEP).roundToInt(),
        Adjustment.ABERRATION_BLUE to (middleOf(blue) / ABERRATION_STEP).roundToInt(),
    )
}

private const val PATCH = 160

private fun Picture.channel(shift: Int) = FloatArray(pixels.size) { (pixels[it] shr shift and 0xFF).toFloat() }

/** The value with as much trust above it as below. */
private fun middleOf(found: List<Pair<Float, Float>>): Float {
    if (found.size < 3) return 0f
    val half = found.sumOf { it.second.toDouble() } / 2
    var sum = 0.0
    return found.sortedBy { it.first }.first { (_, trust) ->
        sum += trust
        sum >= half
    }.first
}

/** How far [other] lies outwards of [green] in pixels, and how much that can be trusted. */
private fun shiftBetween(green: FloatArray, other: FloatArray, size: Int, ux: Float, uy: Float): Pair<Float, Float> {
    val rim = REACH + 3
    fun slope(of: FloatArray, x: Float, y: Float): Float = at(of, size, x + ux, y + uy) - at(of, size, x - ux, y - uy)
    val across = size - 2 * rim
    val still = FloatArray(across * across) { slope(green, (rim + it % across).toFloat(), (rim + it / across).toFloat()) }
    val energy = still.sumOf { (it * it).toDouble() }
    // An even patch, such as sky, shows no shift.
    if (energy / still.size < 9) return 0f to 0f
    val matches = FloatArray(REACH * STEPS * 2 + 1) { step ->
        val by = (step - REACH * STEPS) / STEPS.toFloat()
        var both = 0.0
        var own = 0.0
        for (i in still.indices) {
            val moved = slope(other, rim + i % across + ux * by, rim + i / across + uy * by)
            both += (moved * still[i]).toDouble()
            own += (moved * moved).toDouble()
        }
        if (own == 0.0) 0f else (both / sqrt(own * energy)).toFloat()
    }
    val best = matches.indices.maxBy { matches[it] }
    if (best == 0 || best == matches.lastIndex || matches[best] < 0.8f) return 0f to 0f
    // Between two steps, along the parabola through the best one and its neighbours.
    val bow = matches[best - 1] - 2 * matches[best] + matches[best + 1]
    val part = if (abs(bow) < 1e-9f) 0f else (matches[best - 1] - matches[best + 1]) / (2 * bow)
    return (best + part - REACH * STEPS) / STEPS to (matches[best] - 0.75f) * sqrt((energy / still.size).toFloat())
}

/** In pixels. */
private const val REACH = 4
private const val STEPS = 4

private fun at(of: FloatArray, size: Int, x: Float, y: Float): Float {
    val left = floor(x).toInt()
    val top = floor(y).toInt()
    val right = x - left
    val down = y - top
    val i = top * size + left
    return (of[i] * (1 - right) + of[i + 1] * right) * (1 - down) + (of[i + size] * (1 - right) + of[i + size + 1] * right) * down
}
