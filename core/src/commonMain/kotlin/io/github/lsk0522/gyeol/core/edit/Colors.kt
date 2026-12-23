package io.github.lsk0522.gyeol.core.edit

/**
 * The colours that can be changed one by one.
 *
 * @property hue where it is strongest, as in [Oklab.hue]
 */
enum class HueBand(
    val hue: Float,
    val shift: Adjustment, val saturation: Adjustment, val brightness: Adjustment,
    /** How bright it turns out in black and white. */
    val mono: Adjustment,
) {
    RED(
        27f, Adjustment.MIX_RED_HUE, Adjustment.MIX_RED_SATURATION, Adjustment.MIX_RED_BRIGHTNESS, Adjustment.MONO_RED,
    ),
    ORANGE(
        58f, Adjustment.MIX_ORANGE_HUE, Adjustment.MIX_ORANGE_SATURATION, Adjustment.MIX_ORANGE_BRIGHTNESS,
        Adjustment.MONO_ORANGE,
    ),
    YELLOW(
        100f, Adjustment.MIX_YELLOW_HUE, Adjustment.MIX_YELLOW_SATURATION, Adjustment.MIX_YELLOW_BRIGHTNESS,
        Adjustment.MONO_YELLOW,
    ),
    GREEN(
        142f, Adjustment.MIX_GREEN_HUE, Adjustment.MIX_GREEN_SATURATION, Adjustment.MIX_GREEN_BRIGHTNESS,
        Adjustment.MONO_GREEN,
    ),
    AQUA(
        200f, Adjustment.MIX_AQUA_HUE, Adjustment.MIX_AQUA_SATURATION, Adjustment.MIX_AQUA_BRIGHTNESS,
        Adjustment.MONO_AQUA,
    ),
    BLUE(
        258f, Adjustment.MIX_BLUE_HUE, Adjustment.MIX_BLUE_SATURATION, Adjustment.MIX_BLUE_BRIGHTNESS,
        Adjustment.MONO_BLUE,
    ),
    PURPLE(
        302f, Adjustment.MIX_PURPLE_HUE, Adjustment.MIX_PURPLE_SATURATION, Adjustment.MIX_PURPLE_BRIGHTNESS,
        Adjustment.MONO_PURPLE,
    ),
    MAGENTA(
        342f, Adjustment.MIX_MAGENTA_HUE, Adjustment.MIX_MAGENTA_SATURATION, Adjustment.MIX_MAGENTA_BRIGHTNESS,
        Adjustment.MONO_MAGENTA,
    ),
    ;

    companion object {
        /**
         * Every hue lies between two bands: gives the lower one and how much of the hue belongs to the next one.
         */
        internal inline fun <T> between(hue: Float, use: (low: HueBand, high: HueBand, part: Float) -> T): T {
            val index = entries.indexOfLast { it.hue <= hue }
            val low = if (index < 0) entries.last() else entries[index]
            val high = entries[(low.ordinal + 1) % entries.size]
            val width = (high.hue - low.hue + 360) % 360
            val at = (hue - low.hue + 360) % 360 / width
            return use(low, high, at * at * (3 - 2 * at))
        }

        /** The band that a colour, given as stored values, mostly belongs to. Null for greys. */
        fun of(red: Float, green: Float, blue: Float): HueBand? {
            val color = Oklab.ofLight(toLight(red), toLight(green), toLight(blue))
            if (color.strength < 0.02f) return null
            return between(color.hue) { low, high, part -> if (part < 0.5f) low else high }
        }
    }
}

/** The places that a wheel can tint. */
enum class GradedZone(val hue: Adjustment, val strength: Adjustment, val brightness: Adjustment) {
    SHADOWS(
        Adjustment.GRADE_SHADOWS_HUE, Adjustment.GRADE_SHADOWS_STRENGTH, Adjustment.GRADE_SHADOWS_BRIGHTNESS,
    ),
    MIDDLE(Adjustment.GRADE_MIDDLE_HUE, Adjustment.GRADE_MIDDLE_STRENGTH, Adjustment.GRADE_MIDDLE_BRIGHTNESS),
    HIGHLIGHTS(
        Adjustment.GRADE_HIGHLIGHTS_HUE, Adjustment.GRADE_HIGHLIGHTS_STRENGTH, Adjustment.GRADE_HIGHLIGHTS_BRIGHTNESS,
    ),
    ALL(Adjustment.GRADE_ALL_HUE, Adjustment.GRADE_ALL_STRENGTH, Adjustment.GRADE_ALL_BRIGHTNESS),
}

/**
 * One colour taken from the photo, and what happens to everything that looks like it.
 *
 * @property color as 0xRRGGBB
 * @property range how different a colour may be and still be changed, 0..100
 * @property spread evens out similar colours below 0, and sets them further apart above it
 */
data class PickedColor(
    val color: Int,
    val hue: Int = 0,
    val saturation: Int = 0,
    val brightness: Int = 0,
    val range: Int = 50,
    val spread: Int = 0,
) {
    val changesAnything: Boolean get() = hue != 0 || saturation != 0 || brightness != 0 || spread != 0

    internal fun encode() = listOf(color, hue, saturation, brightness, range, spread).joinToString(",")

    companion object {
        const val LIMIT = 8

        internal fun decode(text: String): PickedColor? {
            val parts = text.split(',').map { it.toIntOrNull() ?: return null }
            if (parts.size < 6) return null
            fun amount(at: Int) = parts[at].coerceIn(-100, 100)
            return PickedColor(
                parts[0] and 0xFFFFFF, amount(1), amount(2), amount(3), parts[4].coerceIn(0, 100), amount(5),
            )
        }
    }
}

/**
 * A finished look laid over the photo.
 *
 * @property id of a [Filter], a [Profile] or a colour file that was opened. Written into saved edits.
 */
data class LookChoice(val id: String, val strength: Int = 100) {
    internal fun encode() = "$strength,$id"

    companion object {
        internal fun decode(text: String): LookChoice? {
            val strength = text.substringBefore(',').toIntOrNull() ?: return null
            val id = text.substringAfter(',', "")
            return if (id.isEmpty()) null else LookChoice(id, strength.coerceIn(0, 100))
        }
    }
}
