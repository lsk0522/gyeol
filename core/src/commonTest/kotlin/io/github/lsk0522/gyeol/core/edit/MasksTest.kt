package io.github.lsk0522.gyeol.core.edit

import io.github.lsk0522.gyeol.core.auto.Face
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MasksTest {
    private val stroke = Stroke(listOf(Point(10, 20), Point(4000, 4095), Point(0, 1234)), 321, 40, 70, erases = true, snaps = true)

    private val shapes = listOf(
        Shape.Painted(listOf(stroke, stroke.copy(erases = false))),
        Shape.Linear(Point(-300, 100), Point(2000, 5000)),
        Shape.Radial(Point(2000, 2100), 1200, 800, -35, 65),
        Shape.Colors(listOf(0x112233, 0xFFFFFF), 70),
        Shape.Brightness(10, 60, 5),
        Shape.Depth(0, 40, 90),
        Shape.Found(Thing.SKY),
        Shape.Person(1, setOf(BodyPart.HAIR, BodyPart.FACE)),
        Shape.Person(Shape.Person.EVERYONE),
        Shape.Touched(listOf(Point(1, 2), Point(3, 4))),
        Shape.Touched(emptyList(), Point(100, 200), Point(300, 400)),
    )

    @Test
    fun masksAreReadBackAsTheyWere() {
        val masks = shapes.mapIndexed { index, shape ->
            Mask(
                listOf(MaskPart(shape), MaskPart(Shape.Found(Thing.WATER), Join.entries[index % 3], index % 2 == 0)),
                "50% a;b|c&d=e 하늘", Edits().with(Adjustment.EXPOSURE to -40, Adjustment.MOIRE to 12).with(Curves(red = Curve(listOf(CurvePoint(0, 25), CurvePoint(255, 230))))),
                strength = 80 - index, isOn = index % 2 == 1, inverted = index % 3 == 0, feather = index, edge = -index,
            )
        }
        val edits = Edits().with(Adjustment.CONTRAST to 5).withMasks(masks)
        val read = Edits.decode(edits.encode())
        assertEquals(masks, read.masks)
        assertEquals(edits, read)
    }

    @Test
    fun aMaskFromALaterVersionIsLeftOut() {
        val edits = Edits().withMasks(listOf(Mask(Shape.Found(Thing.SKY)), Mask(Shape.Brightness(0, 50))))
        val read = Edits.decode(edits.encode().replace("found:sky", "found:dream"))
        assertEquals(edits.masks.drop(1), read.masks)
    }

    @Test
    fun oldEditsHaveNoMasks() {
        val old = Edits.decode("exposure=35")
        assertEquals(35, old[Adjustment.EXPOSURE])
        assertTrue(old.masks.isEmpty() && old.repairs.isEmpty())
    }

    private val grey = Picture(120, 80, IntArray(120 * 80) { 0xFF808080.toInt() })

    private fun Picture.cover(vararg parts: MaskPart, change: Mask.() -> Mask = { this }) =
        assertNotNull(MaskMaker(this) { null }.cover(Mask(parts.toList()).change()))

    @Test
    fun aLinearShapeFadesFromOneEndToTheOther() {
        val cover = grey.cover(MaskPart(Shape.Linear(Point.at(0.5f, 0.25f), Point.at(0.5f, 0.75f))))
        assertEquals(1f, cover.at(0.1f, 0.1f), 0.01f)
        assertEquals(0.5f, cover.at(0.9f, 0.5f), 0.05f)
        assertEquals(0f, cover.at(0.5f, 0.9f), 0.01f)
    }

    @Test
    fun aRadialShapeIsAnOvalThatCanBeTurned() {
        // 36 pixels wide and 12 high.
        val shape = Shape.Radial(Point.at(0.5f, 0.5f), 3000, 1000, feather = 10)
        val level = grey.cover(MaskPart(shape))
        assertEquals(1f, level.at(0.5f + 28 / 120f, 0.5f), 0.01f)
        assertEquals(0f, level.at(0.5f, 0.5f + 20 / 80f), 0.01f)
        val upright = grey.cover(MaskPart(shape.copy(angle = 90)))
        assertEquals(0f, upright.at(0.5f + 20 / 120f, 0.5f), 0.01f)
        assertEquals(1f, upright.at(0.5f, 0.5f + 28 / 80f), 0.01f)
        // Down to the right, because it turns to the right.
        val turned = grey.cover(MaskPart(shape.copy(angle = 45)))
        assertEquals(1f, turned.at(0.5f + 18 / 120f, 0.5f + 18 / 80f), 0.01f)
        assertEquals(0f, turned.at(0.5f + 18 / 120f, 0.5f - 18 / 80f), 0.01f)
    }

    @Test
    fun strokesPaintAndWipe() {
        val line = Stroke(listOf(Point.at(0.2f, 0.5f), Point.at(0.8f, 0.5f)), 800, feather = 0)
        val painted = grey.cover(MaskPart(Shape.Painted(listOf(line))))
        assertEquals(1f, painted.at(0.5f, 0.5f), 0.02f)
        assertEquals(0f, painted.at(0.5f, 0.8f), 0.02f)
        val wiped = grey.cover(MaskPart(Shape.Painted(listOf(line, Stroke(listOf(Point.at(0.5f, 0.5f)), 900, feather = 0, erases = true)))))
        assertEquals(0f, wiped.at(0.5f, 0.5f), 0.02f)
        assertEquals(1f, wiped.at(0.25f, 0.5f), 0.02f)
        val faint = grey.cover(MaskPart(Shape.Painted(listOf(line.copy(flow = 40)))))
        assertEquals(0.4f, faint.at(0.5f, 0.5f), 0.05f)
    }

    /** Dark on the left, bright blue on the right. */
    private val halves = Picture(120, 80, IntArray(120 * 80) { if (it % 120 < 60) 0xFF301010.toInt() else 0xFF80A0FF.toInt() })

    @Test
    fun aSnappingBrushStaysOnItsSide() {
        val stroke = Stroke(listOf(Point.at(0.4f, 0.5f)), 2500, feather = 0, snaps = true)
        val cover = halves.cover(MaskPart(Shape.Painted(listOf(stroke))))
        assertTrue(cover.at(0.45f, 0.5f) > 0.9f)
        assertTrue(cover.at(0.55f, 0.5f) < 0.1f)
        val free = halves.cover(MaskPart(Shape.Painted(listOf(stroke.copy(snaps = false)))))
        assertTrue(free.at(0.55f, 0.5f) > 0.9f)
    }

    @Test
    fun rangesGoByWhatIsThere() {
        val bright = halves.cover(MaskPart(Shape.Brightness(50, 100, 0)))
        assertTrue(bright.at(0.8f, 0.5f) > 0.95f && bright.at(0.2f, 0.5f) < 0.05f)
        val blue = halves.cover(MaskPart(Shape.Colors(listOf(0x80A0FF))))
        assertTrue(blue.at(0.8f, 0.5f) > 0.95f && blue.at(0.2f, 0.5f) < 0.05f)
    }

    @Test
    fun partsAreJoinedInTheirOrder() {
        val bright = MaskPart(Shape.Brightness(50, 100, 0))
        val top = MaskPart(Shape.Linear(Point.at(0.5f, 0.49f), Point.at(0.5f, 0.51f)))
        fun at(cover: Cover) = listOf(0.2f to 0.2f, 0.8f to 0.2f, 0.2f to 0.8f, 0.8f to 0.8f)
            .joinToString("") { (x, y) -> if (cover.at(x, y) > 0.5f) "1" else "0" }
        assertEquals("1101", at(halves.cover(bright, top)))
        assertEquals("0001", at(halves.cover(bright, top.copy(join = Join.SUBTRACT))))
        assertEquals("0100", at(halves.cover(bright, top.copy(join = Join.OVERLAP))))
        assertEquals("0001", at(halves.cover(bright, top.copy(join = Join.OVERLAP, inverted = true))))
        assertEquals("1110", at(halves.cover(bright, top.copy(join = Join.SUBTRACT)) { copy(inverted = true) }))
    }

    @Test
    fun edgesGrowAndSoften() {
        val bright = MaskPart(Shape.Radial(Point.at(0.5f, 0.5f), 2000, 2000, feather = 0))
        val size = { cover: Cover -> cover.values.sum() }
        val plain = grey.cover(bright)
        assertTrue(size(grey.cover(bright) { copy(edge = 50) }) > size(plain) * 1.05f)
        assertTrue(size(grey.cover(bright) { copy(edge = -50) }) < size(plain) * 0.95f)
        val between = { cover: Cover -> cover.values.count { it in 0.1f..0.9f } }
        assertTrue(between(grey.cover(bright) { copy(feather = 60) }) > between(plain) * 2)
    }

    @Test
    fun aMaskWaitsForWhatIsNotKnownYet() {
        val sky = Mask(Shape.Found(Thing.SKY))
        assertNull(MaskMaker(grey) { null }.cover(sky))
        val known = Cover(12, 8, FloatArray(96) { if (it < 48) 1f else 0f })
        val cover = assertNotNull(MaskMaker(grey) { known }.cover(sky))
        assertEquals(1f, cover.at(0.5f, 0.1f), 0.01f)
        assertEquals(0f, cover.at(0.5f, 0.9f), 0.01f)
    }

    @Test
    fun placesInAResultAreFoundAgain() {
        val edits = Edits().with(
            Adjustment.WARP_VERTICAL to 40, Adjustment.WARP_HORIZONTAL to -25, Adjustment.WARP_ROTATE to 60, Adjustment.WARP_DISTORTION to 50,
        ).with(Crop(x = 0.05f, y = -0.03f, width = 0.6f, height = 0.7f, angle = 80, turns = 1, mirrored = true))
        for (placement in listOf(edits.placement(4000, 3000), Edits().placement(300, 400), edits.placementOfAll(4000, 3000))) {
            for (x in listOf(0f, 0.3f, 0.5f, 1f)) for (y in listOf(0f, 0.4f, 0.9f)) {
                val (backX, backY) = placement.inResult(placement.x(x, y), placement.y(x, y))
                assertTrue(abs(backX - x) < 0.002f && abs(backY - y) < 0.002f, "($x, $y) came back as ($backX, $backY)")
            }
        }
    }

    @Test
    fun theFocusIsWhereTheSubjectIs() {
        val depth = Cover(100, 100, FloatArray(10_000) { if (it % 100 in 30..60) 0.8f else 0.2f })
        val subject = Cover(100, 100, FloatArray(10_000) { if (it % 100 in 30..60) 1f else 0f })
        val (focus, range) = assertNotNull(LensBlur.around(subject, depth))
        assertTrue(focus in 70..90, "focus is $focus")
        val lens = assertNotNull(LensBlur.of(Edits().with(Adjustment.LENS_BLUR to 50, Adjustment.LENS_BLUR_FOCUS to focus, Adjustment.LENS_BLUR_RANGE to range)))
        assertTrue(lens.range < 0.5f)
        assertNull(LensBlur.around(Cover(100, 100), depth))
    }

    @Test
    fun onlyWhatIsNotBareIsClothing() {
        val half = { isIn: Boolean -> Cover(2, 1, floatArrayOf(if (isIn) 1f else 0f, 0f)) }
        val person = Person(half(true), mapOf(BodyPart.FACE to half(true), BodyPart.SKIN to half(false), BodyPart.HAIR to half(false), BodyPart.CLOTHES to half(false)), Face(0f, 0f, 1f, 1f, 1f))
        val whole = person.with(Cover(2, 1, floatArrayOf(1f, 1f)))
        assertEquals(listOf(1f, 1f), whole.all.values.toList())
        assertEquals(listOf(0f, 1f), whole.parts.getValue(BodyPart.CLOTHES).values.toList())
    }
}
