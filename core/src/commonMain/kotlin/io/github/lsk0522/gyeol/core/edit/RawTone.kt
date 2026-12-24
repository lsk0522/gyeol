package io.github.lsk0522.gyeol.core.edit

import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * How the light that a sensor measured becomes a picture to begin with.
 *
 * Sensors count light evenly, which looks flat and mostly too dark. Cameras keep a finished picture next to the raw
 * one, so this finds the brightness and contrast that come closest to it.
 *
 * @property contrast how much steeper than the light itself, 1 for the same
 * @property white what the brightest number of the sensor becomes, when 1 is the white of a screen
 */
data class RawTone(val contrast: Float, val white: Float) {
    /** Up to here the picture knows more than a screen can show. Never below 1. */
    val headroom: Float get() = maxOf(1f, white)

    private fun light(step: Int): Float = white * (step / (STEPS - 1f)).pow(contrast)

    /** What each of the sensor's numbers becomes, as stored values in half floats. Can go above 1. */
    fun fine() = ShortArray(STEPS) { toHalf(toValue(light(it))) }

    /** The same for a picture with 8 bits, in which the brightest places are held back to stay below white. */
    fun plain(): ByteArray {
        val rolled = Exposure(0, headroom)
        return ByteArray(STEPS) { (toValue(rolled(light(it))) * 255).roundToInt().coerceIn(0, 255).toByte() }
    }

    companion object {
        /** As many as a number of 16 bits has. */
        const val STEPS = 65536

        /** Counted for each doubling of the light, in the first argument of [of]. */
        const val COUNTS_PER_STOP = 32

        private const val USUAL_CONTRAST = 1.2f
        private const val USUAL_MIDDLE = 0.14f

        /**
         * @param sensor how many pixels have each brightness, from 1 to 65535 in steps of [COUNTS_PER_STOP] per doubling
         * @param finished the picture that the camera made, if there is one
         */
        fun of(sensor: IntArray, finished: Picture?): RawTone {
            val shown = finished?.let(::countBrightness) ?: return usual(sensor)
            // The same place in both orders of brightness, in doublings of light below white. The ends are left out:
            // there is noise at one and burnt out light at the other.
            val pairs = (3..15).map { stopsBelowWhite(sensor, it / 20f) to stopsBelowWhite(shown, it / 20f) }
                .filter { (raw, wanted) -> raw > -15 && wanted in -9f..-0.4f }
            if (pairs.size < 4) return usual(sensor)
            val rawMiddle = pairs.map { it.first }.average().toFloat()
            val wantedMiddle = pairs.map { it.second }.average().toFloat()
            val spread = pairs.sumOf { (raw, _) -> ((raw - rawMiddle) * (raw - rawMiddle)).toDouble() }.toFloat()
            val together = pairs.sumOf { (raw, wanted) -> ((raw - rawMiddle) * (wanted - wantedMiddle)).toDouble() }.toFloat()
            val contrast = if (spread < 0.05f) USUAL_CONTRAST else (together / spread).coerceIn(0.85f, 1.7f)
            return RawTone(contrast, white(wantedMiddle - contrast * rawMiddle))
        }

        /** For light that is right as it is, where the largest number stands for this many stops above white. */
        fun ofLight(stops: Float) = RawTone(contrast = 1f, white = 2f.pow(stops.coerceIn(0f, 8f)))

        private fun usual(sensor: IntArray): RawTone {
            val middle = stopsBelowWhite(sensor, 0.5f)
            return RawTone(USUAL_CONTRAST, white(log2(USUAL_MIDDLE) - USUAL_CONTRAST * middle))
        }

        private fun countBrightness(picture: Picture): IntArray {
            val counts = IntArray(16 * COUNTS_PER_STOP)
            for (pixel in picture.pixels) {
                fun light(shift: Int) = toLight((pixel shr shift and 0xFF) / 255f)
                val light = RED_WEIGHT * light(16) + GREEN_WEIGHT * light(8) + BLUE_WEIGHT * light(0)
                counts[(log2(maxOf(light * 65535, 1f)) * COUNTS_PER_STOP).toInt().coerceIn(counts.indices)]++
            }
            return counts
        }

        /** Nothing sensible lies far outside, and noise would be all there is to see. */
        private fun white(stops: Float) = 2f.pow(stops.coerceIn(-0.5f, 5f))

        private fun stopsBelowWhite(counts: IntArray, part: Float) = part(counts, part) / COUNTS_PER_STOP.toFloat() - 16

        /** The step below which this part of all pixels lies. */
        private fun part(counts: IntArray, part: Float): Int {
            val wanted = counts.sumOf { it.toLong() } * part
            var sum = 0L
            return counts.indices.firstOrNull {
                sum += counts[it]
                sum >= wanted
            } ?: counts.lastIndex
        }
    }
}
