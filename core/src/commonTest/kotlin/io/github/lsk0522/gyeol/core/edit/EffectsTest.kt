package io.github.lsk0522.gyeol.core.edit

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EffectsTest {
    /** One white dot on black, a little right of the middle. */
    private val dot = Picture(96, 64, IntArray(96 * 64) { if (it % 96 in 58..61 && it / 96 in 30..33) 0xFFFFFF else 0 })

    private fun glow(vararg values: Pair<Adjustment, Int>, crop: Crop = Crop()) =
        GlowMap.of(dot, Edits().with(Adjustment.GLOW, 50).with(*values).with(crop))

    private fun GlowMap.at(x: Int, y: Int, channel: Int = 1) = light[(y * width + x) * 3 + channel]

    @Test
    fun lightSpreadsAndFades() {
        val soft = glow()
        assertTrue(soft.at(60, 32) > soft.at(66, 32) && soft.at(66, 32) > soft.at(80, 32))
        assertEquals(0f, soft.at(2, 2), 1e-3f)
        assertTrue(glow(Adjustment.GLOW_SPREAD to 100).at(72, 32) > glow(Adjustment.GLOW_SPREAD to 0).at(72, 32))
    }

    @Test
    fun warmthAndFilmTintTheLight() {
        val warm = glow(Adjustment.GLOW_WARMTH to 100)
        assertTrue(warm.at(64, 32, 0) > warm.at(64, 32, 2) * 1.5f)
        val film = glow(Adjustment.GLOW_STYLE to GlowStyle.HALO.ordinal)
        assertTrue(film.at(63, 32, 0) > film.at(63, 32, 2) * 5)
    }

    @Test
    fun raysFollowTheirAngleOnATurnedPhotoToo() {
        val rays = Adjustment.GLOW_STYLE to GlowStyle.RAYS.ordinal
        val flat = glow(rays)
        assertTrue(flat.at(75, 32) > flat.at(60, 47) * 5)
        val steep = glow(rays, Adjustment.GLOW_ANGLE to 90)
        assertTrue(steep.at(60, 47) > steep.at(75, 32) * 5)
        // On a photo lying on its side, level rays run up and down the photo itself.
        val turned = glow(rays, crop = Crop(turns = 1))
        assertTrue(turned.at(60, 47) > turned.at(75, 32) * 5)
    }

    @Test
    fun onlyWhatShapesTheGlowCounts() {
        val edits = Edits().with(Adjustment.GLOW to 50, Adjustment.GLOW_SPREAD to 70)
        assertEquals(GlowMap.settings(edits), GlowMap.settings(edits.with(Adjustment.GLOW to 10, Adjustment.TINT to 5)))
    }

    @Test
    fun regionsMoveOnlyTheirPartOfTheTones() {
        fun tone(edits: Edits, step: Int) = ToneTable(edits).values[step * 4]
        val plain = Edits()
        val shadows = plain.with(Adjustment.ZONE_SHADOWS, 100)
        assertTrue(tone(shadows, 200) > tone(plain, 200) + 0.05f)
        assertEquals(tone(plain, 900), tone(shadows, 900), 1e-3f)
        assertEquals(0f, tone(shadows, 0), 1e-3f)
        val wild = plain.with(
            Adjustment.ZONE_SHADOWS to 100, Adjustment.ZONE_DARKS to -100, Adjustment.ZONE_LIGHTS to 100, Adjustment.ZONE_HIGHLIGHTS to -100,
        )
        assertTrue((1 until ToneTable.SIZE).all { tone(wild, it) >= tone(wild, it - 1) })
    }

    @Test
    fun theScopeTellsColoursApart() {
        fun place(color: Int) = Vectorscope.of(Picture(1, 1, intArrayOf(color))).counts.indexOf(1).let { it % Vectorscope.SIZE to it / Vectorscope.SIZE }
        val (greyX, greyY) = place(0x808080)
        assertEquals(Vectorscope.SIZE / 2 to Vectorscope.SIZE / 2, greyX to greyY)
        assertTrue(place(0xFF0000).second < greyY - 10)
        assertTrue(place(0x0000FF).first > greyX + 10)
    }
}
