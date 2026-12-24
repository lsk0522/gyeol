package io.github.lsk0522.gyeol.core.edit

import kotlin.math.pow

/**
 * One round of averaging neighbours that look alike.
 *
 * @property reach how far apart the neighbours are, in pixels
 * @property brightnessLimit how different two pixels may be and still count as noise, for brightness and for colour
 * @property colorEdge how different the brightness of a neighbour may be before its colour is ignored
 */
data class NoisePass(val reach: Int, val brightnessLimit: Float, val colorLimit: Float, val colorEdge: Float)

/**
 * The rounds that take the noise out, each reaching twice as far as the one before.
 *
 * @param scale how large the photo is drawn, 1 being pixel for pixel. Drawn smaller, noise has already averaged out.
 */
fun Edits.noisePasses(scale: Float): List<NoisePass> {
    val brightness = amount(Adjustment.NOISE) * 0.16f * (1.4f - 0.8f * amount(Adjustment.NOISE_DETAIL))
    val moire = amount(Adjustment.MOIRE)
    val color = maxOf(amount(Adjustment.COLOR_NOISE) * 0.25f, moire * 0.6f)
    if (brightness == 0f && color == 0f) return emptyList()
    val visible = scale.coerceAtMost(1f)
    // The patterns of cloth are wide bands of strong colour, which have to be reached across.
    val smooth = maxOf(amount(Adjustment.COLOR_NOISE_SMOOTH), if (moire > 0) 1f else 0f)
    val detail = if (moire > 0) 0f else amount(Adjustment.COLOR_NOISE_DETAIL)
    return List(if (moire > 0) NOISE_PASSES + 1 else NOISE_PASSES) { round ->
        NoisePass(
            reach = 1 shl round,
            // Keeping contrast means changing less of what is wide, which is rarely noise.
            brightnessLimit = brightness * visible * (0.6f - 0.35f * amount(Adjustment.NOISE_CONTRAST)).pow(round) + TINY,
            colorLimit = color * visible * (0.55f + 0.4f * smooth).pow(round) + TINY,
            colorEdge = 0.35f - 0.25f * detail,
        )
    }
}

private const val NOISE_PASSES = 4

/** How far from a pixel the rounds look, in pixels. */
val List<NoisePass>.reach: Int get() = sumOf { 2 * it.reach }

/** Keeps a slider at zero from dividing by zero. */
private const val TINY = 1e-4f
