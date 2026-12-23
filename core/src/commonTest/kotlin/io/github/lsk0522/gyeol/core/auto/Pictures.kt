package io.github.lsk0522.gyeol.core.auto

import io.github.lsk0522.gyeol.core.edit.Picture
import kotlin.math.roundToInt
import kotlin.random.Random

/** A picture from brightnesses, or colours, of 0 to 1 for each place. */
internal fun picture(width: Int = 320, height: Int = 240, color: (Int, Int) -> Triple<Float, Float, Float>): Picture =
    Picture(width, height, IntArray(width * height) { i ->
        val (r, g, b) = color(i % width, i / width)
        fun part(value: Float) = (value * 255).roundToInt().coerceIn(0, 255)
        (0xFF shl 24) or (part(r) shl 16) or (part(g) shl 8) or part(b)
    })

internal fun grey(width: Int = 320, height: Int = 240, brightness: (Int, Int) -> Float): Picture =
    picture(width, height) { x, y -> brightness(x, y).let { Triple(it, it, it) } }

/** Every brightness between [from] and [to] equally often, with some colour. */
internal fun ramp(from: Float, to: Float): Picture = picture { x, y ->
    val value = from + (to - from) * x / 319f
    if (y / 40 % 2 == 0) Triple(value, value * 0.7f, value * 0.6f) else Triple(value * 0.6f, value * 0.8f, value)
}

internal fun noisy(amount: Float): Picture {
    val random = Random(7)
    // Six dice add up to nearly the bell curve of real noise.
    return grey(256, 256) { _, _ -> 0.5f + ((1..6).sumOf { random.nextDouble() } - 3).toFloat() * 1.414f * amount }
}
