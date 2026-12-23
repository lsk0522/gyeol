package io.github.lsk0522.gyeol.core.edit

/** How many pixels of a picture have each brightness, from 0 to 255. */
class Histogram(val red: IntArray, val green: IntArray, val blue: IntArray, val brightness: IntArray) {
    companion object {
        fun of(picture: Picture): Histogram {
            val result = Histogram(IntArray(256), IntArray(256), IntArray(256), IntArray(256))
            for (pixel in picture.pixels) {
                val r = pixel shr 16 and 0xFF
                val g = pixel shr 8 and 0xFF
                val b = pixel and 0xFF
                result.red[r]++
                result.green[g]++
                result.blue[b]++
                result.brightness[(RED_WEIGHT * r + GREEN_WEIGHT * g + BLUE_WEIGHT * b + 0.5f).toInt().coerceAtMost(255)]++
            }
            return result
        }

        /**
         * Heights from 0 to 1 for drawing [counts] in [columns] steps.
         *
         * One spike, such as a burnt out sky, would press everything else flat, so the top few are cut off.
         */
        fun heights(counts: IntArray, columns: Int): FloatArray {
            val sums = FloatArray(columns)
            counts.forEachIndexed { value, count -> sums[value * columns / counts.size] += count.toFloat() }
            val top = sums.sorted()[(columns - 1) * 95 / 100].coerceAtLeast(1f)
            return FloatArray(columns) { (sums[it] / top).coerceAtMost(1f) }
        }
    }
}
