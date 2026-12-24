package io.github.lsk0522.gyeol.core.edit

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PresetsTest {
    private val rich = Edits()
        .with(Adjustment.EXPOSURE to 35, Adjustment.MIX_BLUE_HUE to -20, Adjustment.GRAIN to 10, Adjustment.WARP_X to 5)
        .with(Curves(red = Curve().add(128).move(1, CurvePoint(120, 150))))
        .with(Crop(width = 0.5f)).with(listOf(PickedColor(0x336699, hue = 5)))
        .withProfile(LookChoice("lut-abc", 70)).withFilter(LookChoice("warm"))

    @Test
    fun aVideoTakesOnlyWhatWorksOnVideos() {
        val both = Edits().with(Adjustment.EXPOSURE to 40, Adjustment.WARP_VERTICAL to 12).withFilter(LookChoice("film"))
        val photo = both
            .with(
                Adjustment.EXPOSURE to 40, Adjustment.LENS_BLUR to 60, Adjustment.AI_NOISE to 50, Adjustment.HDR to 1,
                Adjustment.LENS_PROFILE to 1, Adjustment.DUST to 30,
            )
            .withMasks(listOf(Mask(Shape.Found(Thing.SKY))))
            .withRepairs(listOf(Repair.RedEye(Point(1000, 2000), 55)))
        assertEquals(both, photo.forVideo())
        assertEquals(both, both.forVideo())
    }

    @Test
    fun everyValueBelongsToAPart() {
        assertEquals(Part.entries.toSet() - Part.DETAIL - Part.PLACES, rich.changedParts)
        assertEquals(2, rich.countIn(Part.FRAME))
        assertEquals(3, rich.countIn(Part.COLOR))
        assertEquals(Part.DETAIL, Adjustment.NOISE_CONTRAST.part)
    }

    @Test
    fun partsAreTakenOneByOne() {
        val mine = Edits().with(Adjustment.EXPOSURE to -50, Adjustment.CONTRAST to 20, Adjustment.TINT to 7, Adjustment.SHARPEN to 9)
        val both = mine.taking(rich, setOf(Part.LIGHT, Part.FILTER))
        assertEquals(35, both[Adjustment.EXPOSURE])
        assertEquals(0, both[Adjustment.CONTRAST])
        assertEquals(7, both[Adjustment.TINT])
        assertEquals(rich.filter, both.filter)
        assertEquals(Crop(), both.crop)
        assertEquals(rich, Edits().taking(rich, Part.entries.toSet()))
        assertEquals(mine, mine.taking(rich, emptySet()))
    }

    @Test
    fun presetsComeBackTheSame() {
        val presets = Presets().plus(Preset.of("여행\t사진\n", rich, Part.Usual)).plus(Preset.of("", rich, setOf(Part.LIGHT)))
        assertEquals("여행 사진", presets.all[0].name)
        assertEquals(presets, Presets.decode(presets.encode()))
        assertEquals(Presets(), Presets.decode(Presets().encode()))
        assertEquals(Crop(), presets.all[0].edits.crop)
        assertTrue(presets.all[1].isApplied(presets.all[1].applyTo(Edits().with(Adjustment.TINT, 3))))
        assertFalse(presets.all[1].isApplied(Edits()))
    }

    @Test
    fun thereIsRoomForTen() {
        val full = (1..12).fold(Presets()) { all, number -> all.plus(Preset.of("$number", rich, Part.Usual)) }
        assertEquals(10, full.all.size)
        assertTrue(full.isFull)
        assertEquals("2", full.without(0).all[0].name)
        val eight = Presets(full.all.take(8))
        val merged = eight.merged(full.all.drop(7) + Preset.of("new", rich, Part.Usual))
        assertEquals(listOf(10, 2, 1, 1), listOf(merged.presets.all.size, merged.added, merged.alreadyThere, merged.leftOut))
    }

    @Test
    fun aBackupHoldsTheColourFiles() {
        val cube = ColorCube(2, FloatArray(24) { it / 24f })
        val backup = PresetBackup(listOf(Preset.of("a", rich, Part.Usual)), listOf(ColorFile("lut-abc", "Film", cube)))
        val read = assertNotNull(PresetBackup.decode(backup.encode()))
        assertEquals(backup.presets, read.presets)
        assertEquals("Film", read.files.single().name)
        assertEquals(0.5f, read.files.single().cube.values[12], 1e-3f)
        assertNull(PresetBackup.decode("something else"))
        assertEquals(0, PresetBackup.decode("gyeol-presets 9\npreset\tbroken\nlut\t../../x\ta\tAA==")!!.let { it.presets.size + it.files.size })
    }

    @Test
    fun theHistoryComesBackWithItsUndoneSteps() {
        var history = EditHistory(rich)
        for (value in 1..4) history = history.change(rich.with(Adjustment.TINT, value)).commit()
        history = history.undo()
        val read = assertNotNull(EditHistory.decode(history.encode()))
        assertEquals(history, read)
        assertEquals(3, read.position)
        assertEquals(5, read.steps.size)
        assertTrue(read.canRedo)
        assertEquals(rich, read.goTo(0).current)
        assertEquals(4, read.goTo(0).goTo(4).current[Adjustment.TINT])
        assertFalse(read.hasForgotten)
    }

    @Test
    fun onlyTheLastFiftyStepsAreKept() {
        var history = EditHistory()
        for (value in 1..80) history = history.change(Edits().with(Adjustment.TINT, value)).commit()
        val read = assertNotNull(EditHistory.decode(history.encode()))
        assertEquals(EditHistory.KEPT, read.steps.size)
        assertEquals(80, read.current[Adjustment.TINT])
        assertTrue(read.hasForgotten)
        // The shown step is kept even when many were undone.
        assertEquals(3, assertNotNull(EditHistory.decode(history.goTo(3).encode())).current[Adjustment.TINT])
        for (broken in listOf("", "x y\n", "5 0\n", "0 0 0\nexposure=3")) assertNull(EditHistory.decode(broken), broken)
    }

    @Test
    fun stepsSayWhatChanged() {
        val next = rich.with(Adjustment.TINT, 5).with(Crop(ratio = CropRatio.SQUARE)).withFilter(null)
        assertEquals(
            listOf(Change.Filtered(null), Change.Value(Adjustment.TINT, 0, 5), Change.Frame(CropRatio.SQUARE)), rich.changesTo(next),
        )
        assertTrue(rich.changesTo(rich).isEmpty())
    }

    @Test
    fun versionsAndToolsComeBack() {
        val versions = listOf(Version("흑백", rich, 1234567890123), Version("", Edits(), 5))
        assertEquals(versions, Version.decode(Version.encode(versions)))
        assertEquals(emptyList(), Version.decode(""))
        val tools = ToolList().toggled(Adjustment.EXPOSURE).toggled(Adjustment.GRAIN).moved(4, 0)
        assertEquals(Adjustment.GRAIN, tools.all.first())
        assertEquals(tools, ToolList.decode(tools.encode()))
        assertEquals(ToolList(), ToolList.decode(null))
        assertEquals(emptyList(), ToolList.decode("").all)
    }

    @Test
    fun aCropFitsAPhotoOfAnotherShape() {
        val crop = Crop().withRatio(CropRatio.SQUARE, 400, 300).fittedTo(300, 400)
        assertEquals(1f, crop.resultSize(300, 400).let { (w, h) -> w.toFloat() / h }, 0.01f)
        val tilted = Crop().straightened(200, 400, 300).fittedTo(300, 400).placement(300, 400)
        for (x in listOf(0f, 1f)) for (y in listOf(0f, 1f)) assertTrue(tilted.x(x, y) in -0.01f..1.01f && tilted.y(x, y) in -0.01f..1.01f)
        assertEquals(Crop(x = 0.1f, width = 0.5f), Crop(x = 0.1f, width = 0.5f).fittedTo(70, 900))
    }
}
