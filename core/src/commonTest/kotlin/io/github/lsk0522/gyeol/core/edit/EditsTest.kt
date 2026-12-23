package io.github.lsk0522.gyeol.core.edit

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EditsTest {
    private val full = Edits()
        .with(Adjustment.EXPOSURE, 35)
        .with(Adjustment.SHARPEN_RADIUS, 14)
        .with(Curves(all = Curve().add(128).move(1, CurvePoint(120, 150)), blue = Curve().move(0, CurvePoint(0, 20))))
        .with(Crop(x = 0.1f, width = 0.5f, height = 0.4f, angle = -15, turns = 3, mirrored = true, ratio = CropRatio.FOUR_FIVE))

    @Test
    fun savedEditsOpenTheSame() {
        assertEquals(full, Edits.decode(full.encode()))
        assertEquals(Edits(), Edits.decode(Edits().encode()))
    }

    @Test
    fun unknownAndBrokenPartsAreSkipped() {
        val edits = Edits.decode("sparkle=12;exposure=35;contrast=x;curve=0,0;curve_red=9,9 3,3;crop=1,2;;=")
        assertEquals(Edits().with(Adjustment.EXPOSURE, 35), edits)
        assertEquals(100, Edits.decode("contrast=9999")[Adjustment.CONTRAST])
    }

    @Test
    fun movingBackToTheDefaultLeavesNothing() {
        val edits = Edits().with(Adjustment.SHARPEN_DETAIL, 80).with(Adjustment.SHARPEN_DETAIL, 25)
        assertTrue(edits.isUnchanged)
        assertFalse(edits.changesColors)
    }

    @Test
    fun resetTouchesOnlyWhatWasAsked() {
        val edits = full.reset(listOf(Adjustment.EXPOSURE))
        assertEquals(listOf(Adjustment.SHARPEN_RADIUS), edits.changed)
        assertEquals(full.crop, edits.crop)
    }

    @Test
    fun aDragIsOneStep() {
        val a = Edits().with(Adjustment.CONTRAST, 10)
        val b = Edits().with(Adjustment.CONTRAST, 20)
        var history = EditHistory().change(a).change(b).commit().commit()
        assertEquals(b, history.current)
        history = history.undo()
        assertEquals(Edits(), history.current)
        assertFalse(history.canUndo)
        history = history.redo()
        assertEquals(b, history.current)
        assertFalse(history.canRedo)
    }

    @Test
    fun aNewStepForgetsTheUndoneOnes() {
        val a = Edits().with(Adjustment.CONTRAST, 10)
        val history = EditHistory().change(a).commit().undo().change(a.with(Adjustment.TINT, 3)).commit()
        assertFalse(history.canRedo)
        assertEquals(Edits(), history.undo().current)
    }

    @Test
    fun undoDuringADragTakesBackTheDrag() {
        val a = Edits().with(Adjustment.CONTRAST, 10)
        val history = EditHistory().change(a).commit().change(a.with(Adjustment.TINT, 3))
        assertTrue(history.canUndo)
        assertEquals(a, history.undo().current)
    }
}
