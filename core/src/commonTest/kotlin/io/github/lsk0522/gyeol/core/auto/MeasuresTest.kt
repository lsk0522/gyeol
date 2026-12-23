package io.github.lsk0522.gyeol.core.auto

import io.github.lsk0522.gyeol.core.edit.Picture
import kotlin.math.PI
import kotlin.math.tan
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MeasuresTest {
    @Test
    fun findsThePartsOfTheBrightness() {
        val m = Measures.of(ramp(0f, 1f))
        assertTrue(m.brightnessAt(0.05f) < 0.1f)
        assertTrue(m.brightnessAt(0.5f) in 0.3f..0.5f)
        assertEquals(0.5f, m.partBelow(m.brightnessAt(0.5f)), 0.02f)
        assertEquals(1f, m.partBelow(1.1f))
    }

    @Test
    fun followsAChangeOfBrightness() {
        val m = Measures.of(grey { _, _ -> 0.4f }).mapped { it / 2 }
        assertEquals(0.2f, m.brightnessAt(0.5f), 0.01f)
    }

    @Test
    fun greyHasNoColor() {
        assertEquals(0f, Measures.of(grey { x, _ -> x / 319f }).color, 0.001f)
        assertTrue(Measures.of(ramp(0.2f, 0.9f)).color > 0.1f)
    }

    @Test
    fun measuresNoise() {
        for (amount in listOf(0.01f, 0.03f)) {
            val measured = Measures.of(grey { _, _ -> 0.5f }, listOf(noisy(amount))).noise
            assertEquals(amount, measured, amount * 0.3f)
        }
    }

    @Test
    fun theCalmestPieceDecidesTheNoise() {
        assertEquals(0f, Measures.of(grey { _, _ -> 0.5f }, listOf(noisy(0.05f), grey(256, 256) { _, _ -> 0.5f })).noise, 0.001f)
    }

    @Test
    fun aBlurredPhotoHasMoreBlur() {
        val sharp = grey { x, y -> if ((x / 23 + y / 23) % 2 == 0) 0.2f else 0.8f }
        assertTrue(Measures.of(sharp).blur < 0.35f)
        assertTrue(Measures.of(blurred(sharp, 4)).blur > 0.5f)
        assertEquals(0f, Measures.of(grey { _, _ -> 0.5f }).blur, "Nothing to judge")
    }

    @Test
    fun levelsAHorizon() {
        for (degrees in listOf(-3, 0, 4)) {
            // The horizon runs down to the right for positive degrees, so the photo has to turn back.
            val slope = tan(degrees * PI / 180).toFloat()
            val photo = grey(640, 480) { x, y -> if (y - 240 < (x - 320) * slope) 0.8f else 0.3f }
            assertEquals(-degrees * 10f, Measures.of(photo).tilt.toFloat(), 5f, "$degrees degrees")
        }
    }

    @Test
    fun findsNoTiltInAPlainPhoto() {
        assertEquals(0, Measures.of(grey { _, _ -> 0.5f }).tilt)
        assertEquals(0, Measures.of(noisy(0.1f)).tilt)
    }

    @Test
    fun readsTheBrightnessOfTheLargestFace() {
        val photo = grey { x, _ -> if (x < 160) 0.2f else 0.9f }
        val large = Face(0.05f, 0.1f, 0.4f, 0.6f, 0.9f)
        val small = Face(0.7f, 0.1f, 0.8f, 0.2f, 0.9f)
        assertEquals(0.2f, Measures.of(photo, faces = listOf(small, large)).face!!, 0.01f)
    }

    private fun blurred(picture: Picture, radius: Int): Picture = grey(picture.width, picture.height) { x, y ->
        var sum = 0
        var count = 0
        for (dy in -radius..radius) for (dx in -radius..radius) {
            sum += picture.pixels[(y + dy).coerceIn(0, picture.height - 1) * picture.width + (x + dx).coerceIn(0, picture.width - 1)] and 0xFF
            count++
        }
        sum / 255f / count
    }
}
