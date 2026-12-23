package io.github.lsk0522.gyeol.core.auto

import io.github.lsk0522.gyeol.core.Scene
import kotlin.math.ln
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SubjectTest {
    @Test
    fun theHeadPicksTheHighestScore() {
        // Two inputs. Food likes the first, night the second.
        val numbers = FloatArray(Subject.entries.size * 3)
        numbers[Subject.FOOD.ordinal * 3] = 5f
        numbers[Subject.NIGHT.ordinal * 3 + 1] = 5f
        val head = SubjectHead(numbers)
        assertEquals(Subject.FOOD, head.guess(floatArrayOf(1f, 0f)).subject)
        assertEquals(Subject.NIGHT, head.guess(floatArrayOf(0f, 2f)).subject)
        assertTrue(head.guess(floatArrayOf(0f, 2f)).confidence > 0.99f)
        assertEquals(1f / Subject.entries.size, head.guess(floatArrayOf(0f, 0f)).confidence, 0.001f)
    }

    @Test
    fun anUnsureGuessIsNotBelieved() {
        assertEquals(Subject.OTHER, Reading.subjectOf(Guess(Subject.FOOD, 0.3f), emptyList()))
        assertEquals(Subject.FOOD, Reading.subjectOf(Guess(Subject.FOOD, 0.6f), emptyList()))
        assertEquals(Subject.OTHER, Reading.subjectOf(null, emptyList()))
    }

    @Test
    fun aLargeFaceMakesAPortrait() {
        val face = Face(0.3f, 0.3f, 0.6f, 0.6f, 0.9f)
        assertEquals(Subject.PORTRAIT, Reading.subjectOf(Guess(Subject.LANDSCAPE, 0.9f), listOf(face)))
        assertEquals(Subject.ANIMAL, Reading.subjectOf(Guess(Subject.ANIMAL, 0.9f), listOf(face)), "Pets have faces too")
        val far = Face(0.3f, 0.3f, 0.35f, 0.35f, 0.9f)
        assertEquals(Subject.LANDSCAPE, Reading.subjectOf(Guess(Subject.LANDSCAPE, 0.9f), listOf(far)))
    }

    @Test
    fun readsFacesAndDropsRepeats() {
        val boxes = FloatArray(FaceReader.PLACES * FaceReader.NUMBERS_PER_PLACE)
        val scores = FloatArray(FaceReader.PLACES) { -20f }
        // The two places in the square 8, 8 of the fine grid, both seeing a face 32 pixels wide.
        for (i in listOf(272, 273)) {
            scores[i] = ln(9f) + i % 2
            boxes[i * 16 + 2] = 32f
            boxes[i * 16 + 3] = 32f
        }
        val face = FaceReader.read(boxes, scores).single()
        assertEquals(8.5f / 16 - 0.125f, face.left, 0.001f)
        assertEquals(0.0625f, face.area, 0.001f)
        // The photo filled only the upper half of the square.
        assertEquals(1f, FaceReader.read(boxes, scores, height = 0.5f).single().bottom, 0.001f)
    }

    @Test
    fun lightGivesItsColorOnlyWithoutASubject() {
        val dark = Measures.of(ramp(0f, 0.3f))
        assertEquals(Scene.LOW_LIGHT, Reading.of(Subject.INDOOR, dark, Shot(iso = 3200)).scene)
        assertEquals(Scene.LANDSCAPE, Reading.of(Subject.LANDSCAPE, dark, Shot(iso = 3200)).scene)
    }
}
