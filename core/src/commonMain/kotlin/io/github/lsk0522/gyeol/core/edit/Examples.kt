package io.github.lsk0522.gyeol.core.edit

/**
 * Values of [adjustment] that show what it does, from low to high.
 *
 * They are far apart, but not so far that a photo turns all black or white.
 */
fun examplesOf(adjustment: Adjustment): List<Int> {
    val range = adjustment.range
    return when {
        adjustment == Adjustment.EXPOSURE -> listOf(-150, 0, 150)
        range.last == 1 -> listOf(0, 1)
        range.last == 359 -> listOf(30, 130, 220)
        adjustment.default == range.first -> listOf(range.first, range.last * 4 / 10, range.last * 8 / 10)
        else -> listOf(
            adjustment.default - (adjustment.default - range.first) * 7 / 10,
            adjustment.default,
            adjustment.default + (range.last - adjustment.default) * 7 / 10,
        )
    }
}

/** These edits with [value], and with what that value needs in order to do anything. */
fun Edits.exampleWith(adjustment: Adjustment, value: Int): Edits {
    val (needed, amount) = Needs[adjustment] ?: return with(adjustment, value)
    val ready = if (this[needed] == needed.default) with(needed, amount) else this
    return ready.with(adjustment, value)
}

/** Values that only shape what another one does. */
private val Needs: Map<Adjustment, Pair<Adjustment, Int>> = buildMap {
    fun need(needed: Adjustment, amount: Int, vararg shaping: Adjustment) = shaping.forEach { put(it, needed to amount) }
    need(Adjustment.SHARPEN, 80, Adjustment.SHARPEN_RADIUS, Adjustment.SHARPEN_DETAIL, Adjustment.SHARPEN_MASK)
    need(Adjustment.NOISE, 70, Adjustment.NOISE_DETAIL, Adjustment.NOISE_CONTRAST)
    need(Adjustment.COLOR_NOISE, 70, Adjustment.COLOR_NOISE_DETAIL, Adjustment.COLOR_NOISE_SMOOTH)
    need(
        Adjustment.MONO, 1, Adjustment.MONO_RED, Adjustment.MONO_ORANGE, Adjustment.MONO_YELLOW, Adjustment.MONO_GREEN,
        Adjustment.MONO_AQUA, Adjustment.MONO_BLUE, Adjustment.MONO_PURPLE, Adjustment.MONO_MAGENTA,
    )
    need(Adjustment.GRADE_SHADOWS_STRENGTH, 60, Adjustment.GRADE_SHADOWS_HUE, Adjustment.GRADE_BLENDING, Adjustment.GRADE_BALANCE)
    need(Adjustment.GRADE_MIDDLE_STRENGTH, 60, Adjustment.GRADE_MIDDLE_HUE)
    need(Adjustment.GRADE_HIGHLIGHTS_STRENGTH, 60, Adjustment.GRADE_HIGHLIGHTS_HUE)
    need(Adjustment.GRADE_ALL_STRENGTH, 60, Adjustment.GRADE_ALL_HUE)
    need(
        Adjustment.VIGNETTE, -70, Adjustment.VIGNETTE_MIDDLE, Adjustment.VIGNETTE_ROUNDNESS,
        Adjustment.VIGNETTE_FEATHER, Adjustment.VIGNETTE_HIGHLIGHTS,
    )
    need(Adjustment.GRAIN, 70, Adjustment.GRAIN_SIZE, Adjustment.GRAIN_ROUGHNESS)
    need(
        Adjustment.GLOW, 70, Adjustment.GLOW_STYLE, Adjustment.GLOW_RANGE, Adjustment.GLOW_SPREAD,
        Adjustment.GLOW_WARMTH, Adjustment.GLOW_ANGLE, Adjustment.GLOW_SOFTNESS,
    )
    need(
        Adjustment.LENS_BLUR, 70, Adjustment.LENS_BLUR_SHAPE, Adjustment.LENS_BLUR_FOCUS, Adjustment.LENS_BLUR_RANGE,
        Adjustment.LENS_BLUR_LIGHTS,
    )
    need(Adjustment.DEFRINGE_PURPLE, 70, Adjustment.DEFRINGE_PURPLE_RANGE)
    need(Adjustment.DEFRINGE_GREEN, 70, Adjustment.DEFRINGE_GREEN_RANGE)
}
