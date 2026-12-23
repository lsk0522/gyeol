package io.github.lsk0522.gyeol.core.edit

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow

/**
 * The light sliders and curves, worked out once for every brightness so the renderer only has to look them up.
 *
 * [values] holds four numbers for each of [SIZE] steps from black to white:
 * the new red, green and blue for that step, and how much more light a *place* of that brightness gets.
 * The last one lifts shadows and holds back highlights without flattening the detail in them.
 *
 * @param headroom how much brighter than white the photo gets, as in [Exposure]
 */
class ToneTable(edits: Edits, headroom: Float = 1f) {
    val values = FloatArray(SIZE * 4)

    init {
        val exposure = Exposure(edits[Adjustment.EXPOSURE], headroom)
        val unedited = Exposure(0, headroom)
        val highlights = edits.amount(Adjustment.HIGHLIGHTS)
        val shadows = edits.amount(Adjustment.SHADOWS)
        val contrast = edits.amount(Adjustment.CONTRAST)
        val whites = edits.amount(Adjustment.WHITES)
        val blacks = edits.amount(Adjustment.BLACKS)
        val zones = zones(edits)
        for (i in 0 until SIZE) {
            val step = i / (SIZE - 1f)
            val tone = edits.curves.all(zones(ends(contrasted(step, contrast), whites, blacks)))
            values[i * 4] = edits.curves.red(tone)
            values[i * 4 + 1] = edits.curves.green(tone)
            values[i * 4 + 2] = edits.curves.blue(tone)

            val exposed = toValue(exposure(unedited.undo(toLight(step)))).coerceAtLeast(0.004f)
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

        /** The four regions, from dark to bright. A brighter place never ends up darker than a darker one. */
        private fun zones(edits: Edits): (Float) -> Float {
            val amounts = Zones.map { (adjustment, _) -> edits.amount(adjustment) }
            if (amounts.all { it == 0f }) return { it }
            var highest = 0f
            val steps = FloatArray(SIZE) { i ->
                val value = i / (SIZE - 1f)
                val moved = Zones.indices.fold(value) { sum, zone ->
                    sum + ZONE_REACH * amounts[zone] * Zones[zone].second(value)
                }
                highest = maxOf(highest, moved)
                highest.coerceAtMost(1f)
            }
            return { value ->
                val at = value * (SIZE - 1)
                val low = at.toInt().coerceIn(0, SIZE - 2)
                steps[low] + (steps[low + 1] - steps[low]) * (at - low)
            }
        }

        private const val ZONE_REACH = 0.1f

        private val Zones = listOf(
            Adjustment.ZONE_SHADOWS to bump(0f, 0.2f, 0.5f),
            Adjustment.ZONE_DARKS to bump(0.05f, 0.35f, 0.7f),
            Adjustment.ZONE_LIGHTS to bump(0.3f, 0.65f, 0.95f),
            Adjustment.ZONE_HIGHLIGHTS to bump(0.5f, 0.8f, 1f),
        )

        /** 1 at [top], and smoothly down to 0 at both ends. */
        private fun bump(low: Float, top: Float, high: Float): (Float) -> Float = { value ->
            if (value <= low || value >= high) {
                0f
            } else {
                val away = if (value < top) (top - value) / (top - low) else (value - top) / (high - top)
                cos(away * PI.toFloat() / 2).pow(2)
            }
        }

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
 * @param headroom the brightest light in the photo, where 1 is the white of a screen. It ends up as white, unless the
 * photo is made so much darker that this is not needed.
 * @param top what that light ends up as instead, for a step that is not the last one
 */
class Exposure(hundredths: Int, headroom: Float = 1f, top: Float = 1f) {
    val gain = 2f.pow(hundredths / 100f)

    /** Used by the renderer in `(1 + rollOff * light^3)^(-1/3)`. Zero when nothing needs holding back. */
    val rollOff = maxOf(gain.pow(3) / top.pow(3) - headroom.pow(-3), 0f)

    operator fun invoke(light: Float): Float = gain * light / (1 + rollOff * light.pow(3)).pow(1 / 3f)

    /** The light that becomes [light]. */
    fun undo(light: Float): Float = light / (gain.pow(3) - rollOff * light.pow(3)).coerceAtLeast(1e-9f).pow(1 / 3f)
}
