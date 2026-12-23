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
    val color = amount(Adjustment.COLOR_NOISE) * 0.25f
    if (brightness == 0f && color == 0f) return emptyList()
    val visible = scale.coerceAtMost(1f)
    return List(NOISE_PASSES) { round ->
        NoisePass(
            reach = 1 shl round,
            // Keeping contrast means changing less of what is wide, which is rarely noise.
            brightnessLimit = brightness * visible * (0.6f - 0.35f * amount(Adjustment.NOISE_CONTRAST)).pow(round) + TINY,
            colorLimit = color * visible * (0.55f + 0.4f * amount(Adjustment.COLOR_NOISE_SMOOTH)).pow(round) + TINY,
            colorEdge = 0.35f - 0.25f * amount(Adjustment.COLOR_NOISE_DETAIL),
        )
    }
}

private const val NOISE_PASSES = 4

/** Keeps a slider at zero from dividing by zero. */
private const val TINY = 1e-4f
