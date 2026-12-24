package io.github.lsk0522.gyeol.core.edit

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LensFixTest {
    private val lenses = LensData.read(
        """
        # A comment
        Canon	Canon EF 24-70mm f/2.8L II USM	Canon EF	1
        d 24 -0.02
        d 70 0.02
        v 24 2.8 0.8 0.1
        v 24 8 0.2 0
        Canon	Canon EF 50mm f/1.8 STM	Canon EF	1
        d 50 -0.01
        Sony	FE 24-70mm F2.8 GM	Sony E	1
        d 24 -0.05
        """.trimIndent().lineSequence(),
    )

    @Test
    fun readsTheList() {
        assertEquals(3, lenses.size)
        assertEquals("Canon EF 24-70mm f/2.8L II USM", lenses[0].fullName)
        assertEquals("Sony FE 24-70mm F2.8 GM", lenses[2].fullName)
        assertNotEquals(lenses[0].number, lenses[2].number)
    }

    @Test
    fun goesBetweenMeasurements() {
        assertEquals(0f, lenses[0].fix(47f, null)!!.bend, 1e-6f)
        assertEquals(-0.02f, lenses[0].fix(10f, null)!!.bend, 1e-6f)
        assertEquals(0.8f, lenses[0].fix(24f, 2.8f)!!.shade, 1e-6f)
        assertEquals(0.2f, lenses[0].fix(24f, 11f)!!.shade, 1e-6f)
        // The corner of a small sensor is nearer to the middle.
        assertEquals(-0.02f / 2.25f, lenses[0].fix(24f, 2.8f, 1.5f)!!.bend, 1e-6f)
    }

    @Test
    fun findsWhatCamerasCallIt() {
        assertEquals(lenses[0], LensData.find(lenses, "EF24-70mm f/2.8L II USM", 1f))
        assertEquals(lenses[1], LensData.find(lenses, "Canon EF50mm f/1.8 STM", 1.6f))
        assertEquals(lenses[2], LensData.find(lenses, "Sony FE 24-70mm F2.8 GM", null))
        assertNull(LensData.find(lenses, "samsung Galaxy S25 Ultra Rear Wide Camera", 4f))
        assertNull(LensData.find(lenses, "EF85mm f/1.8 USM", 1f))
    }

    @Test
    fun bendsAndBrightensThePhoto() {
        val edits = Edits().withLens(lenses[0], 24f, 2.8f, 1f)
        assertTrue(edits.isWarped)
        assertEquals(0.8f, edits.shade.first, 1e-6f)
        val placement = edits.with(Adjustment.WARP_FILL, 0).placement(3000, 2000)
        assertEquals(0.5f + 0.5f * (1 - 0.02f), placement.x(1f, 1f), 1e-4f)
        val off = edits.with(Adjustment.LENS_PROFILE, 0)
        assertTrue(!off.isWarped)
        assertEquals(0f to 0f, off.shade)
        assertEquals(edits, Edits.decode(edits.encode()))
    }
}
