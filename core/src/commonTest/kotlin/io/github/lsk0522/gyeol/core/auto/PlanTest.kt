package io.github.lsk0522.gyeol.core.auto

import io.github.lsk0522.gyeol.core.edit.Adjustment
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class PlanTest {
    private val dark = PhotoFacts(4000, 3000, Measures.of(ramp(0f, 0.3f)), guess = Guess(Subject.LANDSCAPE, 0.9f))

    @Test
    fun leavesNothingOpenWhenTheUserChoseNothing() {
        val plan = dark.plan(Choice(), AutoSettings())
        assertEquals(Subject.LANDSCAPE, plan.reading.subject)
        assertTrue(plan.reading.subjectWasSeen)
        assertEquals(Taste.DEFAULT_STRENGTH, plan.strength)
        assertTrue(Problem.DARK in plan.answered)
    }

    @Test
    fun theUserAlwaysComesFirst() {
        val choice = Choice(Subject.FOOD, Style.MOOD, 40, Keep(light = true))
        val plan = dark.plan(choice, AutoSettings(taste = Taste().learned(Subject.FOOD, Style.VIVID, 100)))
        assertEquals(Subject.FOOD, plan.reading.subject)
        assertFalse(plan.reading.subjectWasSeen)
        assertEquals(Style.MOOD, plan.style)
        assertEquals(40, plan.strength)
        assertEquals(0, plan.edits[Adjustment.EXPOSURE])
        assertFalse(Problem.DARK in plan.answered)
    }

    @Test
    fun aTasteIsUsedOnlyWhileItIsKeptUp() {
        var settings = AutoSettings()
        repeat(5) { settings = settings.learned(Subject.LANDSCAPE, Style.MOOD, 50) }
        assertEquals(Style.MOOD, dark.plan(Choice(), settings).style)
        assertNotEquals(Taste.DEFAULT_STRENGTH, dark.plan(Choice(), settings).strength)
        val off = settings.copy(learns = false)
        assertNotEquals(Style.MOOD, dark.plan(Choice(), off).style)
        assertEquals(off, off.learned(Subject.LANDSCAPE, Style.VIVID, 90))
    }

    @Test
    fun withoutAiThePhotoIsStillCorrected() {
        val facts = PhotoFacts(4000, 3000, dark.measures)
        val plan = facts.plan(Choice(), AutoSettings(usesAi = false))
        assertEquals(Subject.OTHER, plan.reading.subject)
        assertTrue(plan.edits[Adjustment.EXPOSURE] > 0)
    }

    @Test
    fun atZeroThePhotoIsAsItWas() {
        assertTrue(dark.plan(Choice(strength = 0), AutoSettings()).edits.isUnchanged)
    }

    @Test
    fun choicesCanBeWrittenDown() {
        listOf(Choice(), Choice(Subject.NIGHT, Style.VIVID, 35, Keep(light = true, tilt = true)), Choice(strength = 0))
            .forEach { assertEquals(it, Choice.decode(it.encode())) }
        assertEquals(Choice(strength = 100), Choice.decode("subject=ghost;strength=900;new=1"))
    }

    @Test
    fun shrinkingAverages() {
        val small = grey(100, 50) { x, _ -> if (x % 2 == 0) 0f else 1f }.shrunk(10, 10)
        assertEquals(100, small.pixels.size)
        small.pixels.forEach { assertEquals(128, it and 0xFF) }
        // More pixels than there are repeats them.
        assertEquals(400, small.shrunk(20, 20).pixels.size)
    }
}
