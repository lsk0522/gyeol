package io.github.lsk0522.gyeol.core.edit

import kotlin.math.abs
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WarpTest {
    private val w = 1200
    private val h = 900
    private val rim = (0..20).flatMap { listOf(it / 20f to 0f, it / 20f to 1f, 0f to it / 20f, 1f to it / 20f) }

    private fun assertSame(one: Placement, other: Placement, within: Float = 1e-3f) {
        for (x in listOf(0f, 0.3f, 1f)) for (y in listOf(0f, 0.6f, 1f)) {
            assertEquals(other.x(x, y), one.x(x, y), within, "x at $x, $y")
            assertEquals(other.y(x, y), one.y(x, y), within, "y at $x, $y")
        }
    }

    @Test
    fun withoutAWarpTheCropIsAllThereIs() {
        val crop = Crop().withRatio(CropRatio.SQUARE, w, h).straightened(40, w, h).turned(right = true)
        assertEquals(crop.placement(w, h), Edits().with(crop).placement(w, h))
        assertTrue(Edits().placement(w, h).isFlat)
    }

    @Test
    fun noEmptyCornersAreLeft() {
        val tilts = listOf(
            Edits().with(Adjustment.WARP_VERTICAL to 100, Adjustment.WARP_HORIZONTAL to -100),
            Edits().with(Adjustment.WARP_DISTORTION to -100, Adjustment.WARP_ROTATE to 70),
            Edits().with(Adjustment.WARP_DISTORTION to 100),
            Edits().with(Adjustment.WARP_X to 60, Adjustment.WARP_ASPECT to -50, Adjustment.WARP_SCALE to 60),
        )
        for (edits in tilts) for (crop in listOf(Crop(), Crop().turned(right = false).straightened(90, w, h))) {
            val placement = edits.with(crop).placement(w, h)
            for ((x, y) in rim) {
                assertTrue(placement.x(x, y) in -0.002f..1.002f, "$edits $crop: ${placement.x(x, y)}")
                assertTrue(placement.y(x, y) in -0.002f..1.002f, "$edits $crop: ${placement.y(x, y)}")
            }
        }
        val open = tilts[0].with(Adjustment.WARP_FILL, 0).placement(w, h)
        assertTrue(rim.any { (x, y) -> open.x(x, y) !in 0f..1f || open.y(x, y) !in 0f..1f })
    }

    @Test
    fun movingAndScalingMeanWhatTheySay() {
        val open = Edits().with(Adjustment.WARP_FILL, 0)
        val half = open.with(Adjustment.WARP_SCALE, 50).placement(w, h)
        assertEquals(-0.5f, half.x(0f, 0f), 1e-4f)
        assertEquals(1.5f, half.y(1f, 1f), 1e-4f)
        // The photo moves right and down, so its corner is seen further in.
        val moved = open.with(Adjustment.WARP_X to 50, Adjustment.WARP_Y to 20).placement(w, h)
        assertEquals(0f, moved.x(0.25f, 0.1f), 1e-4f)
        assertEquals(0f, moved.y(0.25f, 0.1f), 1e-4f)
    }

    /** What is seen turns as a whole: a place keeps its spot on the photo. */
    @Test
    fun turningAndMirroringTakeTheWarpAlong() {
        val edits = Edits().with(Crop(x = 0.1f, y = -0.05f, width = 0.6f, height = 0.5f, angle = 60)).with(
            Adjustment.WARP_VERTICAL to 40, Adjustment.WARP_HORIZONTAL to -25, Adjustment.WARP_ROTATE to 30,
            Adjustment.WARP_DISTORTION to 20, Adjustment.WARP_ASPECT to 30, Adjustment.WARP_X to 10, Adjustment.WARP_Y to -20,
        )
        val before = edits.placement(w, h)
        val turned = edits.turned(right = true).placement(w, h)
        val sideways = edits.mirroredSideways().placement(w, h)
        val upDown = edits.mirroredUpDown().placement(w, h)
        for (x in listOf(0f, 0.4f, 1f)) for (y in listOf(0f, 0.7f, 1f)) {
            for ((name, placement, there) in listOf(
                Triple("turned", turned, 1 - y to x), Triple("sideways", sideways, 1 - x to y), Triple("up", upDown, x to 1 - y),
            )) {
                assertEquals(before.x(x, y), placement.x(there.first, there.second), 2e-3f, name)
                assertEquals(before.y(x, y), placement.y(there.first, there.second), 2e-3f, name)
            }
        }
        assertEquals(edits, edits.turned(right = true).turned(right = false))
    }

    /** White bars on black that stand straight once [edits] are applied, drawn as the camera saw them. */
    private fun building(edits: Edits): Picture {
        val width = 600
        val height = 450
        val pixels = IntArray(width * height)
        val placement = edits.with(Adjustment.WARP_FILL, 0).placement(w, h)
        for (row in 0 until 1800) for (column in 0 until 2400) {
            val x = -0.25f + column / 1600f
            val y = -0.25f + row / 1200f
            val light = (x * 8 + 8).toInt() % 2 == 0 != ((y * 6 + 6).toInt() % 2 == 0)
            val at = (placement.x(x, y) * width).toInt() to (placement.y(x, y) * height).toInt()
            if (light && at.first in 0 until width && at.second in 0 until height) pixels[at.second * width + at.first] = 0xFFFFFF
        }
        return Picture(width, height, pixels)
    }

    @Test
    fun aLeaningBuildingIsFoundAndSetUpright() {
        val right = Edits().with(Adjustment.WARP_VERTICAL to -35, Adjustment.WARP_HORIZONTAL to 25, Adjustment.WARP_ROTATE to 30)
        val found = assertNotNull(Edits().uprighted(Upright.FULL, building(right), w, h))
        for (value in listOf(Adjustment.WARP_VERTICAL, Adjustment.WARP_HORIZONTAL, Adjustment.WARP_ROTATE)) {
            assertTrue(abs(found[value] - right[value]) <= 4, "$value: ${found[value]} instead of ${right[value]}")
        }
        val level = assertNotNull(Edits().uprighted(Upright.LEVEL, building(Edits().with(Adjustment.WARP_ROTATE, 40)), w, h))
        assertEquals(40f, level[Adjustment.WARP_ROTATE].toFloat(), 3f)
        assertEquals(0, level[Adjustment.WARP_VERTICAL])
    }

    @Test
    fun aPictureWithoutLinesIsLeftAlone() {
        assertNull(Edits().uprighted(Upright.AUTO, Picture(300, 200, IntArray(60000) { 0x808080 }), w, h))
    }

    @Test
    fun drawnLinesStandStraight() {
        val base = Edits().with(Crop().turned(right = true).straightened(30, w, h)).with(Adjustment.WARP_DISTORTION, 20)
        val lines = listOf(Segment(0.2f, 0.1f, 0.26f, 0.9f), Segment(0.8f, 0.15f, 0.71f, 0.85f))
        val shown = base.forGuides().placement(w, h)
        val straight = base.guided(lines, w, h)
        val after = straight.with(Adjustment.WARP_FILL, 0).placement(w, h)
        // Look for the places on the result that come from the ends of each line.
        fun find(x: Float, y: Float): Pair<Float, Float> {
            val u = shown.x(x, y)
            val v = shown.y(x, y)
            return (0..400).flatMap { row -> (0..400).map { it / 400f * 1.6f - 0.3f to row / 400f * 1.6f - 0.3f } }
                .minBy { (a, b) -> abs(after.x(a, b) - u) + abs(after.y(a, b) - v) }
        }
        for (line in lines) {
            val (top, _) = find(line.x1, line.y1)
            val (bottom, _) = find(line.x2, line.y2)
            assertEquals(top, bottom, 0.012f)
        }
    }

    @Test
    fun coloursThatDriftApartAreMeasured() {
        val size = 1000
        fun value(x: Float, y: Float) = (128 + 60 * sin(x / 6.3f) + 60 * sin(y / 5.1f + x / 29f)).toInt()
        fun read(red: Float, blue: Float) = { left: Int, top: Int, width: Int, height: Int ->
            Picture(width, height, IntArray(width * height) {
                val x = left + it % width - size / 2f
                val y = top + it / width - size / 2f
                fun channel(scale: Float) = value(x / scale, y / scale)
                (channel(1 + red) shl 16) or (channel(1f) shl 8) or channel(1 + blue)
            })
        }
        val none = Edits().withoutAberration(size, size, read(0f, 0f))
        assertEquals(listOf(1, 0, 0), listOf(Adjustment.ABERRATION, Adjustment.ABERRATION_RED, Adjustment.ABERRATION_BLUE).map { none[it] })
        val found = Edits().withoutAberration(size, size, read(0.0016f, -0.0012f))
        assertEquals(80f, found[Adjustment.ABERRATION_RED].toFloat(), 14f)
        assertEquals(-60f, found[Adjustment.ABERRATION_BLUE].toFloat(), 14f)
    }
}
