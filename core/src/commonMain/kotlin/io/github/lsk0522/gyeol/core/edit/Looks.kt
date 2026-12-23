package io.github.lsk0522.gyeol.core.edit

import io.github.lsk0522.gyeol.core.edit.Adjustment.*

/** Something made of ordinary edits that can be laid over a photo. */
interface Recipe {
    /** Written into saved edits, so it must never change. */
    val id: String

    /**
     * Only what depends on the colour alone, and the effects of [EffectsInLooks].
     * Light that depends on the surroundings of a place is left to the user.
     */
    val edits: Edits
}

/** Looks for one touch. */
enum class Filter(override val id: String, override val edits: Edits) : Recipe {
    CLEAR(
        "clear",
        Edits().with(CONTRAST to 14, WHITES to 14, BLACKS to -6, VIBRANCE to 26, CLARITY to 10)
            .with(TEMPERATURE to -4, MIX_BLUE_SATURATION to 10),
    ),
    WARM(
        "warm",
        Edits().with(TEMPERATURE to 26, TINT to 5, CONTRAST to 6, VIBRANCE to 12)
            .with(GRADE_HIGHLIGHTS_HUE to 42, GRADE_HIGHLIGHTS_STRENGTH to 16),
    ),
    COOL(
        "cool",
        Edits().with(TEMPERATURE to -24, TINT to -3, CONTRAST to 8, SATURATION to -8)
            .with(GRADE_SHADOWS_HUE to 215, GRADE_SHADOWS_STRENGTH to 18),
    ),
    SOFT_FILM(
        "soft_film",
        Edits().with(Curves(all = curve(0 to 14, 64 to 72, 128 to 136, 192 to 197, 255 to 246)))
            .with(SATURATION to -12, MIX_GREEN_HUE to 18, MIX_GREEN_SATURATION to -22, MIX_BLUE_HUE to -18)
            .with(GRADE_SHADOWS_HUE to 190, GRADE_SHADOWS_STRENGTH to 12, GRADE_HIGHLIGHTS_HUE to 38)
            .with(GRADE_HIGHLIGHTS_STRENGTH to 16, GRAIN to 14),
    ),
    RICH_FILM(
        "rich_film",
        Edits().with(Curves(all = curve(0 to 4, 60 to 44, 128 to 130, 196 to 212, 255 to 251)))
            .with(VIBRANCE to 18, MIX_RED_BRIGHTNESS to -12, MIX_RED_SATURATION to 10, MIX_BLUE_HUE to -14)
            .with(MIX_BLUE_BRIGHTNESS to -16, MIX_GREEN_BRIGHTNESS to -14, MIX_YELLOW_HUE to -12)
            .with(GRADE_SHADOWS_HUE to 200, GRADE_SHADOWS_STRENGTH to 14, GRADE_HIGHLIGHTS_HUE to 40)
            .with(GRADE_HIGHLIGHTS_STRENGTH to 14, GRAIN to 18, VIGNETTE to -10),
    ),
    FADED_FILM(
        "faded_film",
        Edits().with(
            Curves(
                all = curve(0 to 40, 64 to 82, 128 to 134, 192 to 188, 255 to 232),
                blue = curve(0 to 12, 128 to 126, 255 to 236),
            ),
        ).with(SATURATION to -30, TEMPERATURE to 8, GRAIN to 24, GRAIN_SIZE to 35, VIGNETTE to -8),
    ),
    PORTRAIT(
        "portrait",
        Edits().with(Curves(all = curve(0 to 4, 64 to 70, 128 to 140, 192 to 203, 255 to 255)))
            .with(MIX_ORANGE_BRIGHTNESS to 14, MIX_ORANGE_SATURATION to -8, MIX_RED_SATURATION to -8)
            .with(MIX_GREEN_SATURATION to -18, MIX_YELLOW_SATURATION to -10, TEXTURE to -14, TEMPERATURE to 5),
    ),
    LANDSCAPE(
        "landscape",
        Edits().with(CONTRAST to 16, VIBRANCE to 30, CLARITY to 16, DEHAZE to 10)
            .with(MIX_BLUE_BRIGHTNESS to -14, MIX_BLUE_SATURATION to 14, MIX_AQUA_HUE to 12)
            .with(MIX_GREEN_SATURATION to 12, MIX_YELLOW_HUE to 12),
    ),
    NIGHT(
        "night",
        Edits().with(Curves(all = curve(0 to 0, 48 to 34, 128 to 134, 200 to 218, 255 to 255)))
            .with(TEMPERATURE to -12, VIBRANCE to 22, MIX_ORANGE_SATURATION to 12, GLOW to 16)
            .with(GRADE_SHADOWS_HUE to 235, GRADE_SHADOWS_STRENGTH to 20),
    ),
    FOOD(
        "food",
        Edits().with(Curves(all = curve(0 to 0, 64 to 68, 128 to 142, 192 to 208, 255 to 255)))
            .with(TEMPERATURE to 8, VIBRANCE to 18, MIX_ORANGE_SATURATION to 14, MIX_RED_SATURATION to 12)
            .with(MIX_YELLOW_SATURATION to 10, MIX_GREEN_HUE to -8, TEXTURE to 14),
    ),
    SOFT_MONO(
        "soft_mono",
        Edits().with(Curves(all = curve(0 to 18, 64 to 74, 128 to 138, 192 to 198, 255 to 248)))
            .with(MONO to 1, MONO_ORANGE to 18, MONO_RED to 8, GRAIN to 12)
            .with(GRADE_ALL_HUE to 35, GRADE_ALL_STRENGTH to 5),
    ),
    STRONG_MONO(
        "strong_mono",
        Edits().with(Curves(all = curve(0 to 0, 56 to 30, 128 to 128, 200 to 226, 255 to 255)))
            .with(MONO to 1, MONO_BLUE to -45, MONO_AQUA to -25, MONO_YELLOW to 20, MONO_RED to 15)
            .with(CLARITY to 22, GRAIN to 24, VIGNETTE to -14),
    ),
    ;

    companion object {
        fun find(id: String): Filter? = entries.find { it.id == id }
    }
}

/** Starting points for the colours. */
enum class Profile(override val id: String, override val edits: Edits) : Recipe {
    VIVID("vivid", Edits().with(CONTRAST to 16, VIBRANCE to 34, SATURATION to 6)),
    SOFT(
        "soft",
        Edits().with(Curves(all = curve(0 to 6, 64 to 70, 128 to 132, 192 to 192, 255 to 252)))
            .with(SATURATION to -14),
    ),
    SKIN(
        "skin",
        Edits().with(MIX_ORANGE_HUE to 6, MIX_ORANGE_SATURATION to -10, MIX_ORANGE_BRIGHTNESS to 10)
            .with(MIX_RED_HUE to 14, MIX_RED_SATURATION to -8, CONTRAST to -4),
    ),
    NATURE(
        "nature",
        Edits().with(PRIMARY_GREEN_SATURATION to 22, PRIMARY_BLUE_SATURATION to 26, PRIMARY_BLUE_HUE to -14)
            .with(CONTRAST to 10, VIBRANCE to 10),
    ),
    MONO("mono", Edits().with(Adjustment.MONO to 1, CONTRAST to 10)),
    ;

    companion object {
        fun find(id: String): Profile? = entries.find { it.id == id }
    }
}

/** The effects that a filter can add to those of the user. */
internal val EffectsInLooks = listOf(CLARITY, TEXTURE, DEHAZE, GRAIN, VIGNETTE, GLOW)

private val EffectSettings = listOf(GRAIN_SIZE to GRAIN, GRAIN_ROUGHNESS to GRAIN, GLOW_STYLE to GLOW)

/** These edits with the effects of the filter among them, for drawing. */
fun Edits.withFilterEffects(): Edits {
    val style = filter ?: return this
    val look = Filter.find(style.id)?.edits ?: return this
    val added = EffectsInLooks.fold(this) { edits, effect ->
        edits.with(effect, edits[effect] + look[effect] * style.strength / 100)
    }
    // How an effect looks is up to the filter only where the user does not use it.
    return EffectSettings.fold(added) { edits, (setting, effect) ->
        if (this[effect] == 0 && look[effect] != 0) edits.with(setting, look[setting]) else edits
    }
}

private fun curve(vararg points: Pair<Int, Int>) = Curve(points.map { (input, output) -> CurvePoint(input, output) })
