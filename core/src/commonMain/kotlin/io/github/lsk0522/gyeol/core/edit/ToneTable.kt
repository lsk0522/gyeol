package io.github.lsk0522.gyeol.core.edit

import kotlin.math.pow

/**
 * The light sliders and curves, worked out once for every brightness so the renderer only has to look them up.
 *
 * [values] holds four numbers for each of [SIZE] steps from black to white:
 * the new red, green and blue for that step, and how much more light a *place* of that brightness gets.
 * The last one lifts shadows and holds back highlights without flattening the detail in them.
 */
class ToneTable(edits: Edits) {
    val values = FloatArray(SIZE * 4)

    init {
        val exposure = Exposure(edits[Adjustment.EXPOSURE])
        val highlights = edits.amount(Adjustment.HIGHLIGHTS)
        val shadows = edits.amount(Adjustment.SHADOWS)
        val contrast = edits.amount(Adjustment.CONTRAST)
        val whites = edits.amount(Adjustment.WHITES)
        val blacks = edits.amount(Adjustment.BLACKS)
        for (i in 0 until SIZE) {
            val step = i / (SIZE - 1f)
            val tone = edits.curves.all(ends(contrasted(step, contrast), whites, blacks))
            values[i * 4] = edits.curves.red(tone)
            values[i * 4 + 1] = edits.curves.green(tone)
            values[i * 4 + 2] = edits.curves.blue(tone)

            val exposed = toValue(exposure(toLight(step))).coerceAtLeast(0.004f)
            val wanted = balanced(exposed, highlights, shadows)
            values[i * 4 + 3] = (toLight(wanted) / toLight(exposed)).coerceIn(0f, MAX_LIFT)
        }
    }

    companion object {
        const val SIZE = 1024
        private const val MAX_LIFT = 8f

        /** Bends around the middle and leaves black and white where they are. */
        private fun contrasted(value: Float, amount: Float): Float =
            value + 0.95f * amount * value * (1 - value) * (2 * value - 1)

        /** Moves white and black themselves. */
        private fun ends(value: Float, whites: Float, blacks: Float): Float =
            (value + 0.2f * whites * value.pow(3) + 0.12f * blacks * (1 - value).pow(3)).coerceIn(0f, 1f)

        /** Each side reaches a little past the middle. Black stays black and white stays white. */
        private fun balanced(value: Float, highlights: Float, shadows: Float): Float {
            // Below these limits a darker place could end up brighter than a lighter one.
            val lift = shadows * if (shadows > 0) 2.2f else 0.9f
            val hold = highlights * if (highlights < 0) 2.2f else 0.9f
            return value + lift * value * (1 - value).pow(4) + hold * (1 - value) * value.pow(4)
        }
    }
}

/**
 * More or less light, as if the photo had been taken that way.
 *
 * Brightening rolls off towards white, so a bright sky fades out instead of breaking off.
 *
 * @param hundredths of a stop
 */
class Exposure(hundredths: Int) {
    val gain = 2f.pow(hundredths / 100f)

    /** Used by the renderer in `(1 + rollOff * light^3)^(-1/3)`. Zero when nothing needs holding back. */
    val rollOff = if (gain > 1) gain.pow(3) - 1 else 0f

    operator fun invoke(light: Float): Float = gain * light / (1 + rollOff * light.pow(3)).pow(1 / 3f)
}
