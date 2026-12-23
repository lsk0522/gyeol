package io.github.lsk0522.gyeol.core.edit

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class CurveTest {
    private val steps = List(256) { it / 255f }

    @Test
    fun aStraightCurveChangesNothing() = steps.forEach { assertEquals(it, Curve()(it), 1e-5f) }

    @Test
    fun theLineGoesThroughItsPointsAndNeverTurnsBack() {
        val curve = Curve(listOf(CurvePoint(0, 0), CurvePoint(60, 20), CurvePoint(70, 200), CurvePoint(200, 210), CurvePoint(255, 255)))
        curve.points.forEach { assertEquals(it.output / 255f, curve(it.input / 255f), 1e-4f) }
        steps.zipWithNext { a, b -> assertTrue(curve(b) >= curve(a) - 1e-5f, "falls at $a") }
    }

    @Test
    fun aNewPointDoesNotMoveTheLine() {
        val before = Curve().add(128).move(1, CurvePoint(128, 170))
        val after = before.add(60)
        assertEquals(4, after.points.size)
        steps.forEach { assertTrue(abs(before(it) - after(it)) < 0.04f, "moved at $it") }
    }

    @Test
    fun pointsStayInOrder() {
        val curve = Curve().add(100).add(150)
        assertEquals(CurvePoint(150 - Curve.MIN_GAP, 255), curve.move(1, CurvePoint(400, 400)).points[1])
        assertEquals(CurvePoint(150 - Curve.MIN_GAP - 50, 0), curve.move(1, CurvePoint(94, -5)).points[1])
        assertSame(curve, curve.add(102))
    }

    @Test
    fun theEndsCannotBeRemoved() {
        val curve = Curve().add(100)
        assertSame(curve, curve.remove(0))
        assertSame(curve, curve.remove(2))
        assertEquals(Curve(), curve.remove(1))
    }

    @Test
    fun theEndsCanMoveInwards() {
        val curve = Curve().move(0, CurvePoint(40, 0)).move(1, CurvePoint(220, 255))
        assertEquals(0f, curve(0.1f))
        assertEquals(1f, curve(0.9f))
    }
}
