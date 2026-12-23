package io.github.lsk0522.gyeol.core.edit

/**
 * What lights that are out of focus look like. The order is that of the values of [Adjustment.LENS_BLUR_SHAPE] and of
 * the numbers in lens_blur.frag, so it must never change.
 */
enum class LightShape { CIRCLE, BUBBLE, PENTAGON, RING, CAT_EYE, OVAL }

val Edits.lightShape: LightShape get() = LightShape.entries[this[Adjustment.LENS_BLUR_SHAPE]]

/**
 * The part of the depth that is sharp, on both sides of [focus], and how large the discs of light get.
 *
 * @property radius of the largest disc, measured against the longer side of the photo
 */
data class LensBlur(val focus: Float, val range: Float, val radius: Float, val lights: Float, val shape: LightShape) {
    companion object {
        /** Null when nothing is blurred. */
        fun of(edits: Edits): LensBlur? = if (!edits.blursLens) null else LensBlur(
            focus = edits.amount(Adjustment.LENS_BLUR_FOCUS),
            range = 0.02f + 0.48f * edits.amount(Adjustment.LENS_BLUR_RANGE),
            radius = 0.026f * edits.amount(Adjustment.LENS_BLUR),
            lights = edits.amount(Adjustment.LENS_BLUR_LIGHTS),
            shape = edits.lightShape,
        )
    }
}
