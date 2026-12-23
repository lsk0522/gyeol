package io.github.lsk0522.gyeol.core.edit

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CropTest {
    private val w = 400
    private val h = 300

    private fun corners(crop: Crop) = crop.placement(w, h).let { p ->
        listOf(0f to 0f, 1f to 0f, 0f to 1f, 1f to 1f).map { (x, y) -> p.x(x, y) to p.y(x, y) }
    }

    private fun assertCorners(crop: Crop, vararg expected: Pair<Float, Float>) =
        corners(crop).zip(expected.toList()).forEach { (is_, should) ->
            assertEquals(should.first, is_.first, 1e-4f, "$crop")
            assertEquals(should.second, is_.second, 1e-4f, "$crop")
        }

    private fun assertInside(crop: Crop) = corners(crop).forEach { (x, y) ->
        assertTrue(x in -1e-3f..1.001f && y in -1e-3f..1.001f, "($x, $y) is outside for $crop")
    }

    @Test
    fun everythingIsKeptAtFirst() = assertCorners(Crop(), 0f to 0f, 1f to 0f, 0f to 1f, 1f to 1f)

    /** Top left, top right, bottom left, bottom right of the result, as places in the photo. */
    @Test
    fun quarterTurnsAndMirrors() {
        val right = Crop().turned(right = true)
        assertCorners(right, 0f to 1f, 0f to 0f, 1f to 1f, 1f to 0f)
        assertEquals(300 to 400, right.resultSize(w, h))
        assertCorners(Crop().turned(right = false), 1f to 0f, 1f to 1f, 0f to 0f, 0f to 1f)
        assertCorners(Crop().mirroredSideways(), 1f to 0f, 0f to 0f, 1f to 1f, 0f to 1f)
        // Mirrored first and turned after is not the same as the other way round.
        assertCorners(Crop().mirroredSideways().turned(right = true), 1f to 1f, 1f to 0f, 0f to 1f, 0f to 0f)
        assertCorners(right.mirroredSideways(), 0f to 0f, 0f to 1f, 1f to 0f, 1f to 1f)
    }

    @Test
    fun turningKeepsTheSamePartOfThePhoto() {
        val crop = Crop(x = 0.1f, y = -0.15f, width = 0.4f, height = 0.5f, angle = 80)
        val before = corners(crop).toSet()
        val after = corners(crop.turned(right = true))
        // The bottom left corner is now at the top left.
        assertEquals(corners(crop)[2].first, after[0].first, 1e-4f)
        assertEquals(corners(crop)[2].second, after[0].second, 1e-4f)
        assertEquals(before.size, after.size)
        assertEquals(crop, crop.turned(right = true).turned(right = false))
        assertEquals(crop, (1..4).fold(crop) { it, _ -> it.turned(right = true) })
        assertEquals(crop, crop.mirroredSideways().mirroredSideways())
    }

    @Test
    fun straighteningTurnsToTheRight() {
        // What was in the middle of the top edge moves right, so the top middle of the result came from further left.
        val p = Crop(width = 0.5f, height = 0.5f, angle = 100).placement(w, h)
        assertTrue(p.x(0.5f, 0f) < 0.5f)
    }

    @Test
    fun straighteningNeverShowsEmptyCorners() {
        for (angle in -450..450 step 25) assertInside(Crop().straightened(angle, w, h))
        val there = Crop().straightened(120, w, h)
        assertTrue(there.width < 1f)
        val back = there.straightened(0, w, h)
        assertEquals(1f, back.width, 1e-3f)
        assertEquals(1f, back.height, 1e-3f)
    }

    @Test
    fun aSmallCropKeepsItsSizeWhenStraightened() {
        val crop = Crop(width = 0.3f, height = 0.3f)
        assertEquals(crop.copy(angle = 50), crop.straightened(50, w, h))
    }

    @Test
    fun ratiosAreInPixels() {
        CropRatio.entries.drop(2).forEach { ratio ->
            for (turned in listOf(false, true)) {
                val crop = Crop(turns = if (turned) 1 else 0).withRatio(ratio, w, h)
                val (width, height) = crop.resultSize(w, h)
                assertEquals(ratio.of(w, h), width.toFloat() / height, 0.01f, "$ratio")
                assertInside(crop)
                assertEquals(1f, maxOf(crop.width, crop.height), 1e-3f, "$ratio could be larger")
            }
        }
    }

    @Test
    fun draggingACornerKeepsTheOppositeOne() {
        val crop = Crop().resized(FrameHandle(-1, -1), 0.2f, 0.1f, w, h)
        assertCorners(crop, 0.2f to 0.1f, 1f to 0.1f, 0.2f to 1f, 1f to 1f)
        assertEquals(crop, crop.resized(FrameHandle(1, 1), 0.3f, 0.3f, w, h), "already at the edge")
    }

    @Test
    fun aHeldRatioFollows() {
        val crop = Crop().withRatio(CropRatio.SQUARE, w, h).resized(FrameHandle(1, 0), -0.2f, 0f, w, h)
        val (width, height) = crop.resultSize(w, h)
        assertEquals(width.toFloat(), height.toFloat(), 1f)
        assertInside(crop)
    }

    @Test
    fun theFrameCannotLeaveThePhoto() {
        val start = Crop().straightened(100, w, h).let { it.copy(width = it.width / 2, height = it.height / 2) }
        for (dx in listOf(-2f, -0.1f, 0f, 0.3f)) for (dy in listOf(-1f, 0f, 0.2f, 3f)) {
            assertInside(start.moved(dx, dy, w, h))
            for (x in -1..1) for (y in -1..1) assertInside(start.resized(FrameHandle(x, y), dx, dy, w, h))
        }
        assertTrue(start.resized(FrameHandle(1, 1), -5f, -5f, w, h).width > 0f)
    }
}
