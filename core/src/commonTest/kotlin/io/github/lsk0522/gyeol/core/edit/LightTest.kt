package io.github.lsk0522.gyeol.core.edit

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LightTest {
    private fun ToneTable.column(at: Int) = List(ToneTable.SIZE) { values[it * 4 + at] }

    @Test
    fun noEditsLeaveEveryToneAlone() {
        val table = ToneTable(Edits())
        for (channel in 0..2) table.column(channel).forEachIndexed { i, value ->
            assertEquals(i / (ToneTable.SIZE - 1f), value, 1e-5f)
        }
        table.column(3).forEach { assertEquals(1f, it, 1e-4f) }
    }

    /** A brighter place must stay brighter than a darker one, whatever the sliders say. */
    @Test
    fun tonesNeverSwap() {
        val light = listOf(
            Adjustment.CONTRAST, Adjustment.WHITES, Adjustment.BLACKS, Adjustment.HIGHLIGHTS, Adjustment.SHADOWS,
        )
        for (corner in 0 until 32) {
            val edits = light.foldIndexed(Edits()) { i, edits, it -> edits.with(it, if (corner shr i and 1 == 1) 100 else -100) }
            val table = ToneTable(edits)
            table.column(0).zipWithNext { a, b -> assertTrue(b >= a - 1e-5f, "$edits") }
            val places = table.column(3).mapIndexed { i, gain -> gain * toLight(i / (ToneTable.SIZE - 1f)) }
            places.drop(5).zipWithNext { a, b -> assertTrue(b >= a - 1e-5f, "$edits") }
        }
    }

    @Test
    fun exposureRollsOffTowardsWhite() {
        val brighter = Exposure(100)
        assertEquals(0.02f, brighter(0.01f), 1e-4f)
        assertEquals(1f, brighter(1f), 1e-4f)
        assertEquals(0.25f, Exposure(-100)(0.5f), 1e-4f)
        assertEquals(0.3f, Exposure(0)(0.3f), 1e-6f)
    }

    @Test
    fun aPickedGreyBecomesGrey() {
        val balance = WhiteBalance.thatMakesGrey(0.62f, 0.5f, 0.41f)
        val (r, g, b) = balance.gains().zip(listOf(0.62f, 0.5f, 0.41f)) { gain, value -> gain * toLight(value) }
        assertTrue(abs(r - g) < 0.01f && abs(b - g) < 0.01f, "$r $g $b")
        assertEquals(WhiteBalance(0, 0), WhiteBalance.thatMakesGrey(0.5f, 0.5f, 0.5f))
        assertTrue(WhiteBalance(0, 0).gains().all { abs(it - 1) < 1e-5f })
    }

    @Test
    fun automaticBalanceCoolsAWarmPhoto() {
        val warm = Picture(8, 8, IntArray(64) { val v = 60 + it * 2; (v + 20 shl 16) or (v shl 8) or (v - 20) })
        assertTrue(WhiteBalance.automatic(warm).temperature < -5)
        val red = Picture(8, 8, IntArray(64) { 0xFF0000 })
        assertEquals(WhiteBalance(0, 0), WhiteBalance.automatic(red))
    }

    @Test
    fun surroundingsFollowAnEdgeAndSmoothTheRest() {
        // Fine stripes on both sides of one strong edge.
        val picture = Picture(200, 100, IntArray(20_000) {
            val x = it % 200
            val v = (if (x < 100) 60 else 200) + if (x % 2 == 0) 4 else -4
            (v shl 16) or (v shl 8) or v
        })
        val maps = LocalMaps.of(picture)
        fun place(x: Int): Float {
            val i = (50 * 200 + x) * 4
            val brightness = (picture.pixels[50 * 200 + x] and 0xFF) / 255f
            return maps.tones[i] * brightness + maps.tones[i + 1]
        }
        assertTrue(abs(place(20) - place(21)) < 0.006f, "stripes are smoothed")
        assertTrue(place(103) - place(96) > 0.4f, "the edge stays")
        assertEquals(60 / 255f, place(20), 0.05f)
    }

    @Test
    fun hazeIsFoundWhereEvenDarkColorsAreBright() {
        // Hazy at the top, clear with a black ground at the bottom.
        val picture = Picture(100, 100, IntArray(10_000) { if (it / 100 < 50) 0xC8D0DC else 0x203010 })
        val maps = LocalMaps.of(picture)
        fun clear(y: Int): Float {
            val pixel = picture.pixels[y * 100 + 50]
            val brightness = (RED_WEIGHT * (pixel shr 16 and 0xFF) + GREEN_WEIGHT * (pixel shr 8 and 0xFF) + BLUE_WEIGHT * (pixel and 0xFF)) / 255f
            return maps.details[(y * 100 + 50) * 4 + 2] * brightness + maps.details[(y * 100 + 50) * 4 + 3]
        }
        assertTrue(clear(10) < 0.2f, "${clear(10)}")
        assertTrue(clear(90) > 0.8f, "${clear(90)}")
        assertTrue(maps.haze[2] > maps.haze[0])
    }

    @Test
    fun oneSpikeDoesNotFlattenTheHistogram() {
        val counts = IntArray(256) { 10 }.also { it[255] = 1_000_000 }
        val heights = Histogram.heights(counts, 64)
        assertEquals(1f, heights[63])
        assertTrue(heights[10] > 0.9f)
    }
}
