package io.github.lsk0522.gyeol.core.auto

import io.github.lsk0522.gyeol.core.edit.Adjustment
import io.github.lsk0522.gyeol.core.edit.CurvePoint
import io.github.lsk0522.gyeol.core.edit.Edits
import io.github.lsk0522.gyeol.core.edit.Picture
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CorrectionTest {
    private fun read(picture: Picture, subject: Subject = Subject.OTHER, shot: Shot = Shot()) =
        Reading.of(subject, Measures.of(picture), shot)

    private fun Reading.natural(keep: Keep = Keep()) = correction(Style.NATURAL, 400, 300, keep)

    private fun Edits.of(value: Float) = brightnessOf(value)

    @Test
    fun brightensADarkPhoto() {
        val reading = read(ramp(0f, 0.35f))
        assertTrue(reading.has(Problem.DARK))
        val edits = reading.natural()
        assertTrue(edits[Adjustment.EXPOSURE] > 50)
        assertTrue(edits.of(0.15f) > 0.25f)
        assertEquals(Adjustment.EXPOSURE, edits.answerTo(Problem.DARK))
    }

    @Test
    fun callsItLowLightWhenTheCameraStruggled() {
        assertTrue(read(ramp(0f, 0.35f), shot = Shot(iso = 1600)).has(Problem.LOW_LIGHT))
        assertTrue(read(ramp(0f, 0.35f), shot = Shot(iso = 100, seconds = 0.001f)).has(Problem.DARK))
    }

    @Test
    fun keepsTheNightDark() {
        val night = read(ramp(0f, 0.25f), Subject.NIGHT).natural()
        assertTrue(night.of(0.1f) < 0.25f, "was ${night.of(0.1f)}")
    }

    @Test
    fun holdsBackAPhotoThatIsTooBright() {
        val reading = read(grey { x, _ -> 0.45f + x / 319f * 0.6f })
        assertTrue(reading.has(Problem.BRIGHT))
        val edits = reading.natural()
        assertTrue(edits.of(0.75f) < 0.75f)
    }

    @Test
    fun whatIsBurntOutStaysWhite() {
        val burnt = grey { x, _ -> if (x < 200) 1f else 0.5f }
        assertTrue(read(burnt).natural().of(1f) > 0.93f)
    }

    @Test
    fun snowIsNotTooBright() {
        assertTrue(!read(grey { x, _ -> 0.7f + x / 319f * 0.2f }).has(Problem.BRIGHT))
    }

    @Test
    fun liftsTheDarkSideOfABacklitPhoto() {
        val reading = read(ramp(0f, 0.2f).let { dark -> picture { x, y ->
            if (y < 90) Triple(0.9f, 0.92f, 0.95f) else dark.pixels[y * 320 + x].let { Triple((it shr 16 and 255) / 255f, (it shr 8 and 255) / 255f, (it and 255) / 255f) }
        } })
        assertTrue(reading.has(Problem.BACKLIT))
        assertTrue(reading.natural()[Adjustment.SHADOWS] > 40)
    }

    @Test
    fun evensOutACastButLeavesAnEveningWarm() {
        val warm = picture { x, _ -> (0.2f + x / 319f * 0.6f).let { Triple(it, it * 0.9f, it * 0.78f) } }
        assertTrue(read(warm, Subject.INDOOR).has(Problem.WARM_CAST))
        assertTrue(read(warm, Subject.INDOOR).natural()[Adjustment.TEMPERATURE] < -10)
        assertTrue(!read(warm, Subject.LANDSCAPE).has(Problem.WARM_CAST))
    }

    @Test
    fun aBlackAndWhitePhotoGetsNoColor() {
        val reading = read(grey { x, _ -> x / 319f })
        for (style in Style.entries) {
            val edits = reading.correction(style, 400, 300)
            assertEquals(edits.curves.red, edits.curves.blue, "$style")
            assertTrue(edits[Adjustment.VIBRANCE] <= 14 && !reading.has(Problem.DULL))
        }
    }

    @Test
    fun takesOutNoise() {
        val calm = Reading.of(Subject.OTHER, Measures.of(ramp(0f, 1f)))
        val noisy = Reading.of(Subject.OTHER, Measures.of(ramp(0f, 1f), listOf(noisy(0.03f))))
        assertEquals(0, calm.natural()[Adjustment.NOISE])
        assertTrue(noisy.natural()[Adjustment.NOISE] > 20)
        assertTrue(noisy.natural()[Adjustment.SHARPEN] < calm.natural()[Adjustment.SHARPEN])
    }

    @Test
    fun theThreeStylesDiffer() {
        val reading = read(ramp(0.05f, 0.9f), Subject.LANDSCAPE)
        val all = Style.entries.map { reading.correction(it, 400, 300) }
        assertEquals(3, all.toSet().size)
        assertTrue(all[1][Adjustment.CONTRAST] > all[0][Adjustment.CONTRAST])
        assertTrue(!all[2].curves.isStraight)
    }

    @Test
    fun strengthGoesFromNothingToAll() {
        for (style in Style.entries) {
            val full = read(ramp(0f, 0.35f), Subject.PORTRAIT).correction(style, 400, 300)
            assertEquals(Edits(), full.weakened(0, 400, 300))
            assertEquals(full, full.weakened(100, 400, 300))
            assertTrue(abs(full.weakened(50, 400, 300)[Adjustment.EXPOSURE] * 2 - full[Adjustment.EXPOSURE]) <= 1)
        }
        val mood = read(ramp(0f, 1f)).correction(Style.MOOD, 400, 300)
        assertEquals(CurvePoint(0, 8), mood.weakened(50, 400, 300).curves.all.points.first())
    }

    @Test
    fun canLeaveLightAndTiltAlone() {
        val slanted = grey(640, 480) { x, y -> if (y - 240 < (x - 320) * 0.06f) 0.3f else 0.08f }
        val reading = read(slanted, Subject.LANDSCAPE)
        assertTrue(reading.has(Problem.TILTED) && reading.has(Problem.DARK))
        assertNotEquals(0, reading.natural().crop.angle)
        assertEquals(0, reading.natural(Keep(tilt = true)).crop.angle)
        assertEquals(0, reading.natural(Keep(light = true))[Adjustment.EXPOSURE])
        assertNull(reading.natural(Keep(light = true)).answerTo(Problem.DARK))
    }

    @Test
    fun everyValueStaysInReason() {
        for (subject in Subject.entries) for (style in Style.entries) for (from in 0..8 step 2) for (to in from + 1..10 step 3) {
            val edits = read(ramp(from / 10f, to / 10f), subject).correction(style, 400, 300)
            assertTrue(edits[Adjustment.EXPOSURE] in -80..180, "$subject $style $from-$to: ${edits.encode()}")
            // A brighter place never ends up darker than a dark one.
            val steps = (0..50).map { edits.of(it / 50f) }
            assertTrue(steps.zipWithNext().all { (a, b) -> b >= a - 0.004f }, "$subject $style $from-$to: $steps")
        }
    }
}
