package io.github.lsk0522.gyeol.core.edit

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/** How much each place of a small copy of a photo belongs to something, 0 to 1, row by row. */
class Cover(val width: Int, val height: Int, val values: FloatArray = FloatArray(width * height)) {
    init {
        require(values.size == width * height) { "$width x $height does not hold ${values.size} values" }
    }

    inline fun map(change: (Float) -> Float) = Cover(width, height, FloatArray(values.size) { change(values[it]) })

    inline fun with(other: Cover, together: (Float, Float) -> Float): Cover {
        require(width == other.width && height == other.height) { "Covers of different sizes" }
        return Cover(width, height, FloatArray(values.size) { together(values[it], other.values[it]) })
    }

    /** The value at a place, 0 to 1 each way, between the four nearest ones. */
    fun at(x: Float, y: Float): Float {
        val column = (x * width - 0.5f).coerceIn(0f, width - 1f)
        val row = (y * height - 0.5f).coerceIn(0f, height - 1f)
        val left = column.toInt()
        val top = row.toInt()
        val right = minOf(left + 1, width - 1)
        val bottom = minOf(top + 1, height - 1)
        val across = column - left
        val upper = values[top * width + left] * (1 - across) + values[top * width + right] * across
        val lower = values[bottom * width + left] * (1 - across) + values[bottom * width + right] * across
        return upper + (lower - upper) * (row - top)
    }

    /** The same places on a grid of another size. Every value is the average of what it covers. */
    fun resized(width: Int, height: Int): Cover {
        if (width == this.width && height == this.height) return this
        val across = resized(values, this.width, this.height, width, rows = true)
        return Cover(width, height, resized(across, width, this.height, height, rows = false))
    }

    /** Close to a Gaussian blur of this many places. */
    fun blurred(sigma: Float): Cover {
        // Three averages over squares have the spread of a bell curve.
        val radius = sigma.roundToInt()
        if (radius < 1) return this
        var now = values
        repeat(3) { now = averages(now, width, height, radius) }
        return Cover(width, height, now)
    }

    /** Grows every bright place by [radius], or shrinks it when that is below 0. */
    fun grown(radius: Int): Cover {
        if (radius == 0) return this
        val sign = if (radius > 0) 1f else -1f
        val reach = abs(radius)
        val rows = FloatArray(values.size)
        for (y in 0 until height) highest(values, rows, y * width, 1, width, reach, sign)
        val result = FloatArray(values.size)
        for (x in 0 until width) highest(rows, result, x, width, height, reach, sign)
        return Cover(width, height, result)
    }

    /** Only what hangs together with [start]. */
    fun reachedFrom(start: Cover): Cover {
        val reached = BooleanArray(values.size)
        val waiting = IntArray(values.size)
        var count = 0
        var next = 0
        fun visit(at: Int) {
            if (reached[at] || values[at] <= 0.05f) return
            reached[at] = true
            waiting[count++] = at
        }
        for (at in values.indices) if (start.values[at] > 0.5f) visit(at)
        while (next < count) {
            val at = waiting[next++]
            val x = at % width
            if (x > 0) visit(at - 1)
            if (x < width - 1) visit(at + 1)
            if (at >= width) visit(at - width)
            if (at + width < values.size) visit(at + width)
        }
        return Cover(width, height, FloatArray(values.size) { if (reached[it]) values[it] else 0f })
    }

    companion object {
        private fun resized(from: FloatArray, width: Int, height: Int, wanted: Int, rows: Boolean): FloatArray {
            val length = if (rows) width else height
            if (wanted == length) return from
            val lines = if (rows) height else width
            val to = FloatArray(lines * wanted)
            val ratio = length.toFloat() / wanted
            // Wide enough to take in everything when it gets smaller, and never less than two neighbours.
            val reach = maxOf(ratio, 1f)
            for (place in 0 until wanted) {
                val middle = (place + 0.5f) * ratio - 0.5f
                val first = ceil(middle - reach).toInt()
                val last = floor(middle + reach).toInt()
                val weights = FloatArray(last - first + 1) { (1 - abs(first + it - middle) / reach).coerceAtLeast(0f) }
                val total = weights.sum()
                for (i in weights.indices) {
                    val weight = weights[i] / total
                    if (weight == 0f) continue
                    val at = (first + i).coerceIn(0, length - 1)
                    if (rows) {
                        for (line in 0 until lines) to[line * wanted + place] += weight * from[line * width + at]
                    } else {
                        for (line in 0 until lines) to[place * width + line] += weight * from[at * width + line]
                    }
                }
            }
            return to
        }

        /** The largest value within [reach] on one line, or the smallest when [sign] is -1 (van Herk and Gil and Werman). */
        private fun highest(from: FloatArray, to: FloatArray, start: Int, step: Int, length: Int, reach: Int, sign: Float) {
            val window = 2 * reach + 1
            val padded = length + 2 * reach
            fun value(i: Int) = sign * from[start + (i - reach).coerceIn(0, length - 1) * step]
            val forward = FloatArray(padded)
            val backward = FloatArray(padded)
            for (i in 0 until padded) forward[i] = if (i % window == 0) value(i) else maxOf(forward[i - 1], value(i))
            for (i in padded - 1 downTo 0) {
                backward[i] = if (i == padded - 1 || (i + 1) % window == 0) value(i) else maxOf(backward[i + 1], value(i))
            }
            for (i in 0 until length) to[start + i * step] = sign * maxOf(backward[i], forward[i + 2 * reach])
        }
    }
}

/** The average over a square around each place, in the same time whatever its size. */
internal fun averages(values: FloatArray, width: Int, height: Int, radius: Int): FloatArray {
    val rows = FloatArray(values.size)
    for (y in 0 until height) {
        val start = y * width
        var sum = 0.0
        for (i in 0..minOf(radius, width - 1)) sum += values[start + i]
        for (i in 0 until width) {
            val count = minOf(i + radius, width - 1) - maxOf(i - radius, 0) + 1
            rows[start + i] = (sum / count).toFloat()
            if (i + radius + 1 < width) sum += values[start + i + radius + 1]
            if (i - radius >= 0) sum -= values[start + i - radius]
        }
    }
    val result = FloatArray(values.size)
    // Whole rows at a time, because jumping down columns is slow.
    val sums = DoubleArray(width)
    fun add(y: Int, sign: Int) {
        for (x in 0 until width) sums[x] += (sign * rows[y * width + x]).toDouble()
    }
    for (y in 0..minOf(radius, height - 1)) add(y, 1)
    for (y in 0 until height) {
        val count = minOf(y + radius, height - 1) - maxOf(y - radius, 0) + 1
        for (x in 0 until width) result[y * width + x] = (sums[x] / count).toFloat()
        if (y + radius + 1 < height) add(y + radius + 1, 1)
        if (y - radius >= 0) add(y - radius, -1)
    }
    return result
}

/**
 * Describes a cover by colour: `red * a + green * b + blue * c + d`, with four numbers for each place.
 *
 * Read with the pixels of the full photo, the cover follows its edges exactly although it was worked out on a small
 * copy (He, Sun and Tang, "Guided Image Filtering").
 *
 * @param radius how far around each place the colours are compared
 * @param flat how much variation still counts as flat, squared
 */
fun Picture.edgeLines(cover: Cover, radius: Int, flat: Float): FloatArray {
    require(cover.width == width && cover.height == height) { "The cover is for another picture" }
    val lines = FloatArray(width * height * 4)
    // For each column: red, green, blue, their six products, the cover, and its products with the colours.
    val columns = DoubleArray(width * SUMS)
    val row = DoubleArray(SUMS)
    fun add(y: Int, sign: Double) {
        var at = 0
        for (x in 0 until width) {
            val pixel = pixels[y * width + x]
            val r = (pixel shr 16 and 0xFF) / 255.0
            val g = (pixel shr 8 and 0xFF) / 255.0
            val b = (pixel and 0xFF) / 255.0
            val p = cover.values[y * width + x] * sign
            columns[at] += r * sign
            columns[at + 1] += g * sign
            columns[at + 2] += b * sign
            columns[at + 3] += r * r * sign
            columns[at + 4] += r * g * sign
            columns[at + 5] += r * b * sign
            columns[at + 6] += g * g * sign
            columns[at + 7] += g * b * sign
            columns[at + 8] += b * b * sign
            columns[at + 9] += p
            columns[at + 10] += r * p
            columns[at + 11] += g * p
            columns[at + 12] += b * p
            at += SUMS
        }
    }
    for (y in 0..minOf(radius, height - 1)) add(y, 1.0)
    for (y in 0 until height) {
        row.fill(0.0)
        for (x in 0..minOf(radius, width - 1)) for (i in 0 until SUMS) row[i] += columns[x * SUMS + i]
        val rowsIn = minOf(y + radius, height - 1) - maxOf(y - radius, 0) + 1
        for (x in 0 until width) {
            val share = 1.0 / (rowsIn * (minOf(x + radius, width - 1) - maxOf(x - radius, 0) + 1))
            solve(row, share, flat, lines, (y * width + x) * 4)
            if (x + radius + 1 < width) for (i in 0 until SUMS) row[i] += columns[(x + radius + 1) * SUMS + i]
            if (x - radius >= 0) for (i in 0 until SUMS) row[i] -= columns[(x - radius) * SUMS + i]
        }
        if (y + radius + 1 < height) add(y + radius + 1, 1.0)
        if (y - radius >= 0) add(y - radius, -1.0)
    }
    return averagesOfFour(lines, width, height, radius)
}

private const val SUMS = 13

/** The best line through the colours of one place. */
private fun solve(sums: DoubleArray, share: Double, flat: Float, out: FloatArray, at: Int) {
    val r = sums[0] * share
    val g = sums[1] * share
    val b = sums[2] * share
    val p = sums[9] * share
    val rr = sums[3] * share - r * r + flat
    val rg = sums[4] * share - r * g
    val rb = sums[5] * share - r * b
    val gg = sums[6] * share - g * g + flat
    val gb = sums[7] * share - g * b
    val bb = sums[8] * share - b * b + flat
    val rp = sums[10] * share - r * p
    val gp = sums[11] * share - g * p
    val bp = sums[12] * share - b * p
    val c0 = gg * bb - gb * gb
    val c1 = rb * gb - rg * bb
    val c2 = rg * gb - rb * gg
    val whole = rr * c0 + rg * c1 + rb * c2
    val x = (c0 * rp + c1 * gp + c2 * bp) / whole
    val y = (c1 * rp + (rr * bb - rb * rb) * gp + (rg * rb - rr * gb) * bp) / whole
    val z = (c2 * rp + (rg * rb - rr * gb) * gp + (rr * gg - rg * rg) * bp) / whole
    out[at] = x.toFloat()
    out[at + 1] = y.toFloat()
    out[at + 2] = z.toFloat()
    out[at + 3] = (p - x * r - y * g - z * b).toFloat()
}

private fun averagesOfFour(values: FloatArray, width: Int, height: Int, radius: Int): FloatArray {
    val result = FloatArray(values.size)
    val length = width * 4
    val columns = DoubleArray(length)
    fun add(y: Int, sign: Int) {
        for (i in 0 until length) columns[i] += (sign * values[y * length + i]).toDouble()
    }
    for (y in 0..minOf(radius, height - 1)) add(y, 1)
    for (y in 0 until height) {
        val rowsIn = minOf(y + radius, height - 1) - maxOf(y - radius, 0) + 1
        for (channel in 0..3) {
            var sum = 0.0
            for (x in 0..minOf(radius, width - 1)) sum += columns[x * 4 + channel]
            for (x in 0 until width) {
                val count = rowsIn * (minOf(x + radius, width - 1) - maxOf(x - radius, 0) + 1)
                result[y * length + x * 4 + channel] = (sum / count).toFloat()
                if (x + radius + 1 < width) sum += columns[(x + radius + 1) * 4 + channel]
                if (x - radius >= 0) sum -= columns[(x - radius) * 4 + channel]
            }
        }
        if (y + radius + 1 < height) add(y + radius + 1, 1)
        if (y - radius >= 0) add(y - radius, -1)
    }
    return result
}

/** The cover once its edges lie on those of the picture. */
fun Picture.withEdges(cover: Cover, radius: Int, flat: Float): Cover {
    val lines = edgeLines(cover, radius, flat)
    return Cover(width, height, FloatArray(width * height) { i ->
        val pixel = pixels[i]
        (lines[i * 4] * (pixel shr 16 and 0xFF) / 255f + lines[i * 4 + 1] * (pixel shr 8 and 0xFF) / 255f +
            lines[i * 4 + 2] * (pixel and 0xFF) / 255f + lines[i * 4 + 3]).coerceIn(0f, 1f)
    })
}
