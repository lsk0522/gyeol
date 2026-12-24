package io.github.lsk0522.gyeol.core.edit

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * How much noise there is, as the usual distance of a value from 0 to 1 from what it should be.
 *
 * Goes by the most even places of [parts], where nothing but noise can make a difference.
 */
fun noiseIn(parts: List<Picture>): Float {
    val found = ArrayList<Float>()
    for (part in parts) {
        for (top in 0..part.height - BLOCK step BLOCK) for (left in 0..part.width - BLOCK step BLOCK) {
            unevenness(part, left, top)?.let(found::add)
        }
    }
    if (found.size < 4) return 0f
    found.sort()
    // The most even of many samples are a little too even.
    return found[found.size / 8] * 1.15f
}

/** What is left of the differences in a small square once a slope is taken out, or null where the light has run out. */
private fun unevenness(picture: Picture, left: Int, top: Int): Float? {
    var sum = 0f
    var brightness = 0f
    for (shift in intArrayOf(16, 8, 0)) {
        var total = 0f
        var across = 0f
        var down = 0f
        var squares = 0f
        for (y in 0 until BLOCK) for (x in 0 until BLOCK) {
            val value = (picture.pixels[(top + y) * picture.width + left + x] shr shift and 0xFF) / 255f
            total += value
            across += value * (x - HALF)
            down += value * (y - HALF)
            squares += value * value
        }
        val mean = total / COUNT
        brightness += mean / 3
        // SLOPE is the sum of the squared distances from the middle.
        sum += (squares - total * mean - across * across / SLOPE - down * down / SLOPE).coerceAtLeast(0f) / (COUNT - 3)
    }
    // Black and white hide noise.
    if (brightness < 0.04f || brightness > 0.96f) return null
    return sqrt(sum / 3)
}

private const val BLOCK = 8
private const val COUNT = BLOCK * BLOCK
private const val HALF = (BLOCK - 1) / 2f
private const val SLOPE = BLOCK * BLOCK * (BLOCK * BLOCK - 1) / 12f

/**
 * How far edges are smeared, in pixels, or null when there are none.
 *
 * Blurring once more changes a sharp edge much and a soft one little (Zhuo and Sim, "Defocus map estimation from a
 * single image").
 */
fun blurIn(parts: List<Picture>): Float? {
    val found = ArrayList<Pair<Float, Float>>()
    for (part in parts) {
        val light = FloatArray(part.pixels.size) {
            val pixel = part.pixels[it]
            (RED_WEIGHT * (pixel shr 16 and 0xFF) + GREEN_WEIGHT * (pixel shr 8 and 0xFF) + BLUE_WEIGHT * (pixel and 0xFF)) / 255
        }
        val again = blurredOnce(light, part.width, part.height)
        for (y in 3 until part.height - 3) for (x in 3 until part.width - 3) {
            val at = y * part.width + x
            fun steep(values: FloatArray): Float {
                val across = values[at + 1] - values[at - 1]
                val down = values[at + part.width] - values[at - part.width]
                return sqrt(across * across + down * down) / 2
            }
            val here = steep(light)
            if (here < 0.02f) continue
            // Only the middle of an edge says something: it is steeper there than on both sides.
            val isAcross = abs(light[at + 1] - light[at - 1]) > abs(light[at + part.width] - light[at - part.width])
            val step = if (isAcross) 1 else part.width
            fun slope(place: Int) = abs(light[place + step] - light[place - step])
            if (slope(at) < slope(at - step) || slope(at) < slope(at + step)) continue
            found += here to here / steep(again).coerceAtLeast(1e-4f)
        }
    }
    if (found.size < 40) return null
    // Faint edges are mostly texture or noise.
    val strong = found.sortedByDescending { it.first }.take(maxOf(40, found.size / 5)).map { it.second }.sorted()
    val ratio = strong[strong.size * 7 / 10]
    return if (ratio <= 1.02f) 5f else (1 / sqrt(ratio * ratio - 1)).coerceAtMost(5f)
}

/** By one pixel. */
private fun blurredOnce(values: FloatArray, width: Int, height: Int): FloatArray {
    val weights = floatArrayOf(0.0044f, 0.054f, 0.242f, 0.3991f, 0.242f, 0.054f, 0.0044f)
    fun along(from: FloatArray, step: Int, place: (Int) -> Int, size: Int) = FloatArray(from.size) { at ->
        var sum = 0f
        for (i in -3..3) sum += weights[i + 3] * from[at + (((place(at) + i).coerceIn(0, size - 1)) - place(at)) * step]
        sum
    }
    return along(along(values, 1, { it % width }, width), width, { it / width }, height)
}
