package io.github.lsk0522.gyeol.core.edit

/**
 * What the surroundings of each place look like, measured once per photo on a small copy.
 *
 * A place is described by a straight line, `a * brightness + b`, that the renderer reads for each pixel of the full
 * photo. Such lines follow edges exactly even though the maps are small, so no bright rims appear around dark things
 * (He and Sun, "Fast Guided Filter").
 *
 * Both maps hold four numbers per pixel of [width] x [height]:
 * - [tones]: a and b of the wide surroundings for shadows and highlights, then of the nearer ones for clarity
 * - [details]: a and b of the closest surroundings for texture, then of how clear the air is, from 0 to 1
 *
 * @property haze the colour of the haze, as stored values
 */
class LocalMaps private constructor(
    val width: Int,
    val height: Int,
    val tones: FloatArray,
    val details: FloatArray,
    val haze: FloatArray,
) {
    companion object {
        /** How large the longer side of the small copy should be. */
        const val EDGE = 1024

        /** @param haze given only where pictures follow each other, whose haze must not change from one to the next */
        fun of(picture: Picture, haze: FloatArray = hazeColor(picture)): LocalMaps {
            val width = picture.width
            val height = picture.height
            val size = width * height
            val longest = maxOf(width, height)
            val box = Box(width, height)

            val brightness = FloatArray(size) { i -> brightnessOf(picture.pixels[i]) }
            val clear = clearness(picture, haze, box, radius = maxOf(1, longest / 128))

            val tones = FloatArray(size * 4)
            val details = FloatArray(size * 4)
            box.lines(brightness, brightness, longest / 16, 0.02f, tones, 0)
            box.lines(brightness, brightness, longest / 40, 0.01f, tones, 2)
            box.lines(brightness, brightness, maxOf(1, longest / 300), 0.01f, details, 0)
            box.lines(brightness, clear, longest / 24, 0.001f, details, 2)
            return LocalMaps(width, height, tones, details, haze)
        }

        private fun brightnessOf(pixel: Int): Float =
            (RED_WEIGHT * (pixel shr 16 and 0xFF) + GREEN_WEIGHT * (pixel shr 8 and 0xFF) + BLUE_WEIGHT * (pixel and 0xFF)) / 255f

        /** Haze is where even the darkest colour is bright (He, Sun and Tang, "dark channel prior"). */
        fun hazeColor(picture: Picture): FloatArray {
            val counts = IntArray(256)
            for (pixel in picture.pixels) counts[darkest(pixel)]++
            var level = 255
            var above = counts[255]
            while (level > 0 && above < picture.pixels.size / 200) above += counts[--level]
            val sums = LongArray(4)
            for (pixel in picture.pixels) {
                if (darkest(pixel) < level) continue
                sums[0] += (pixel shr 16 and 0xFF).toLong()
                sums[1] += (pixel shr 8 and 0xFF).toLong()
                sums[2] += (pixel and 0xFF).toLong()
                sums[3]++
            }
            // A dark photo has no haze to measure, and a floor keeps it from being pushed around.
            return FloatArray(3) { (sums[it] / 255f / sums[3]).coerceAtLeast(0.6f) }
        }

        private fun darkest(pixel: Int) = minOf(pixel shr 16 and 0xFF, pixel shr 8 and 0xFF, pixel and 0xFF)

        private fun clearness(picture: Picture, haze: FloatArray, box: Box, radius: Int): FloatArray {
            val dark = FloatArray(picture.pixels.size) { i ->
                val pixel = picture.pixels[i]
                minOf(
                    (pixel shr 16 and 0xFF) / 255f / haze[0],
                    (pixel shr 8 and 0xFF) / 255f / haze[1],
                    (pixel and 0xFF) / 255f / haze[2],
                )
            }
            val darkest = box.smallest(dark, radius)
            return FloatArray(darkest.size) { 1 - 0.95f * darkest[it].coerceAtMost(1f) }
        }
    }
}

/** Averages and minimums over squares, in the same time whatever their size. */
private class Box(private val width: Int, private val height: Int) {
    private val size = width * height

    /**
     * Fits [target] as a straight line of [guide] around each place, and writes the lines to [out] from [offset] on.
     *
     * @param flat how much variation still counts as flat, squared
     */
    fun lines(guide: FloatArray, target: FloatArray, radius: Int, flat: Float, out: FloatArray, offset: Int) {
        val sameThing = guide === target
        val guideMean = mean(guide, radius)
        val targetMean = if (sameThing) guideMean else mean(target, radius)
        val guideSquares = mean(FloatArray(size) { guide[it] * guide[it] }, radius)
        val products = if (sameThing) guideSquares else mean(FloatArray(size) { guide[it] * target[it] }, radius)
        val a = FloatArray(size)
        val b = FloatArray(size)
        for (i in 0 until size) {
            val spread = guideSquares[i] - guideMean[i] * guideMean[i]
            a[i] = (products[i] - guideMean[i] * targetMean[i]) / (spread + flat)
            b[i] = targetMean[i] - a[i] * guideMean[i]
        }
        val smoothA = mean(a, radius)
        val smoothB = mean(b, radius)
        for (i in 0 until size) {
            out[i * 4 + offset] = smoothA[i]
            out[i * 4 + offset + 1] = smoothB[i]
        }
    }

    private fun mean(values: FloatArray, radius: Int): FloatArray {
        val rows = FloatArray(size)
        for (y in 0 until height) slide(values, rows, y * width, width, radius)
        val result = FloatArray(size)
        // Whole rows at a time, because jumping down columns is slow.
        val sums = DoubleArray(width)
        fun addRow(y: Int, sign: Int) {
            for (x in 0 until width) sums[x] += (sign * rows[y * width + x]).toDouble()
        }
        for (y in 0..minOf(radius, height - 1)) addRow(y, 1)
        for (y in 0 until height) {
            val count = minOf(y + radius, height - 1) - maxOf(y - radius, 0) + 1
            for (x in 0 until width) result[y * width + x] = (sums[x] / count).toFloat()
            if (y + radius + 1 < height) addRow(y + radius + 1, 1)
            if (y - radius >= 0) addRow(y - radius, -1)
        }
        return result
    }

    private fun slide(from: FloatArray, to: FloatArray, start: Int, length: Int, radius: Int) {
        var sum = 0.0
        for (i in 0..minOf(radius, length - 1)) sum += from[start + i]
        for (i in 0 until length) {
            val count = minOf(i + radius, length - 1) - maxOf(i - radius, 0) + 1
            to[start + i] = (sum / count).toFloat()
            if (i + radius + 1 < length) sum += from[start + i + radius + 1]
            if (i - radius >= 0) sum -= from[start + i - radius]
        }
    }

    fun smallest(values: FloatArray, radius: Int): FloatArray {
        val rows = FloatArray(size)
        for (y in 0 until height) for (x in 0 until width) {
            var low = Float.MAX_VALUE
            for (i in maxOf(0, x - radius)..minOf(width - 1, x + radius)) low = minOf(low, values[y * width + i])
            rows[y * width + x] = low
        }
        val result = FloatArray(size) { Float.MAX_VALUE }
        for (y in 0 until height) for (i in maxOf(0, y - radius)..minOf(height - 1, y + radius)) {
            for (x in 0 until width) {
                val at = y * width + x
                result[at] = minOf(result[at], rows[i * width + x])
            }
        }
        return result
    }
}
