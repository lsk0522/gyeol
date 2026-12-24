package io.github.lsk0522.gyeol.core.edit

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ConditionTest {
    private fun picture(value: (Int, Int) -> Float) = Picture(
        128, 128,
        IntArray(128 * 128) {
            fun part() = (value(it % 128, it / 128) * 255).roundToInt().coerceIn(0, 255)
            (part() shl 16) or (part() shl 8) or part()
        },
    )

    private fun Random.normal() = (sqrt(-2 * ln(1 - nextDouble())) * cos(2 * PI * nextDouble())).toFloat()

    @Test
    fun measuresNoise() {
        for (amount in listOf(0.02f, 0.06f, 0.12f)) {
            val random = Random(3)
            // Half of it is full of detail, which must not count.
            val found = noiseIn(listOf(picture { x, y ->
                (if (x < 64) 0.3f + 0.002f * y else (x * 7 + y * 13) % 10 / 10f) + amount * random.normal()
            }))
            assertEquals(amount, found, amount * 0.25f)
        }
        assertTrue(noiseIn(listOf(picture { x, _ -> 0.2f + x * 0.004f })) < 0.004f)
    }

    @Test
    fun measuresBlur() {
        for (radius in listOf(1f, 2f, 3f)) {
            val found = blurIn(listOf(picture { x, _ ->
                // Three smeared edges.
                (1..3).fold(0.2f) { sum, edge -> sum + 0.2f / (1 + exp(-1.7f * (x - edge * 32) / radius)) }
            }))!!
            assertEquals(radius, found, 0.35f * radius)
        }
        assertNull(blurIn(listOf(picture { _, _ -> 0.5f })))
    }
}
