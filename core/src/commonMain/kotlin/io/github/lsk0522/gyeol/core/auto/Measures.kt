package io.github.lsk0522.gyeol.core.auto

import io.github.lsk0522.gyeol.core.edit.BLUE_WEIGHT
import io.github.lsk0522.gyeol.core.edit.GREEN_WEIGHT
import io.github.lsk0522.gyeol.core.edit.Histogram
import io.github.lsk0522.gyeol.core.edit.Picture
import io.github.lsk0522.gyeol.core.edit.RED_WEIGHT
import io.github.lsk0522.gyeol.core.edit.WhiteBalance
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.math.tan

/** What the camera wrote down. Null where it did not. */
data class Shot(val iso: Int? = null, val seconds: Float? = null)

/**
 * What can be calculated from a photo without knowing what is in it.
 *
 * Everything goes from 0 to 1 unless it says otherwise.
 *
 * @property color how colourful the photo is. Most are between 0.1 and 0.35.
 * @property cast the balance that would make greys grey
 * @property blur how little is lost by blurring the photo further
 * @property tilt how far the photo should be turned to be level, in tenths of a degree. Zero when unsure.
 * @property noise how far flat places stray from their average
 * @property face the brightness of the largest face
 */
class Measures(
    private val counts: IntArray,
    val color: Float,
    val cast: WhiteBalance,
    val blur: Float = 0f,
    val tilt: Int = 0,
    val noise: Float = 0f,
    val face: Float? = null,
) {
    private val total = counts.sum().coerceAtLeast(1)

    /** The brightness that [part] of the photo is darker than. */
    fun brightnessAt(part: Float): Float {
        val wanted = part * total
        var sum = 0
        counts.forEachIndexed { value, count ->
            sum += count
            if (sum > 0 && sum >= wanted) return value / 255f
        }
        return 1f
    }

    /** How much of the photo is darker than [value]. */
    fun partBelow(value: Float): Float {
        val end = (value * 255).roundToInt().coerceIn(0, 256)
        return (0 until end).sumOf { counts[it] }.toFloat() / total
    }

    /** The photo's measures if every brightness were changed this way. Only brightness is followed. */
    fun mapped(change: (Float) -> Float): Measures {
        val next = IntArray(256)
        counts.forEachIndexed { value, count ->
            next[(change(value / 255f) * 255).roundToInt().coerceIn(0, 255)] += count
        }
        return Measures(next, color, cast, blur, tilt, noise, face?.let(change))
    }

    companion object {
        /** How large the longer side of the picture given to [of] should be. */
        const val EDGE = 640

        /** Noise is lost in a small copy, so it is measured in pieces of the full photo, each this wide and high. */
        const val PIECE = 256

        fun of(picture: Picture, pieces: List<Picture> = emptyList(), faces: List<Face> = emptyList()): Measures {
            val brightness = FloatArray(picture.pixels.size) { brightnessOf(picture.pixels[it]) }
            return Measures(
                counts = Histogram.of(picture).brightness,
                color = colorOf(picture),
                cast = WhiteBalance.automatic(picture),
                blur = blurOf(brightness, picture.width, picture.height),
                tilt = tiltOf(brightness, picture.width, picture.height),
                // The calmest piece says most about the noise. The others may just be full of detail.
                noise = pieces.minOfOrNull(::noiseOf) ?: 0f,
                face = faces.maxByOrNull { it.area }?.let { brightnessOf(it, picture, brightness) },
            )
        }

        private fun brightnessOf(pixel: Int): Float =
            (RED_WEIGHT * (pixel shr 16 and 0xFF) + GREEN_WEIGHT * (pixel shr 8 and 0xFF) + BLUE_WEIGHT * (pixel and 0xFF)) / 255f

        /** Hasler and Süsstrunk, "Measuring colourfulness in natural images". */
        private fun colorOf(picture: Picture): Float {
            var sumA = 0.0
            var sumB = 0.0
            var squaresA = 0.0
            var squaresB = 0.0
            for (pixel in picture.pixels) {
                val r = (pixel shr 16 and 0xFF) / 255.0
                val g = (pixel shr 8 and 0xFF) / 255.0
                val b = (pixel and 0xFF) / 255.0
                val redGreen = r - g
                val yellowBlue = (r + g) / 2 - b
                sumA += redGreen
                sumB += yellowBlue
                squaresA += redGreen * redGreen
                squaresB += yellowBlue * yellowBlue
            }
            val n = picture.pixels.size
            val a = sumA / n
            val b = sumB / n
            val spread = sqrt((squaresA / n - a * a + squaresB / n - b * b).coerceAtLeast(0.0))
            return (spread + 0.3 * sqrt(a * a + b * b)).toFloat()
        }

        /** The middle brightness of the inner part of a face, which leaves out hair and background. */
        private fun brightnessOf(face: Face, picture: Picture, brightness: FloatArray): Float {
            val insetX = (face.right - face.left) * 0.2f
            val insetY = (face.bottom - face.top) * 0.2f
            val columns = pixels(face.left + insetX, face.right - insetX, picture.width)
            val rows = pixels(face.top + insetY, face.bottom - insetY, picture.height)
            val values = rows.flatMap { y -> columns.map { x -> brightness[y * picture.width + x] } }.sorted()
            return values[values.size / 2]
        }

        private fun pixels(from: Float, to: Float, size: Int): IntRange {
            val first = (from * size).toInt().coerceIn(0, size - 1)
            return first..(to * size).toInt().coerceIn(first, size - 1)
        }

        /**
         * Crete and others, "The blur effect". Blurring a sharp photo changes it a lot, and a blurred one hardly.
         *
         * Only the sharpest squares count, because a soft background is often meant to be soft.
         */
        private fun blurOf(brightness: FloatArray, width: Int, height: Int): Float {
            val columns = width / BLUR_SQUARE
            val rows = height / BLUR_SQUARE
            if (columns == 0 || rows == 0) return 0f
            val results = mutableListOf<Float>()
            for (row in 0 until rows) for (column in 0 until columns) {
                var steps = 0f
                var lost = 0f
                for (y in row * BLUR_SQUARE until (row + 1) * BLUR_SQUARE) {
                    for (x in maxOf(column * BLUR_SQUARE, 5) until minOf((column + 1) * BLUR_SQUARE, width - 4)) {
                        val at = y * width + x
                        val step = abs(brightness[at] - brightness[at - 1])
                        // The average of nine in a row moves by what enters less what leaves.
                        val blurred = abs(brightness[at + 4] - brightness[at - 5]) / 9
                        steps += step
                        lost += maxOf(0f, step - blurred)
                    }
                }
                // A plain wall has no edges to judge.
                if (steps / (BLUR_SQUARE * BLUR_SQUARE) > 0.006f) results += 1 - lost / steps
            }
            // With hardly any edges at all there is no telling whether the photo is blurred or just calm.
            if (results.size < columns * rows / 20 + 1) return 0f
            return results.sorted()[results.size / 10]
        }

        private const val BLUR_SQUARE = 32

        /** Immerkær, "Fast noise variance estimation", on the calmest squares. */
        private fun noiseOf(piece: Picture): Float {
            val values = FloatArray(piece.pixels.size) { brightnessOf(piece.pixels[it]) }
            val w = piece.width
            val results = mutableListOf<Float>()
            for (top in 1 until piece.height - NOISE_SQUARE step NOISE_SQUARE) {
                for (left in 1 until w - NOISE_SQUARE step NOISE_SQUARE) {
                    var sum = 0f
                    var brightness = 0f
                    for (y in top until top + NOISE_SQUARE) for (x in left until left + NOISE_SQUARE) {
                        val at = y * w + x
                        val sides = values[at - 1] + values[at + 1] + values[at - w] + values[at + w]
                        val corners = values[at - w - 1] + values[at - w + 1] + values[at + w - 1] + values[at + w + 1]
                        sum += abs(corners - 2 * sides + 4 * values[at])
                        brightness += values[at]
                    }
                    // Black and burnt out places hide their noise.
                    if (brightness / (NOISE_SQUARE * NOISE_SQUARE) !in 0.04f..0.96f) continue
                    results += sum * sqrt(PI.toFloat() / 2) / 6 / (NOISE_SQUARE * NOISE_SQUARE)
                }
            }
            return if (results.isEmpty()) 0f else results.sorted()[results.size / 5]
        }

        private const val NOISE_SQUARE = 16

        /**
         * Finds the turn that lines the photo's level and upright edges up best.
         *
         * Edges are added up along lines of each slope. They pile up in few lines when the slope is theirs.
         */
        private fun tiltOf(brightness: FloatArray, width: Int, height: Int): Int {
            if (width < 64 || height < 64) return 0
            val level = FloatArray(brightness.size)
            val upright = FloatArray(brightness.size)
            for (y in 1 until height - 1) for (x in 1 until width - 1) {
                val at = y * width + x
                val down = abs(brightness[at + width] - brightness[at - width])
                val across = abs(brightness[at + 1] - brightness[at - 1])
                // Capped, so one very bright edge does not decide alone.
                if (down > 2.5f * across && down > 0.06f) level[at] = minOf(down, 0.3f)
                if (across > 2.5f * down && across > 0.06f) upright[at] = minOf(across, 0.3f)
            }
            val levelTurn = clearestTurn(width, height) { x, y -> level[y * width + x] }
            // Turning the photo tips upright lines the other way across.
            val uprightTurn = clearestTurn(height, width) { x, y -> upright[x * width + y] }?.let { Turn(-it.angle, it.clearness) }
            return when {
                levelTurn != null && uprightTurn != null ->
                    if (abs(levelTurn.angle - uprightTurn.angle) <= 8) (levelTurn.angle + uprightTurn.angle) / 2 else 0
                // A single very clear line is a horizon. Upright lines alone also lean when the camera is pointed up.
                levelTurn != null && levelTurn.clearness > HORIZON_CLEAR -> levelTurn.angle
                else -> 0
            }
        }

        /** @property angle in tenths of a degree */
        private class Turn(val angle: Int, val clearness: Float)

        /** Null when no slope stands out. */
        private inline fun clearestTurn(width: Int, height: Int, edge: (Int, Int) -> Float): Turn? {
            val scores = FloatArray(2 * MAX_TILT / TILT_STEP + 1)
            val bins = FloatArray(height * 2)
            for (i in scores.indices) {
                val slope = tan((i * TILT_STEP - MAX_TILT) / 10.0 * PI / 180).toFloat()
                bins.fill(0f)
                for (y in 1 until height - 1) for (x in 1 until width - 1 step 2) {
                    val value = edge(x, y)
                    if (value > 0) bins[(y + height / 2 - (x - width / 2) * slope).roundToInt().coerceIn(0, bins.lastIndex)] += value
                }
                // Texture fills all lines alike, so only the steps between neighbouring lines count.
                for (line in 1 until bins.size) scores[i] += (bins[line] - bins[line - 1]).let { it * it }
            }
            val best = scores.indices.maxBy { scores[it] }
            val usual = scores.sorted()[scores.size / 2]
            // One line of clear edge across a third of the photo adds up to about this.
            val enough = (width / 2 * 0.33f * 0.15f).let { it * it }
            if (best == 0 || best == scores.lastIndex || scores[best] < enough || scores[best] < TILT_CLEAR * usual) return null
            return Turn(MAX_TILT - best * TILT_STEP, scores[best] / usual)
        }

        private const val MAX_TILT = 80
        private const val TILT_STEP = 4
        private const val TILT_CLEAR = 1.6f
        private const val HORIZON_CLEAR = 3f
    }
}
