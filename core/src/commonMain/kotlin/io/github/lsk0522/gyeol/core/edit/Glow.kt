package io.github.lsk0522.gyeol.core.edit

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/** How light spills over. The order is that of the values of [Adjustment.GLOW_STYLE], so it must never change. */
enum class GlowStyle(val hasRays: Boolean = false) { SOFT, DREAM, RAYS(hasRays = true), STAR(hasRays = true), HALO }

val Edits.glowStyle: GlowStyle get() = GlowStyle.entries[this[Adjustment.GLOW_STYLE]]

/**
 * The light that spills from the bright places of a photo, to be added to it. Lies over the whole photo.
 *
 * It is worked out on a small copy, so it is the same for the screen and the saved photo.
 *
 * @property light red, green and blue for each place, row by row
 */
class GlowMap private constructor(val width: Int, val height: Int, val light: FloatArray) {
    companion object {
        /** What a map depends on, apart from the photo. */
        fun settings(edits: Edits): Edits =
            edits.keeping { it in Adjustment.GLOW_STYLE..Adjustment.GLOW_SOFTNESS }
                .withProfile(null).withFilter(null).with(emptyList()).with(edits.crop.let {
                    Crop(turns = it.turns, mirrored = it.mirrored, upsideDown = it.upsideDown)
                })

        fun of(picture: Picture, edits: Edits): GlowMap {
            val shrink = minOf(1f, EDGE / maxOf(picture.width, picture.height))
            val small = picture.shrunk(
                (picture.width * shrink).roundToInt().coerceAtLeast(1),
                (picture.height * shrink).roundToInt().coerceAtLeast(1),
            )
            val style = edits.glowStyle
            val longest = maxOf(small.width, small.height)
            val spread = edits.amount(Adjustment.GLOW_SPREAD)
            val softness = edits.amount(Adjustment.GLOW_SOFTNESS)
            val source = bright(small, edits.amount(Adjustment.GLOW_RANGE), style)
            val field = Field(small.width, small.height)
            val light = when (style) {
                GlowStyle.SOFT, GlowStyle.DREAM -> {
                    val wide = field.blurred(source, longest * (0.012f + 0.09f * spread))
                    val near = field.blurred(source, longest * (0.004f + 0.025f * spread))
                    FloatArray(source.size) { near[it] + (wide[it] - near[it]) * (0.25f + 0.7f * softness) }
                }
                GlowStyle.HALO -> {
                    val near = field.blurred(source, longest * (0.004f + 0.03f * spread) * (0.6f + 0.8f * softness))
                    // Film glows red around lights, where they shine through and come back from behind it.
                    FloatArray(source.size) { near[it - it % 3] * HaloTint(it % 3) }
                }
                GlowStyle.RAYS, GlowStyle.STAR -> {
                    val angle = edits[Adjustment.GLOW_ANGLE] * PI.toFloat() / 180
                    val reach = longest * (0.04f + 0.3f * spread)
                    val (x, y) = edits.crop.seenDirection(cos(angle), sin(angle))
                    // Large bright places would only smear. Rays come from what stands out of them.
                    val around = field.blurred(source, longest * 0.012f)
                    val points = FloatArray(source.size) { (source[it] - 0.8f * around[it]).coerceAtLeast(0f) }
                    var rays = field.streaks(points, x, y, reach)
                    if (style == GlowStyle.STAR) {
                        val (acrossX, acrossY) = edits.crop.seenDirection(-sin(angle), cos(angle))
                        val across = field.streaks(points, acrossX, acrossY, reach)
                        rays = FloatArray(rays.size) { maxOf(rays[it], across[it]) }
                    }
                    field.blurred(rays, longest * (0.0008f + 0.006f * softness))
                }
            }
            val warmth = edits.amount(Adjustment.GLOW_WARMTH)
            val strength = style.strength
            for (i in light.indices) {
                light[i] *= strength * when (i % 3) { 0 -> 1 + 0.35f * warmth; 1 -> 1f; else -> 1 - 0.5f * warmth }
            }
            return GlowMap(small.width, small.height, light)
        }

        private const val EDGE = 384f

        private val GlowStyle.strength
            get() = when (this) {
                GlowStyle.SOFT -> 1.1f
                GlowStyle.DREAM -> 1.3f
                GlowStyle.RAYS, GlowStyle.STAR -> 3.5f
                GlowStyle.HALO -> 1.5f
            }

        private fun HaloTint(channel: Int) = when (channel) { 0 -> 1f; 1 -> 0.28f; else -> 0.08f }

        /** The light of the places that are bright enough, and none of the others. */
        private fun bright(picture: Picture, range: Float, style: GlowStyle): FloatArray {
            val start = 0.95f - 0.75f * range
            val light = FloatArray(picture.pixels.size * 3)
            for ((i, pixel) in picture.pixels.withIndex()) {
                val r = (pixel shr 16 and 0xFF) / 255f
                val g = (pixel shr 8 and 0xFF) / 255f
                val b = (pixel and 0xFF) / 255f
                // Coloured lights are bright too, although only one of their colours is.
                val level = 0.5f * maxOf(r, g, b) + 0.5f * (RED_WEIGHT * r + GREEN_WEIGHT * g + BLUE_WEIGHT * b)
                val counts = smooth(start - 0.15f, start + 0.1f, level)
                val part = if (style == GlowStyle.DREAM) 0.5f + 0.5f * counts else counts
                light[i * 3] = part * toLight(r)
                light[i * 3 + 1] = part * toLight(g)
                light[i * 3 + 2] = part * toLight(b)
            }
            return light
        }

        /** The direction on the photo of one on the turned and mirrored picture. */
        private fun Crop.seenDirection(x: Float, y: Float): Pair<Float, Float> {
            // On a square, so that directions keep their angles.
            val turn = Crop(turns = turns, mirrored = mirrored, upsideDown = upsideDown).placement(1000, 1000)
            return turn.a * x + turn.b * y to turn.d * x + turn.e * y
        }
    }

    /** Pictures with three numbers for each place. */
    private class Field(private val width: Int, private val height: Int) {

        /** Three averages over squares come very close to a real blur. */
        fun blurred(values: FloatArray, sigma: Float): FloatArray {
            val radius = (sigma * 1.0f).roundToInt()
            if (radius < 1) return values
            var now = values
            repeat(3) { now = averaged(averaged(now, radius, width, height, 3, width * 3), radius, height, width, width * 3, 3) }
            return now
        }

        /** Slides along lines of [length] places that are [step] numbers apart. Beyond the edge it is as at the edge. */
        private fun averaged(from: FloatArray, radius: Int, length: Int, lines: Int, step: Int, nextLine: Int): FloatArray {
            val to = FloatArray(from.size)
            val share = 1f / (2 * radius + 1)
            for (line in 0 until lines) for (channel in 0..2) {
                val start = line * nextLine + channel
                fun value(at: Int) = from[start + at.coerceIn(0, length - 1) * step]
                var sum = 0f
                for (at in -radius..radius) sum += value(at)
                for (at in 0 until length) {
                    to[start + at * step] = sum * share
                    sum += value(at + radius + 1) - value(at - radius)
                }
            }
            return to
        }

        /** Draws every light out to both sides, fading within about [reach] places. */
        fun streaks(values: FloatArray, x: Float, y: Float, reach: Float): FloatArray {
            val one = streak(values, x, y, reach)
            val other = streak(values, -x, -y, reach)
            return FloatArray(values.size) { (one[it] + other[it]) / 2 }
        }

        /** Each round reaches four times as far as the one before (Kawase, "Frame Buffer Postprocessing Effects"). */
        private fun streak(values: FloatArray, x: Float, y: Float, reach: Float): FloatArray {
            val fade = 0.03f.pow(1 / reach.coerceAtLeast(1f))
            var now = values
            var step = 1
            while (step < reach) {
                val from = now
                val weights = FloatArray(4) { fade.pow(step * it) }
                val total = weights.sum()
                val to = FloatArray(from.size)
                for (row in 0 until height) for (column in 0 until width) {
                    val i = (row * width + column) * 3
                    for (part in 0..3) add(from, column + x * step * part, row + y * step * part, weights[part] / total, to, i)
                }
                now = to
                step *= 4
            }
            return now
        }

        private fun add(from: FloatArray, x: Float, y: Float, weight: Float, to: FloatArray, at: Int) {
            val left = floor(x).toInt()
            val top = floor(y).toInt()
            for (dy in 0..1) for (dx in 0..1) {
                val column = left + dx
                val row = top + dy
                // No light comes from outside of the photo.
                if (column !in 0 until width || row !in 0 until height) continue
                val part = weight * (if (dx == 0) 1 - (x - left) else x - left) * (if (dy == 0) 1 - (y - top) else y - top)
                val i = (row * width + column) * 3
                for (channel in 0..2) to[at + channel] += part * from[i + channel]
            }
        }
    }
}
