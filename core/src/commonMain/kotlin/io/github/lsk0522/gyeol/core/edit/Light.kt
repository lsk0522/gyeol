package io.github.lsk0522.gyeol.core.edit

import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToInt

/** How much red, green and blue count towards brightness. */
internal const val RED_WEIGHT = 0.2126f
internal const val GREEN_WEIGHT = 0.7152f
internal const val BLUE_WEIGHT = 0.0722f

/** From the value stored in a photo to the amount of light. */
fun toLight(value: Float): Float =
    if (value <= 0.04045f) value / 12.92f else ((value + 0.055f) / 1.055f).pow(2.4f)

/** Back from [toLight]. */
fun toValue(light: Float): Float =
    if (light <= 0.0031308f) light * 12.92f else 1.055f * light.pow(1 / 2.4f) - 0.055f

/** A temperature and tint, as the sliders hold them. */
data class WhiteBalance(val temperature: Int, val tint: Int) {

    /** What red, green and blue light is multiplied by. A grey keeps its brightness. */
    fun gains(): FloatArray {
        val warm = WARMTH * temperature / 100
        val pink = PINKNESS * tint / 100
        val red = 2f.pow(warm + pink)
        val green = 2f.pow(-2 * pink)
        val blue = 2f.pow(-warm + pink)
        val brightness = RED_WEIGHT * red + GREEN_WEIGHT * green + BLUE_WEIGHT * blue
        return floatArrayOf(red / brightness, green / brightness, blue / brightness)
    }

    companion object {
        /** Stops of light between green and red or blue at the end of each slider. */
        private const val WARMTH = 0.8f
        private const val PINKNESS = 0.2f

        /** The balance that turns this colour, given as stored values, into grey. */
        fun thatMakesGrey(red: Float, green: Float, blue: Float): WhiteBalance {
            val (r, g, b) = listOf(red, green, blue).map { log2(toLight(it).coerceAtLeast(1e-4f)) }
            val temperature = (b - r) / (2 * WARMTH) * 100
            val tint = (g - (r + b) / 2) / (3 * PINKNESS) * 100
            return WhiteBalance(temperature.roundToInt().coerceIn(-100, 100), tint.roundToInt().coerceIn(-100, 100))
        }

        /**
         * A guess for the whole photo, from colours that are already close to grey.
         *
         * Strong colours say more about the subject than about the light, so they hardly count.
         */
        fun automatic(picture: Picture): WhiteBalance {
            val sums = FloatArray(4)
            for (pixel in picture.pixels) {
                val r = (pixel shr 16 and 0xFF) / 255f
                val g = (pixel shr 8 and 0xFF) / 255f
                val b = (pixel and 0xFF) / 255f
                val high = maxOf(r, g, b)
                // Burnt out and black places have lost their colour.
                if (high > 0.97f || high < 0.08f) continue
                val saturation = (high - minOf(r, g, b)) / high
                val weight = (1 - saturation / 0.5f).coerceAtLeast(0f).let { it * it }
                sums[0] += weight * r
                sums[1] += weight * g
                sums[2] += weight * b
                sums[3] += weight
            }
            if (sums[3] < picture.pixels.size * 0.01f) return WhiteBalance(0, 0)
            val full = thatMakesGrey(sums[0] / sums[3], sums[1] / sums[3], sums[2] / sums[3])
            // Taking all of it away would also remove the warmth of an evening.
            return WhiteBalance((full.temperature * CAUTION).roundToInt(), (full.tint * CAUTION).roundToInt())
        }

        private const val CAUTION = 0.7f
    }
}

/** A small copy of a photo, for measuring. Pixels are 0xAARRGGBB, row by row. */
class Picture(val width: Int, val height: Int, val pixels: IntArray) {
    init {
        require(pixels.size == width * height) { "$width x $height does not hold ${pixels.size} pixels" }
    }

    /** A smaller copy in which every pixel is the average of what it covers. The shape may change. */
    fun shrunk(width: Int, height: Int): Picture {
        val result = IntArray(width * height)
        for (y in 0 until height) {
            val top = y * this.height / height
            val bottom = ((y + 1) * this.height / height).coerceAtLeast(top + 1)
            for (x in 0 until width) {
                val left = x * this.width / width
                val right = ((x + 1) * this.width / width).coerceAtLeast(left + 1)
                var red = 0
                var green = 0
                var blue = 0
                for (row in top until bottom) for (at in row * this.width + left until row * this.width + right) {
                    red += pixels[at] shr 16 and 0xFF
                    green += pixels[at] shr 8 and 0xFF
                    blue += pixels[at] and 0xFF
                }
                val count = (bottom - top) * (right - left)
                fun average(sum: Int) = (sum + count / 2) / count
                result[y * width + x] =
                    (0xFF shl 24) or (average(red) shl 16) or (average(green) shl 8) or average(blue)
            }
        }
        return Picture(width, height, result)
    }

    /** The pixels from ([left], [top]) on. Beyond the edge it goes on with the last ones. */
    fun cut(left: Int, top: Int, width: Int, height: Int): Picture = Picture(
        width, height,
        IntArray(width * height) {
            val x = (left + it % width).coerceIn(0, this.width - 1)
            val y = (top + it / width).coerceIn(0, this.height - 1)
            pixels[y * this.width + x]
        },
    )
}

/** Any other size, between the pixels where it gets larger. */
fun Picture.stretched(width: Int, height: Int): Picture {
    val result = IntArray(width * height)
    for (y in 0 until height) {
        val row = ((y + 0.5f) * this.height / height - 0.5f).coerceIn(0f, this.height - 1f)
        val top = row.toInt()
        val bottom = minOf(top + 1, this.height - 1)
        for (x in 0 until width) {
            val column = ((x + 0.5f) * this.width / width - 0.5f).coerceIn(0f, this.width - 1f)
            val left = column.toInt()
            val right = minOf(left + 1, this.width - 1)
            val a = pixels[top * this.width + left]
            val b = pixels[top * this.width + right]
            val c = pixels[bottom * this.width + left]
            val d = pixels[bottom * this.width + right]
            val across = column - left
            val down = row - top
            var pixel = 0xFF shl 24
            for (shift in intArrayOf(16, 8, 0)) {
                val upper = (a shr shift and 0xFF) * (1 - across) + (b shr shift and 0xFF) * across
                val lower = (c shr shift and 0xFF) * (1 - across) + (d shr shift and 0xFF) * across
                pixel = pixel or ((upper + (lower - upper) * down + 0.5f).toInt() shl shift)
            }
            result[y * width + x] = pixel
        }
    }
    return Picture(width, height, result)
}
