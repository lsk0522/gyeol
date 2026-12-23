package io.github.lsk0522.gyeol.core.edit

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Everything that turns one colour into another without looking at its surroundings, worked out once for a cube of
 * colours. The renderer only looks it up, after light, saturation and vibrance.
 *
 * Keeps the last profile and filter, so moving another slider does not work them out again. For one thread.
 *
 * @param files finds a colour file that was opened by its [LookChoice.id]. A file can have been deleted since.
 */
class ColorTables(private val files: (String) -> ColorCube?) {
    private val profile = Kept { id -> Profile.find(id) }
    private val filter = Kept { id -> Filter.find(id) }

    fun of(edits: Edits): ColorCube {
        val below = edits.profile?.let(profile::layer)
        val above = edits.filter?.let(filter::layer)
        val work = ColorWork(edits)
        return ColorCube.of(TABLE_SIZE) { color ->
            below?.invoke(color)
            work.apply(color)
            above?.invoke(color)
        }
    }

    private inner class Kept(private val find: (String) -> Recipe?) {
        private var id: String? = null
        private var cube: ColorCube? = null

        fun layer(style: LookChoice): ((FloatArray) -> Unit)? {
            if (style.id != id) {
                cube = find(style.id)?.let { ColorCube.of(TABLE_SIZE, RecipeWork(it.edits)::apply) } ?: files(style.id)
                // One that is not there yet may be opened later.
                id = style.id.takeIf { cube != null }
            }
            val whole = cube ?: return null
            val part = style.strength / 100f
            val before = FloatArray(3)
            return { color ->
                color.copyInto(before)
                whole.apply(color)
                for (i in 0..2) color[i] = before[i] + (color[i] - before[i]) * part
            }
        }
    }
}

/**
 * What has become of a colour of the photo by the time [Edits.pickedColors] are looked for, as 0xRRGGBB.
 *
 * Colours are picked from the photo as it was, so that what was done with them before does not matter.
 */
fun Edits.whenPicked(red: Float, green: Float, blue: Float, files: (String) -> ColorCube?): Int {
    val color = floatArrayOf(red, green, blue)
    val light = keeping { it in Adjustment.EXPOSURE..Adjustment.SATURATION || it in ZoneValues }
        .with(curves).with(emptyList()).withProfile(null).withFilter(null)
    RecipeWork(light).apply(color)
    val colors = keeping { it in Adjustment.MIX_RED_HUE..Adjustment.MIX_MAGENTA_BRIGHTNESS || it in Primaries }
    ColorTables(files).of(colors.with(emptyList()).withFilter(null)).apply(color)
    return color.fold(0) { all, value -> (all shl 8) or (value * 255 + 0.5f).toInt().coerceIn(0, 255) }
}

private val ZoneValues = Adjustment.ZONE_HIGHLIGHTS..Adjustment.ZONE_SHADOWS
private val Primaries = Adjustment.PRIMARY_SHADOW_TINT..Adjustment.PRIMARY_BLUE_SATURATION

/** What [ColorTables.of] depends on. Null when no table is needed. */
val Edits.recoloring: Edits?
    get() = keeping { it in Recoloring }.takeIf { it != Edits() }

private const val TABLE_SIZE = 33

private val Recoloring: Set<Adjustment> =
    Adjustment.entries.filter { it in Adjustment.MIX_RED_HUE..Adjustment.PRIMARY_BLUE_SATURATION }.toSet()

/** [toLight] and [toValue] for the many colours of a cube, looked up instead of worked out. */
private object Quick {
    private const val LAST = 4096
    private val lights = FloatArray(LAST + 2) { toLight(it.toFloat() / LAST) }

    /** By the root of the light, because dark places need the finer steps. */
    private val values = FloatArray(LAST + 2) { toValue((it.toFloat() / LAST).pow(2)) }

    fun light(value: Float) = between(lights, value.coerceIn(0f, 1f) * LAST)
    fun value(light: Float) = between(values, sqrt(light.coerceIn(0f, 1f)) * LAST)

    private fun between(table: FloatArray, at: Float): Float {
        val low = at.toInt()
        return table[low] + (table[low + 1] - table[low]) * (at - low)
    }
}

/** A whole [Recipe]: what the renderer does with light and saturation, then [ColorWork]. */
internal class RecipeWork(edits: Edits) {
    private val balance = WhiteBalance(edits[Adjustment.TEMPERATURE], edits[Adjustment.TINT])
    private val exposure = Exposure(edits[Adjustment.EXPOSURE])
    private val gains = balance.takeIf { it != WhiteBalance(0, 0) }?.gains()
    private val tones = ToneTable(edits).values
    private val vibrance = edits.amount(Adjustment.VIBRANCE)
    private val saturation = edits.amount(Adjustment.SATURATION)
    private val work = ColorWork(edits)

    fun apply(color: FloatArray) {
        lighten(color)
        for (i in 0..2) {
            val at = color[i] * (ToneTable.SIZE - 1)
            val low = at.toInt().coerceIn(0, ToneTable.SIZE - 2)
            val before = tones[low * 4 + i]
            color[i] = before + (tones[low * 4 + 4 + i] - before) * (at - low)
        }
        saturate(color)
        work.apply(color)
    }

    private fun lighten(color: FloatArray) {
        val before = brightnessOf(color)
        val lift = tones[(before * (ToneTable.SIZE - 1)).toInt().coerceIn(0, ToneTable.SIZE - 1) * 4 + 3]
        if (gains == null && lift == 1f && exposure.gain == 1f) return
        for (i in 0..2) {
            val light = Quick.light(color[i]) * (gains?.get(i) ?: 1f)
            color[i] = Quick.value((exposure(light) * lift).coerceIn(0f, 1f))
        }
    }

    /** The same as in develop.frag. */
    private fun saturate(color: FloatArray) {
        val (r, g, b) = color
        val grey = brightnessOf(color)
        val high = maxOf(r, g, b)
        val strength = (high - minOf(r, g, b)) / maxOf(high, 0.001f)
        val skin = smooth(0f, 0.15f, r - g) * smooth(-0.02f, 0.08f, g - b)
        val lift = vibrance * if (vibrance > 0) {
            (1 - strength) * (1 - strength) * (1 - 0.6f * skin) * 1.5f
        } else {
            0.7f * (1 - 0.5f * strength)
        }
        val scale = ((1 + saturation) * (1 + lift)).coerceAtLeast(0f)
        for (i in 0..2) color[i] = (grey + (color[i] - grey) * scale).coerceIn(0f, 1f)
    }
}

/** The colour tools themselves, in this order: primaries, mixing or black and white, picked colours, grading. */
internal class ColorWork(edits: Edits) {
    private val primaries = primaries(edits)
    private val shadowTint = edits.amount(Adjustment.PRIMARY_SHADOW_TINT)
    private val isMono = edits[Adjustment.MONO] == 1
    private val hues = HueBand.entries.map { edits.amount(it.shift) }.toFloatArray()
    private val saturations = HueBand.entries.map { edits.amount(it.saturation) }.toFloatArray()
    private val brightnesses = HueBand.entries.map { edits.amount(it.brightness) }.toFloatArray()
    private val monos = HueBand.entries.map { edits.amount(it.mono) }.toFloatArray()
    private val mixes = listOf(hues, saturations, brightnesses).any { band -> band.any { it != 0f } }
    private val picked = edits.pickedColors.filter { it.changesAnything }.map(::Picked)
    private val tints = GradedZone.entries.map { zone ->
        tint(edits[zone.hue]).also { tint -> for (i in 0..2) tint[i] *= edits.amount(zone.strength) * 0.3f }
    }
    private val lifts = GradedZone.entries.map { edits.amount(it.brightness) * 0.18f }.toFloatArray()
    private val grades = GradedZone.entries.any { edits[it.strength] != 0 || edits[it.brightness] != 0 }
    private val overlap = 0.08f + 0.5f * edits.amount(Adjustment.GRADE_BLENDING)
    private val pivot = 0.5f - 0.3f * edits.amount(Adjustment.GRADE_BALANCE)

    fun apply(color: FloatArray) {
        if (primaries != null || shadowTint != 0f) movePrimaries(color)
        if (mixes && !isMono || picked.isNotEmpty()) mix(color)
        if (isMono) monochrome(color)
        if (grades) grade(color)
    }

    private fun movePrimaries(color: FloatArray) {
        if (primaries != null) {
            val light = FloatArray(3) { Quick.light(color[it]) }
            for (i in 0..2) {
                val sum = primaries[i * 3] * light[0] + primaries[i * 3 + 1] * light[1] + primaries[i * 3 + 2] * light[2]
                color[i] = Quick.value(sum.coerceIn(0f, 1f))
            }
        }
        val dark = 0.08f * shadowTint * (1 - brightnessOf(color)).coerceAtLeast(0f).pow(3)
        color[0] = (color[0] + dark / 2).coerceIn(0f, 1f)
        color[1] = (color[1] - dark / 2).coerceIn(0f, 1f)
        color[2] = (color[2] + dark / 2).coerceIn(0f, 1f)
    }

    private fun mix(color: FloatArray) {
        var seen = Oklab.ofLight(Quick.light(color[0]), Quick.light(color[1]), Quick.light(color[2]))
        if (mixes && !isMono) {
            val strength = seen.strength
            // Nearly grey places have no hue to speak of, and changing them would show up as blotches.
            val sure = smooth(0.005f, 0.06f, strength)
            seen = HueBand.between(seen.hue) { low, high, part ->
                fun of(amounts: FloatArray) = amounts[low.ordinal] * (1 - part) + amounts[high.ordinal] * part
                Oklab.of(
                    seen.brightness * (1 + 0.35f * sure * of(brightnesses)),
                    strength * (1 + sure * of(saturations)),
                    seen.hue + HUE_REACH * sure * of(hues),
                )
            }
        }
        for (one in picked) seen = one.apply(seen)
        fit(seen, color)
    }

    private fun monochrome(color: FloatArray) {
        val light = FloatArray(3) { Quick.light(color[it]) }
        val grey = Quick.value(RED_WEIGHT * light[0] + GREEN_WEIGHT * light[1] + BLUE_WEIGHT * light[2])
        val seen = Oklab.ofLight(light[0], light[1], light[2])
        val amount = HueBand.between(seen.hue) { low, high, part ->
            monos[low.ordinal] * (1 - part) + monos[high.ordinal] * part
        }
        color.fill((grey * (1 + 0.7f * amount * smooth(0.005f, 0.12f, seen.strength))).coerceIn(0f, 1f))
    }

    private fun grade(color: FloatArray) {
        val brightness = brightnessOf(color)
        val shadows = 1 - smooth(pivot - 0.17f - overlap / 2, pivot - 0.17f + overlap / 2, brightness)
        val highlights = smooth(pivot + 0.17f - overlap / 2, pivot + 0.17f + overlap / 2, brightness)
        val middle = (1 - shadows - highlights).coerceAtLeast(0f)
        for (i in 0..2) {
            val added = shadows * (tints[0][i] + lifts[0]) + middle * (tints[1][i] + lifts[1]) +
                highlights * (tints[2][i] + lifts[2]) + tints[3][i] + lifts[3]
            color[i] = (color[i] + added).coerceIn(0f, 1f)
        }
    }

    private class Picked(private val change: PickedColor) {
        private val target = Oklab.ofLight(
            Quick.light((change.color shr 16 and 0xFF) / 255f),
            Quick.light((change.color shr 8 and 0xFF) / 255f),
            Quick.light((change.color and 0xFF) / 255f),
        )
        private val colorReach = 0.02f + 0.1f * change.range / 100
        private val brightnessReach = 0.1f + 0.6f * change.range / 100

        fun apply(color: Oklab): Oklab {
            val a = color.a - target.a
            val b = color.b - target.b
            val apart = (a * a + b * b) / (colorReach * colorReach) +
                ((color.brightness - target.brightness) / brightnessReach).pow(2)
            val part = exp(-apart)
            if (part < 0.002f) return color
            val spread = 1 + part * change.spread / 100f
            val moved = Oklab(color.brightness, target.a + a * spread, target.b + b * spread)
            return Oklab.of(
                (moved.brightness * (1 + 0.4f * part * change.brightness / 100)),
                (moved.strength * (1 + part * change.saturation / 100)).coerceAtLeast(0f),
                moved.hue + PICKED_HUE_REACH * part * change.hue / 100,
            )
        }
    }

    private companion object {
        /** Degrees at the end of the slider. */
        const val HUE_REACH = 34f
        const val PICKED_HUE_REACH = 60f

        /** Writes [seen] to [color], paler if a screen cannot show it. */
        fun fit(seen: Oklab, color: FloatArray) {
            val light = seen.toLight()
            val grey = (RED_WEIGHT * light[0] + GREEN_WEIGHT * light[1] + BLUE_WEIGHT * light[2]).coerceIn(0f, 1f)
            var part = 1f
            for (value in light) {
                if (value > 1) part = minOf(part, (1 - grey) / (value - grey))
                if (value < 0) part = minOf(part, grey / (grey - value))
            }
            for (i in 0..2) color[i] = Quick.value((grey + (light[i] - grey) * part).coerceIn(0f, 1f))
        }

        /** The direction of a hue, without making anything brighter. */
        fun tint(hue: Int): FloatArray {
            fun channel(offset: Int) = (abs((hue + offset) % 360 / 60f - 3) - 1).coerceIn(0f, 1f)
            val color = floatArrayOf(channel(0), channel(240), channel(120))
            val grey = brightnessOf(color)
            return FloatArray(3) { color[it] - grey }
        }

        /**
         * For light, row by row. Each primary leans towards a neighbour, and gets stronger or paler. White stays white.
         */
        fun primaries(edits: Edits): FloatArray? {
            val hues = listOf(Adjustment.PRIMARY_RED_HUE, Adjustment.PRIMARY_GREEN_HUE, Adjustment.PRIMARY_BLUE_HUE)
                .map { edits.amount(it) }
            val saturations = listOf(
                Adjustment.PRIMARY_RED_SATURATION, Adjustment.PRIMARY_GREEN_SATURATION,
                Adjustment.PRIMARY_BLUE_SATURATION,
            ).map { edits.amount(it) }
            if ((hues + saturations).all { it == 0f }) return null
            val weights = floatArrayOf(RED_WEIGHT, GREEN_WEIGHT, BLUE_WEIGHT)
            val rows = FloatArray(9)
            for (from in 0..2) {
                val primary = FloatArray(3).also { it[from] = 1f }
                val lean = hues[from]
                primary[(from + if (lean > 0) 1 else 2) % 3] += 0.3f * abs(lean)
                for (to in 0..2) {
                    rows[to * 3 + from] = weights[from] + (primary[to] - weights[from]) * (1 + 0.5f * saturations[from])
                }
            }
            for (to in 0..2) rows[to * 4] += 1 - rows[to * 3] - rows[to * 3 + 1] - rows[to * 3 + 2]
            return rows
        }
    }
}

private fun brightnessOf(color: FloatArray) =
    RED_WEIGHT * color[0] + GREEN_WEIGHT * color[1] + BLUE_WEIGHT * color[2]

internal fun smooth(low: Float, high: Float, value: Float): Float {
    val part = ((value - low) / (high - low)).coerceIn(0f, 1f)
    return part * part * (3 - 2 * part)
}
