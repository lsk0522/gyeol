package io.github.lsk0522.gyeol.core.edit

/**
 * How often each colour occurs, by its direction and strength. Greys are in the middle.
 *
 * @property counts row by row for [SIZE] x [SIZE] places, blue to the right and red up, like a television's scope
 */
class Vectorscope(val counts: IntArray) {
    companion object {
        const val SIZE = 48

        fun of(picture: Picture): Vectorscope {
            val counts = IntArray(SIZE * SIZE)
            for (pixel in picture.pixels) {
                val r = (pixel shr 16 and 0xFF) / 255f
                val g = (pixel shr 8 and 0xFF) / 255f
                val b = (pixel and 0xFF) / 255f
                val brightness = RED_WEIGHT * r + GREEN_WEIGHT * g + BLUE_WEIGHT * b
                val x = 0.5f + (b - brightness) / (2 * (1 - BLUE_WEIGHT))
                val y = 0.5f - (r - brightness) / (2 * (1 - RED_WEIGHT))
                val column = (x * SIZE).toInt().coerceIn(0, SIZE - 1)
                counts[(y * SIZE).toInt().coerceIn(0, SIZE - 1) * SIZE + column]++
            }
            return Vectorscope(counts)
        }
    }
}
