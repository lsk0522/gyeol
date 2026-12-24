package io.github.lsk0522.gyeol.core.edit

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** The larger side that [dust] looks at best. */
const val DUST_EDGE = 1600

private const val MOST_DUST = 60
private const val WAYS = 12

/**
 * Finds the soft dark spots that dust on the sensor leaves.
 *
 * They only show on plain areas such as the sky, so everything on a pattern or at an edge is left alone.
 *
 * @param strength 0 to 1. The higher it is, the fainter the spots that count.
 */
fun Picture.dust(strength: Float): List<Stroke> {
    val level = Cover(width, height, FloatArray(pixels.size) { i ->
        val pixel = pixels[i]
        (0.3f * (pixel shr 16 and 0xFF) + 0.59f * (pixel shr 8 and 0xFF) + 0.11f * (pixel and 0xFF)) / 255f
    })
    // Only the grain is taken out.
    val fine = level.blurred(1f)
    val limit = 0.06f - 0.05f * strength
    val scale = maxOf(width, height) / DUST_EDGE.toFloat()
    val spots = mutableListOf<Triple<Int, Int, Float>>()
    for (size in listOf(17f, 11f, 7f, 4.5f, 3f)) {
        val radius = maxOf(1.5f, size * scale)
        val near = level.blurred(maxOf(1f, radius * 0.5f))
        val depth = near.with(level.blurred(radius * 2f)) { inner, outer -> outer - inner }
        val highest = depth.grown(radius.roundToInt())
        val reach = (radius * 3).roundToInt() + 1
        for (y in reach until height - reach) for (x in reach until width - reach) {
            val i = y * width + x
            if (depth.values[i] < limit * 0.5f || depth.values[i] < highest.values[i]) continue
            if (spots.any { (otherX, otherY, other) -> squared(otherX - x) + squared(otherY - y) < squared(other * 2 + radius) }) continue
            if (near.isDust(x, y, radius, limit) && fine.isSoft(x, y, radius, depth.values[i])) spots += Triple(x, y, radius)
        }
    }
    val longest = maxOf(width, height)
    return spots.take(MOST_DUST).map { (x, y, radius) ->
        Stroke(
            listOf(Point.at((x + 0.5f) / width, (y + 0.5f) / height)),
            (radius * 1.9f / longest * SIZE_STEPS).roundToInt().coerceAtLeast(3), feather = 40,
        )
    }
}

/**
 * Whether it gets lighter by the same amount all around, and then stays as it is.
 *
 * Opposite places are taken together, so that a sky that gets darker to one side is as good as an even one.
 */
private fun Cover.isDust(x: Int, y: Int, radius: Float, limit: Float): Boolean {
    val middle = values[y * width + x]
    fun pairs(away: Float) = FloatArray(WAYS) { way ->
        val angle = way * PI.toFloat() / WAYS
        val across = (cos(angle) * away).roundToInt()
        val down = (sin(angle) * away).roundToInt()
        (values[(y + down) * width + x + across] + values[(y - down) * width + x - across]) / 2 - middle
    }
    val close = pairs(radius * 2f)
    val far = pairs(radius * 3f)
    val depth = far.average().toFloat()
    // Black things are not dust, which only takes a part of the light.
    if (depth < limit || depth > 0.3f * (middle + depth)) return false
    fun spread(all: FloatArray) = sqrt(all.sumOf { squared(it - depth).toDouble() } / all.size).toFloat()
    return close.all { it > depth * 0.6f } && spread(far) < depth * 0.22f && spread(close) < depth * 0.35f
}

/** Whether nothing in the middle is much darker than all of it, as small dark things such as birds are. */
private fun Cover.isSoft(x: Int, y: Int, radius: Float, depth: Float): Boolean {
    val reach = radius.roundToInt()
    var darkest = 1f
    for (row in y - reach..y + reach) for (column in x - reach..x + reach) darkest = minOf(darkest, values[row * width + column])
    var around = 0f
    repeat(WAYS * 2) {
        val angle = it * PI.toFloat() / WAYS
        around += values[(y + (sin(angle) * radius * 3).roundToInt()) * width + x + (cos(angle) * radius * 3).roundToInt()] / (WAYS * 2)
    }
    return around - darkest < 3 * depth + 0.03f
}

private fun squared(value: Int) = value.toFloat() * value
private fun squared(value: Float) = value * value
