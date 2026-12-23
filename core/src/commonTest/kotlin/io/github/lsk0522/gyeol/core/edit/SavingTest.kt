package io.github.lsk0522.gyeol.core.edit

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SavingTest {
    @Test
    fun sizesNeverGrow() {
        assertEquals(4000 to 3000, SaveOptions().savedSize(4000, 3000))
        assertEquals(2000 to 1500, SaveOptions(size = SaveSize.HALF).savedSize(4000, 3000))
        assertEquals(1536 to 2048, SaveOptions(size = SaveSize.SOCIAL).savedSize(3000, 4000))
        assertEquals(800 to 600, SaveOptions(size = SaveSize.SOCIAL).savedSize(800, 600))
        assertEquals(1 to 1, SaveOptions(size = SaveSize.HALF).savedSize(1, 1))
    }

    @Test
    fun theEstimateFollowsQualityAndSize() {
        fun bytes(options: SaveOptions) = options.estimatedBytes(4_000_000, 12_000_000, 4000, 3000)
        assertEquals(4_000_000.0, bytes(SaveOptions())!!.toDouble(), 2.0)
        assertTrue(bytes(SaveOptions(quality = SaveQuality.SMALL))!! < bytes(SaveOptions(quality = SaveQuality.MEDIUM))!!)
        assertEquals(1_000_000.0, bytes(SaveOptions(size = SaveSize.HALF))!!.toDouble(), 2.0)
        assertNull(bytes(SaveOptions(format = SaveFormat.PNG)))
        assertNull(SaveOptions().estimatedBytes(0, 12_000_000, 4000, 3000))
    }

    @Test
    fun noiseIsLeftAloneUntilASliderMoves() {
        assertTrue(Edits().with(Adjustment.NOISE_DETAIL, 90).noisePasses(1f).isEmpty())
        val passes = Edits().with(Adjustment.NOISE, 50).noisePasses(1f)
        assertEquals(listOf(1, 2, 4, 8), passes.map { it.reach })
        assertTrue(passes.zipWithNext().all { (near, far) -> far.brightnessLimit < near.brightnessLimit })
    }

    @Test
    fun aSmallerPictureNeedsLessNoiseReduction() {
        val edits = Edits().with(Adjustment.NOISE, 50).with(Adjustment.COLOR_NOISE, 50)
        val full = edits.noisePasses(1f).first()
        val small = edits.noisePasses(0.25f).first()
        assertTrue(small.brightnessLimit < full.brightnessLimit && small.colorLimit < full.colorLimit)
        assertEquals(full, edits.noisePasses(3f).first())
    }
}
