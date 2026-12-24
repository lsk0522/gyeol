package io.github.lsk0522.gyeol.core.edit

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** How a still photo comes to life. */
enum class MotionKind { CLOSER, AWAY, LEFT, RIGHT, DEEP }

/**
 * A short video out of one photo.
 *
 * @property strength 0 to 100
 * @property seconds how long it is
 */
data class Motion(val kind: MotionKind = MotionKind.CLOSER, val strength: Int = 50, val seconds: Int = 5) {
    val frames: Int get() = seconds * FRAMES

    /**
     * What is seen of the photo at [part] of the way, 0 to 1.
     *
     * @property x where the middle is, 0 to 1
     * @property size how much of the photo is seen
     * @property tilt how far near things move against far ones to the side, and [lift] up and down
     */
    data class View(val x: Float, val y: Float, val size: Float, val tilt: Float = 0f, val lift: Float = 0f)

    fun at(part: Float): View {
        val go = part.coerceIn(0f, 1f)
        // Starts and stops softly.
        val eased = (1 - cos(go * PI.toFloat())) / 2
        val reach = 0.06f + 0.24f * strength / 100f
        return when (kind) {
            MotionKind.CLOSER -> View(0.5f, 0.5f, 1 - reach * eased)
            MotionKind.AWAY -> View(0.5f, 0.5f, 1 - reach * (1 - eased))
            MotionKind.LEFT -> View(0.5f + reach / 2 * (1 - 2 * eased), 0.5f, 1 - reach)
            MotionKind.RIGHT -> View(0.5f - reach / 2 * (1 - 2 * eased), 0.5f, 1 - reach)
            // Once around, so that it can go on forever.
            MotionKind.DEEP -> {
                val shift = 0.008f + 0.027f * strength / 100f
                val turn = go * 2 * PI.toFloat()
                View(0.5f, 0.5f, 1 - 2.2f * shift, shift * sin(turn), shift * 0.5f * (cos(turn) - 1) + shift * 0.5f)
            }
        }
    }

    companion object {
        const val FRAMES = 30
        val Seconds = 2..10

        /** The size of the video for a photo, whole and even as video needs it. */
        fun sizeFor(width: Int, height: Int, edge: Int = 1920): Pair<Int, Int> {
            val scale = minOf(1f, edge / maxOf(width, height).toFloat())
            fun even(length: Int) = (length * scale / 2).roundToInt().coerceAtLeast(8) * 2
            return even(width) to even(height)
        }
    }
}
