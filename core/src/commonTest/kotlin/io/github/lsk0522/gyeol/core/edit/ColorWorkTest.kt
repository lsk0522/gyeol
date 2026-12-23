package io.github.lsk0522.gyeol.core.edit

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ColorWorkTest {
    private val red = floatArrayOf(0.8f, 0.2f, 0.2f)
    private val blue = floatArrayOf(0.2f, 0.35f, 0.8f)
    private val grey = floatArrayOf(0.5f, 0.5f, 0.5f)

    private fun look(edits: Edits, color: FloatArray, files: (String) -> ColorCube? = { null }) =
        color.copyOf().also { ColorTables(files).of(edits).apply(it) }

    private fun brightness(color: FloatArray) = RED_WEIGHT * color[0] + GREEN_WEIGHT * color[1] + BLUE_WEIGHT * color[2]

    private fun hue(color: FloatArray) = Oklab.ofLight(toLight(color[0]), toLight(color[1]), toLight(color[2])).hue

    private fun strength(color: FloatArray) = Oklab.ofLight(toLight(color[0]), toLight(color[1]), toLight(color[2])).strength

    private fun assertNear(expected: FloatArray, actual: FloatArray, within: Float) = expected.zip(actual.toList()).forEach { (a, b) ->
        assertTrue(abs(a - b) <= within, "${expected.toList()} is not ${actual.toList()}")
    }

    @Test
    fun oklabGoesThereAndBack() {
        for (color in listOf(red, blue, grey, floatArrayOf(0f, 1f, 0.3f))) {
            assertNear(color, Oklab.ofLight(color[0], color[1], color[2]).toLight(), 1e-3f)
        }
        assertEquals(29f, Oklab.ofLight(1f, 0f, 0f).hue, 1f)
    }

    @Test
    fun onlyTheChosenColourChanges() {
        val edits = Edits().with(Adjustment.MIX_BLUE_SATURATION to -100, Adjustment.MIX_BLUE_BRIGHTNESS to -50)
        assertNear(red, look(edits, red), 0.01f)
        assertNear(grey, look(edits, grey), 0.01f)
        val changed = look(edits, blue)
        assertTrue(strength(changed) < strength(blue) * 0.35f)
        assertTrue(brightness(changed) < brightness(blue))
        assertTrue(hue(look(Edits().with(Adjustment.MIX_RED_HUE, 100), red)) > hue(red) + 15)
    }

    @Test
    fun everyColourHasABand() {
        assertEquals(HueBand.RED, HueBand.of(0.8f, 0.1f, 0.1f))
        assertEquals(HueBand.YELLOW, HueBand.of(0.9f, 0.85f, 0.1f))
        assertEquals(HueBand.GREEN, HueBand.of(0.1f, 0.7f, 0.1f))
        assertEquals(HueBand.BLUE, HueBand.of(0.2f, 0.4f, 0.9f))
        assertNull(HueBand.of(0.5f, 0.5f, 0.5f))
    }

    @Test
    fun aPickedColourLeavesOthersAlone() {
        val picked = PickedColor(0xCC3333, hue = 40, brightness = 30, range = 30)
        val edits = Edits().with(listOf(picked))
        assertTrue(hue(look(edits, red)) > hue(red) + 10)
        assertNear(blue, look(edits, blue), 0.01f)
        assertEquals(edits, Edits.decode(edits.encode()))
        assertEquals(PickedColor.LIMIT, Edits().with(List(20) { picked }).pickedColors.size)
    }

    @Test
    fun pickingFollowsWhatWasDoneBefore() {
        assertEquals(0xCC3333, Edits().whenPicked(0.8f, 0.2f, 0.2f) { null })
        val darker = Edits().with(Adjustment.EXPOSURE to -200, Adjustment.MONO to 1).whenPicked(0.8f, 0.2f, 0.2f) { null }
        val (r, g, b) = listOf(darker shr 16, darker shr 8 and 0xFF, darker and 0xFF)
        assertTrue(r in 90..120 && g < 40 && b < 40, darker.toString(16))
    }

    @Test
    fun blackAndWhiteHasNoColour() {
        val mono = Edits().with(Adjustment.MONO, 1)
        for (color in listOf(red, blue)) assertTrue(look(mono, color).let { abs(it[0] - it[2]) < 0.005f && abs(it[0] - it[1]) < 0.005f })
        val darkSky = mono.with(Adjustment.MONO_BLUE, -100)
        assertTrue(look(darkSky, blue)[0] < look(mono, blue)[0] - 0.1f)
        assertNear(look(mono, red), look(darkSky, red), 0.01f)
    }

    @Test
    fun eachWheelReachesItsOwnBrightness() {
        val dark = floatArrayOf(0.12f, 0.12f, 0.12f)
        val light = floatArrayOf(0.9f, 0.9f, 0.9f)
        val edits = Edits().with(Adjustment.GRADE_SHADOWS_HUE to 240, Adjustment.GRADE_SHADOWS_STRENGTH to 100)
        val tinted = look(edits, dark)
        assertTrue(tinted[2] > tinted[0] + 0.1f)
        assertEquals(brightness(dark), brightness(tinted), 0.03f)
        assertNear(light, look(edits, light), 0.005f)
    }

    @Test
    fun whiteStaysWhiteWhenPrimariesMove() {
        val edits = Edits().with(Adjustment.PRIMARY_RED_HUE to 100, Adjustment.PRIMARY_BLUE_SATURATION to 100)
        for (level in listOf(0f, 0.5f, 1f)) assertNear(FloatArray(3) { level }, look(edits, FloatArray(3) { level }), 0.005f)
        assertTrue(hue(look(edits, red)) > hue(red) + 5)
    }

    @Test
    fun looksCanBeWeaker() {
        for (filter in Filter.entries) {
            val full = look(Edits().withFilter(LookChoice(filter.id)), red)
            val half = look(Edits().withFilter(LookChoice(filter.id, 50)), red)
            assertNear(FloatArray(3) { (full[it] + red[it]) / 2 }, half, 0.01f)
            assertTrue((0..2).any { abs(full[it] - red[it]) > 0.01f }, "$filter changes nothing")
        }
        assertEquals(Filter.entries.size, Filter.entries.map { it.id }.toSet().size)
    }

    @Test
    fun aFilterBringsItsEffects() {
        val film = Edits().withFilter(LookChoice("faded_film", 50))
        assertEquals(12, film.withFilterEffects()[Adjustment.GRAIN])
        assertEquals(35, film.withFilterEffects()[Adjustment.GRAIN_SIZE])
        // The user's own grain keeps its size.
        assertEquals(25, film.with(Adjustment.GRAIN, 10).withFilterEffects()[Adjustment.GRAIN_SIZE])
        assertEquals(Edits(), Edits().withFilterEffects())
    }

    @Test
    fun onlyColourToolsNeedANewTable() {
        assertNull(Edits().with(Adjustment.EXPOSURE to 50, Adjustment.GLOW to 10).recoloring)
        val mixed = Edits().with(Adjustment.MIX_RED_HUE, 10)
        assertEquals(mixed, mixed.with(Adjustment.EXPOSURE to 50).with(Crop(width = 0.5f)).recoloring)
    }

    private val swap = """
        # made by hand
        TITLE "Swaps red and blue"
        LUT_3D_SIZE 2
        0 0 0
        0 0 1
        0 1 0
        0 1 1
        1 0 0
        1 0 1
        1 1 0
        1 1 1
    """.trimIndent()

    @Test
    fun colourFilesAreRead() {
        val cube = assertNotNull(ColorCube.parse(swap))
        val edits = Edits().withProfile(LookChoice("lut-1"))
        assertNear(floatArrayOf(0.8f, 0.35f, 0.2f), look(edits, blue) { cube.takeIf { _ -> it == "lut-1" } }, 0.01f)
        // The photo stays as it is when the file is gone.
        assertNear(blue, look(edits, blue), 0.005f)
        assertNear(floatArrayOf(0.8f, 0.35f, 0.2f), blue.copyOf().also(assertNotNull(ColorCube.ofBytes(cube.toBytes()))::apply), 1e-3f)
    }

    @Test
    fun curveFilesAndOtherRangesWorkToo() {
        val curves = assertNotNull(ColorCube.parse("LUT_1D_SIZE 3\n0 0 0\n0.25 0.5 0.5\n1 1 1"))
        assertNear(floatArrayOf(0.25f, 0.5f, 0.5f), grey.copyOf().also(curves::apply), 0.01f)
        val wide = assertNotNull(ColorCube.parse(swap.replace("LUT_3D_SIZE 2", "LUT_3D_SIZE 2\nDOMAIN_MIN 0 0 0\nDOMAIN_MAX 2 2 2")))
        assertNear(floatArrayOf(0.25f, 0.25f, 0.25f), grey.copyOf().also(wide::apply), 0.01f)
    }

    @Test
    fun otherFilesAreRefused() {
        for (text in listOf("", "hello", "LUT_3D_SIZE 2\n0 0 0", "LUT_3D_SIZE 900\n0 0 0", swap.replace("1 1 0", "1 x 0"), "LUT_3D_SIZE")) {
            assertNull(ColorCube.parse(text), text)
        }
        assertNull(ColorCube.ofBytes(ByteArray(5)))
    }
}
