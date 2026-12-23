package io.github.lsk0522.gyeol.core.edit

import kotlin.math.roundToInt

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
            range = LEAST_RANGE + MORE_RANGE * edits.amount(Adjustment.LENS_BLUR_RANGE),
            radius = 0.026f * edits.amount(Adjustment.LENS_BLUR),
            lights = edits.amount(Adjustment.LENS_BLUR_LIGHTS),
            shape = edits.lightShape,
        )

        private const val LEAST_RANGE = 0.02f
        private const val MORE_RANGE = 0.48f

        /**
         * The focus and the range that keep all of [subject] sharp, or null when it is nowhere.
         *
         * @param depth from 0 for the furthest place to 1 for the nearest
         */
        fun around(subject: Cover, depth: Cover): Pair<Int, Int>? {
            val near = subject.resized(depth.width, depth.height).let { same ->
                depth.values.filterIndexed { i, _ -> same.values[i] > 0.7f }.sorted()
            }
            if (near.size < depth.values.size / 500) return null
            val from = near[near.size / 20]
            val to = near[near.size - 1 - near.size / 50]
            val range = (to - from) / 2 + 0.02f
            return ((from + to) * 50).roundToInt().coerceIn(0, 100) to
                ((range - LEAST_RANGE) / MORE_RANGE * 100).roundToInt().coerceIn(5, 100)
        }
    }
}
