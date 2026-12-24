package io.github.lsk0522.gyeol.core.edit

import kotlin.math.abs
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RawToneTest {
    /** Light from nearly nothing to white, evenly spread over ten doublings. */
    private val scene = List(4096) { 2f.pow(-10 * (1 - it / 4095f)) }

    private fun counts(light: List<Float>) = IntArray(16 * RawTone.COUNTS_PER_STOP).also { counts ->
        light.forEach { counts[(log2(maxOf(it * 65535, 1f)) * RawTone.COUNTS_PER_STOP).toInt().coerceIn(counts.indices)]++ }
    }

    private fun picture(light: List<Float>) = Picture(64, 64, IntArray(4096) {
        val value = (toValue(light[it].coerceIn(0f, 1f)) * 255).roundToInt()
        (0xFF shl 24) or (value * 0x10101)
    })

    @Test
    fun findsWhatTheCameraDid() {
        val tone = RawTone.of(counts(scene), picture(scene.map { 4 * it.pow(1.3f) }))
        assertEquals(1.3f, tone.contrast, 0.05f)
        assertEquals(4f, tone.white, 0.4f)
        assertEquals(tone.white, tone.headroom)
    }

    @Test
    fun worksWithoutAFinishedPicture() {
        val tone = RawTone.of(counts(scene), null)
        val middle = tone.white * scene[2048].pow(tone.contrast)
        assertEquals(0.14f, middle, 0.02f)
        // A photo of one colour, or an empty one, must not break anything.
        for (odd in listOf(List(4096) { 0f }, List(4096) { 1f })) {
            for (finished in listOf(null, picture(odd))) {
                val plain = RawTone.of(counts(odd), finished).plain().map { it.toInt() and 0xFF }
                plain.zipWithNext { a, b -> assertTrue(b >= a) }
            }
        }
    }

    @Test
    fun bothTablesAgree() {
        val tone = RawTone(1.2f, 6f)
        val plain = tone.plain().map { it.toInt() and 0xFF }
        assertEquals(0, plain.first())
        assertEquals(255, plain.last())
        plain.zipWithNext { a, b -> assertTrue(b >= a) }
        val rolled = Exposure(0, tone.headroom)
        val fine = tone.fine()
        for (i in fine.indices step 997) {
            val value = fromHalf(fine[i])
            assertTrue(abs(toValue(rolled(toLight(value))) * 255 - plain[i]) < 0.8f, "$i: $value ${plain[i]}")
        }
        assertEquals(toValue(6f), fromHalf(fine.last()), 0.002f)
    }

    @Test
    fun darkeningBringsBackWhatWasTooBright() {
        // Two lights above white look nearly the same at first, and clearly different two stops darker.
        val before = Exposure(0, 8f)
        val after = Exposure(-200, 8f)
        assertTrue(before(4f) - before(2f) < 0.04f)
        assertTrue(after(4f) - after(2f) > 0.25f)
        for (light in listOf(0.01f, 0.3f, 0.9f, 3f, 8f)) {
            assertEquals(light, before.undo(before(light)), light * 0.01f)
        }
        assertEquals(1f, before(8f), 1e-3f)
        // Nothing changes for ordinary photos.
        assertEquals(0f, Exposure(0).rollOff)
        assertEquals(0.4f, Exposure(0).undo(0.4f), 1e-5f)
    }

    @Test
    fun halvesKeepTheirValue() {
        for (value in listOf(0f, 1f, 0.5f, 0.1f, 2.4f, 1e-5f, 3e-7f, 1000f, -0.75f)) {
            assertEquals(value, fromHalf(toHalf(value)), abs(value) / 1000 + 6e-8f)
        }
        assertEquals(65504f, fromHalf(toHalf(1e9f)))
    }

    private fun fromHalf(half: Short): Float {
        val bits = half.toInt() and 0xFFFF
        val exponent = bits shr 10 and 31
        val part = bits and 1023
        val size = if (exponent == 0) part * 2f.pow(-24) else (1 + part / 1024f) * 2f.pow(exponent - 15)
        return if (bits and 0x8000 != 0) -size else size
    }

    @Test
    fun paintedPixelsFindTheirWayBack() {
        for (headroom in listOf(1f, 3f, 12f)) {
            val plain = HeldBack.plainOfFine(headroom)
            val fine = HeldBack.fineOfPlain(headroom)
            for (byte in 0..255) assertEquals(byte, plain[fine[byte].toInt() and 0xFFFF].toInt() and 0xFF, "at $headroom")
        }
    }

    @Test
    fun aMaskKeepsWhatIsBrighterThanWhite() {
        val brighter = Exposure(100, headroom = 4f, top = 4f)
        assertEquals(4f, brighter(4f), 0.01f)
        assertEquals(0.2f, brighter(0.1f), 0.001f)
        assertEquals(3f, Exposure(0, headroom = 4f, top = 4f)(3f), 0.001f)
    }
}
