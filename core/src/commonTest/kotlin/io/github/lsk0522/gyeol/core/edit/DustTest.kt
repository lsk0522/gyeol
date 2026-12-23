package io.github.lsk0522.gyeol.core.edit

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DustTest {
    private val dust = listOf(Triple(200, 120, 12f), Triple(700, 200, 6f), Triple(1300, 90, 16f), Triple(1000, 330, 8f))

    /** A sky with grain above a wall with a pattern and some birds. */
    private fun photo(spots: List<Triple<Int, Int, Float>>): Picture {
        val random = Random(3)
        return Picture(1600, 900, IntArray(1600 * 900) { i ->
            val x = i % 1600
            val y = i / 1600
            var level = if (y < 450) 150 + 60f * y / 450 + 15f * x / 1600 else 120 + 40 * sin(x / 7f) * sin(y / 9f)
            for ((left, top, size) in spots) {
                val away = (((x - left) * (x - left) + (y - top) * (y - top)) / (size * size))
                level *= 1 - 0.09f * exp(-away * away)
            }
            // Birds are dark all through.
            if (abs(x - 450) + abs(y - 250) * 3 < 9 || abs(x - 520) < 14 && abs(y - 230) < 3) level = 30f
            level += (random.nextFloat() - 0.5f) * 6
            val value = level.toInt().coerceIn(0, 255)
            (0xFF shl 24) or (value shl 16) or (value shl 8) or value
        })
    }

    @Test
    fun findsTheSpotsInTheSky() {
        val found = photo(dust).dust(0.5f)
        for ((x, y, size) in dust) {
            val spot = found.find { abs(it.points[0].x * 1600 - x) < size && abs(it.points[0].y * 900 - y) < size }
            assertTrue(spot != null && spot.radius / SIZE_STEPS * 1600 > size, "nothing at $x, $y among $found")
        }
        assertEquals(dust.size, found.size, "$found")
    }

    @Test
    fun leavesCleanPhotosAlone() = assertEquals(emptyList(), photo(emptyList()).dust(1f))

    @Test
    fun faintSpotsNeedMoreStrength() = assertTrue(photo(dust).dust(0f).size < dust.size)
}
