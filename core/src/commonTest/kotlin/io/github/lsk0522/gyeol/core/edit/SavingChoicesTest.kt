package io.github.lsk0522.gyeol.core.edit

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SavingChoicesTest {
    @Test
    fun keepsAWatermark() {
        val mark = Watermark(true, "나, 2026", 3, 40, 80)
        assertEquals(mark, Watermark.decode(mark.encode()))
        assertEquals(Watermark(), Watermark.decode(""))
        assertEquals(Watermark(isOn = true, text = "a"), Watermark.decode("1,12,x,,a").copy(size = 30, strength = 60))
    }

    @Test
    fun placesAWatermarkInside() {
        for (place in 0..8) {
            val (left, top) = Watermark(place = place).start(1000, 500, 200f, 50f)
            assertTrue(left in 0f..800f && top in 0f..450f, "place $place is at $left, $top")
        }
        assertEquals(400f to 225f, Watermark(place = 4).start(1000, 500, 200f, 50f))
    }

    @Test
    fun brightensOnlyWhatIsBright() {
        assertNull(HdrGain.of(Edits()))
        val gain = HdrGain.of(Edits().with(Adjustment.HDR to 1, Adjustment.HDR_AMOUNT to 100))!!
        assertEquals(4f, gain.peak)
        assertEquals(0, gain.at(0.5f))
        assertEquals(255, gain.at(1f))
        assertTrue(gain.at(0.9f) in 1..254)
        // Paper is not the sun.
        assertTrue(gain.at(1f, beyond = 1f) < gain.at(1f, beyond = 4f))
        // What the phone knew about dark places with lights stays.
        assertEquals(128, gain.at(0.2f, before = 2f), "half of the way to four times as bright")
    }
}
