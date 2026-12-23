package io.github.lsk0522.gyeol.core.edit

import kotlin.math.log2
import kotlin.math.roundToInt

/**
 * How much brighter an HDR screen shows each place of an edited photo.
 *
 * It follows the finished picture, so bright places that were edited to be dark stay dark.
 *
 * @property peak how many times brighter than white the brightest place gets
 */
class HdrGain private constructor(private val amount: Float, private val start: Float, val peak: Float) {
    /**
     * A number from 0 to 255 for a place, where 255 stands for [peak] and 0 for no change.
     *
     * @param value the strongest of its red, green and blue in the finished picture, 0 to 1
     * @param beyond how many times brighter than white the light was there, or null when the photo does not know
     * @param before how many times brighter the photo itself wanted it, or null when it said nothing
     */
    fun at(value: Float, beyond: Float? = null, before: Float? = null): Int {
        val part = ((value - start) / (1 - start)).coerceIn(0f, 1f)
        var bright = part * part * (3 - 2 * part)
        // What is only just white gets less than the sun.
        if (beyond != null) bright *= 0.4f + 0.6f * (log2(maxOf(beyond, 1f)) / log2(peak)).coerceIn(0f, 1f)
        val stops = amount * maxOf(bright, if (before == null) 0f else log2(maxOf(before, 1f)) / log2(peak))
        return (255 * stops.coerceIn(0f, 1f)).roundToInt()
    }

    companion object {
        /** Null when these edits leave the brightness to the photo. */
        fun of(edits: Edits): HdrGain? {
            if (edits[Adjustment.HDR] == 0) return null
            return HdrGain(
                edits.amount(Adjustment.HDR_AMOUNT), 0.95f - 0.6f * edits.amount(Adjustment.HDR_RANGE),
                edits[Adjustment.HDR_PEAK] / 10f,
            )
        }
    }
}
