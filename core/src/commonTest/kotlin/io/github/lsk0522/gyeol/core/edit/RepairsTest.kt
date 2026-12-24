package io.github.lsk0522.gyeol.core.edit

import io.github.lsk0522.gyeol.core.auto.Face
import io.github.lsk0522.gyeol.core.auto.FaceMarks
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RepairsTest {
    private class Sheet(override val width: Int, override val height: Int, color: (Int, Int) -> Int) : Pixels {
        val pixels = IntArray(width * height) { 0xFF shl 24 or color(it % width, it / width) }
        val picture get() = Picture(width, height, pixels.copyOf())

        fun red(x: Int, y: Int) = pixels[y * width + x] shr 16 and 0xFF
        fun green(x: Int, y: Int) = pixels[y * width + x] shr 8 and 0xFF

        override fun read(left: Int, top: Int, width: Int, height: Int) =
            Picture(width, height, IntArray(width * height) { pixels[(top + it / width) * this.width + left + it % width] })

        override fun write(picture: Picture, left: Int, top: Int) = picture.pixels.forEachIndexed { place, pixel ->
            pixels[(top + place / picture.width) * width + left + place % picture.width] = pixel
        }
    }

    private fun grey(level: Int) = level shl 16 or (level shl 8) or level
    private fun near(x: Int, y: Int, atX: Int, atY: Int, reach: Int) = (x - atX) * (x - atX) + (y - atY) * (y - atY) <= reach * reach

    /** Brighter to the right, with a dark spot. */
    private fun spotted() = Sheet(200, 200) { x, y -> grey(if (near(x, y, 60, 100, 5)) 10 else 80 + x / 2 + (x * 7 + y * 13) % 5) }
    private val overSpot = Stroke(listOf(Point.at(60.5f / 200, 100.5f / 200)), 450, feather = 30)

    @Test
    fun repairsAreReadBackAsTheyWere() {
        val touched = Shape.Touched(listOf(Point(5, 6)))
        val repairs = listOf(
            Repair.Patch(overSpot, -120, 340, heals = false, opacity = 60),
            Repair.Erase(listOf(overSpot, overSpot.copy(radius = 90))), Repair.Erase(emptyList(), touched), Repair.Erase(listOf(overSpot), touched),
            Repair.RedEye(Point(1000, 2000), 55),
        )
        val edits = Edits().withRepairs(repairs).with(Adjustment.BLEMISHES to 40)
        assertEquals(repairs, Edits.decode(edits.encode()).repairs)
        assertEquals(edits, Edits.decode(edits.encode()))
        assertTrue(edits.repairsPhoto)
        assertEquals(edits, edits.with(Adjustment.EXPOSURE to 20).repairWork)
    }

    @Test
    fun healingFitsToWhatIsAround() {
        val sheet = spotted()
        // From a brighter place.
        val patch = Repair.Patch(overSpot, Point.at(80 / 200f, 0f).across, 0)
        sheet.patch(patch)
        assertTrue(abs(sheet.red(60, 100) - 112) < 6, "healed to ${sheet.red(60, 100)}")
        val copied = spotted()
        copied.patch(patch.copy(heals = false))
        assertTrue(abs(copied.red(60, 100) - 152) < 6, "copied as ${copied.red(60, 100)}")
        val faint = spotted()
        faint.patch(patch.copy(opacity = 50))
        assertTrue(faint.red(60, 100) in 50..72, "half as ${faint.red(60, 100)}")
        assertEquals(spotted().red(20, 20), sheet.red(20, 20))
    }

    @Test
    fun theCoverComesFromAPlaceWithoutTheSpot() {
        val picture = spotted().picture
        val (across, down) = picture.placeToCover(overSpot)
        val x = 60 + across * 200 / 4095
        val y = 100 + down * 200 / 4095
        assertTrue(x in 9..190 && y in 9..190 && !near(x, y, 60, 100, 13), "took it from ($x, $y)")
        val other = picture.placeToCover(overSpot, listOf(across to down))
        assertTrue(other != across to down)
    }

    @Test
    fun anErasedThingIsFilledFromAround() {
        val sheet = spotted()
        val hole = assertNotNull(sheet.hole(Repair.Erase(listOf(overSpot)), null))
        assertTrue(hole.box.width in 18..160 && hole.box.left <= 51)
        sheet.fill(hole, sheet.around(hole).filledPlainly(hole.isGone))
        assertTrue(abs(sheet.red(60, 100) - 112) < 10, "filled with ${sheet.red(60, 100)}")
        assertEquals(spotted().red(150, 30), sheet.red(150, 30))
        assertNull(sheet.hole(Repair.Erase(emptyList()), Cover(20, 20)))
    }

    /** Only the photo itself may be large. The rest has to fit into the memory of a small phone. */
    @Test
    fun aLargePhotoIsRepairedInPieces() {
        val large = Sheet(3000, 2400) { x, y -> if (near(x, y, 1500, 1200, 300)) 0x202020 else grey(60 + x / 30) }
        var most = 0
        val watched = object : Pixels by large {
            override fun read(left: Int, top: Int, width: Int, height: Int) =
                large.read(left, top, width, height).also { most = maxOf(most, width * height) }
        }
        val before = large.red(100, 100)
        val line = Stroke(listOf(Point.at(0.42f, 0.4f), Point.at(0.58f, 0.6f)), 1200)
        val hole = assertNotNull(watched.hole(Repair.Erase(listOf(line)), null))
        assertTrue(hole.width <= 1024 && hole.height <= 1024 && hole.box.width > 2000)
        watched.fill(hole, watched.around(hole).filledPlainly(hole.isGone))
        for (x in listOf(1300, 1500, 1700)) {
            assertTrue(abs(large.red(x, 1200) - (60 + x / 30)) < 14, "at $x it is ${large.red(x, 1200)}")
        }
        assertEquals(before, large.red(100, 100))
        assertTrue(most <= 1_100_000, "held $most pixels")
    }

    /** Each row must still be the old one when it is copied, upwards as well as downwards. */
    @Test
    fun aLargePlaceCopiesFromItsOwnNeighbour() {
        for (down in listOf(-200, 200)) {
            val sheet = Sheet(2000, 2000) { _, y -> grey(y / 10) }
            val stroke = Stroke(listOf(Point.at(0.3f, 0.5f), Point.at(0.7f, 0.5f)), 2500, feather = 0)
            sheet.patch(Repair.Patch(stroke, 0, (down * 4095f / 2000).roundToInt(), heals = false))
            for (y in listOf(700, 1000, 1300)) {
                assertTrue(abs(sheet.red(1000, y) - (y + down) / 10) <= 1, "$down: ${sheet.red(1000, y)} at $y")
            }
        }
    }

    @Test
    fun aNewThingInAFilledHoleIsNoticed() {
        val around = Sheet(100, 100) { x, y -> grey(120 + (x * 7 + y * 13) % 9) }.picture
        val hole = BooleanArray(10_000) { near(it % 100, it / 100, 50, 50, 25) }
        assertNull(around.strangeIn(around, hole))
        val withBall = Picture(100, 100, IntArray(10_000) { if (near(it % 100, it / 100, 60, 50, 6)) 0xFFD02020.toInt() else around.pixels[it] })
        val strange = assertNotNull(around.strangeIn(withBall, hole))
        assertTrue(strange[50 * 100 + 60] && strange[50 * 100 + 53] && !strange[50 * 100 + 30])
        assertTrue(strange.indices.none { strange[it] && !hole[it] })
    }

    private val face = Face(0.25f, 0.2f, 0.75f, 0.8f, 0.9f, FaceMarks(0.4f to 0.4f, 0.6f to 0.4f, 0.5f to 0.55f, 0.5f to 0.68f))

    /** Skin with one red eye, and a small brown spot on the cheek. */
    private fun portrait() = Sheet(400, 400) { x, y ->
        when {
            near(x, y, 160, 160, 7) -> 0xD02020
            near(x, y, 150, 250, 4) -> 0x704030
            else -> 0xD8A888
        }
    }

    @Test
    fun aRedEyeIsFoundAndCalmed() {
        val sheet = portrait()
        val eye = sheet.redEyes(listOf(face)).single()
        assertTrue(abs(eye.middle.x - 0.4f) < 0.01f && abs(eye.middle.y - 0.4f) < 0.01f)
        val byTouch = sheet.redEyeAt(Point.at(0.405f, 0.41f))
        assertTrue(abs(byTouch.middle.x - 0.4f) < 0.01f)
        sheet.calmRedEye(eye, 0.5f, 0.5f)
        assertTrue(sheet.red(160, 160) - sheet.green(160, 160) < 25, "still ${sheet.red(160, 160)} to ${sheet.green(160, 160)}")
        assertEquals(portrait().red(160, 200), sheet.red(160, 200))
        assertTrue(Sheet(400, 400) { _, _ -> 0xD8A888 }.redEyes(listOf(face)).isEmpty())
    }

    @Test
    fun spotsOnFacesAreFound() {
        val sheet = portrait()
        val skin = Cover(100, 100, FloatArray(10_000) { 1f })
        val spots = sheet.blemishes(face, skin, 0.6f)
        assertTrue(spots.any { near((it.points[0].x * 400).toInt(), (it.points[0].y * 400).toInt(), 150, 250, 4) }, "$spots")
        // Eyes are not blemishes.
        assertTrue(spots.none { near((it.points[0].x * 400).toInt(), (it.points[0].y * 400).toInt(), 160, 160, 8) }, "$spots")
        assertTrue(sheet.blemishes(face, Cover(100, 100), 1f).isEmpty())
    }
}
