package io.github.lsk0522.gyeol.core.edit

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MotionTest {
    @Test
    fun neverShowsWhatIsNotThere() {
        for (kind in MotionKind.entries) for (strength in listOf(0, 50, 100)) for (step in 0..50) {
            val view = Motion(kind, strength).at(step / 50f)
            // Things that are near move by half of the tilt to either side.
            val rim = maxOf(abs(view.tilt), abs(view.lift)) / 2
            assertTrue(view.x - view.size / 2 - rim >= -1e-4f && view.x + view.size / 2 + rim <= 1.0001f, "$kind $strength $step $view")
            assertTrue(view.y - view.size / 2 - rim >= -1e-4f && view.y + view.size / 2 + rim <= 1.0001f, "$kind $strength $step $view")
        }
    }

    @Test
    fun goesWhereItSays() {
        fun ends(kind: MotionKind) = Motion(kind).run { at(0f) to at(1f) }
        ends(MotionKind.CLOSER).let { (start, end) -> assertTrue(start.size == 1f && end.size < 0.85f) }
        ends(MotionKind.AWAY).let { (start, end) -> assertTrue(start.size < 0.85f && end.size == 1f) }
        ends(MotionKind.LEFT).let { (start, end) -> assertTrue(end.x < start.x) }
        ends(MotionKind.DEEP).let { (start, end) -> assertTrue(abs(start.tilt - end.tilt) < 1e-4f && abs(start.lift - end.lift) < 1e-4f) }
    }

    @Test
    fun videosHaveEvenSides() {
        assertEquals(1920 to 1440, Motion.sizeFor(4000, 3000))
        assertEquals(1080 to 1920, Motion.sizeFor(3000, 5333))
        assertEquals(300 to 200, Motion.sizeFor(299, 200))
    }
}
