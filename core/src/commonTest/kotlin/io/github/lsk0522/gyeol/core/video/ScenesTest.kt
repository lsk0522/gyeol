package io.github.lsk0522.gyeol.core.video

import io.github.lsk0522.gyeol.core.auto.AutoSettings
import io.github.lsk0522.gyeol.core.auto.Choice
import io.github.lsk0522.gyeol.core.auto.Measures
import io.github.lsk0522.gyeol.core.auto.PhotoFacts
import io.github.lsk0522.gyeol.core.auto.Style
import io.github.lsk0522.gyeol.core.auto.picture
import io.github.lsk0522.gyeol.core.edit.Adjustment.CONTRAST
import io.github.lsk0522.gyeol.core.edit.Adjustment.EXPOSURE
import io.github.lsk0522.gyeol.core.edit.Picture
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ScenesTest {
    private val frame = SECOND / 30

    /** A landscape of soft hills that is [moved] sideways. [kind] decides its colours. */
    private fun place(kind: Int, moved: Float = 0f, light: Float = 1f): Picture = picture(160, 90) { x, y ->
        val hill = 0.5f + 0.5f * sin((x + moved) / 23f * (1 + kind % 2)) * sin(y / 17f + kind)
        when (kind) {
            0 -> Triple(hill * 0.4f * light, hill * 0.7f * light, 0.9f * light)
            1 -> Triple(0.9f * light, hill * 0.5f * light, 0.2f * light)
            else -> Triple(hill * 0.15f, hill * 0.1f, 0.2f)
        }
    }

    private fun cutsOf(length: Long, look: (Long) -> Picture): Pair<List<Long>, Int> {
        var looked = 0
        val cuts = SceneFinder.cuts(SceneFinder.times(length).map { Still(it, look(it)) }, frame, length) { time ->
            looked++
            (time / frame * frame).let { Still(it, look(it)) }
        }
        return cuts to looked
    }

    @Test
    fun cutsAreFoundToTheFrame() {
        val places = listOf(3_300_000L, 7_233_333L)
        val (cuts, looked) = cutsOf(12 * SECOND) { time -> place(places.count { time >= it }, time / 1e5f) }
        assertEquals(2, cuts.size, "$cuts")
        places.zip(cuts) { real, found -> assertTrue(found - real in -1000..frame, "$real was found at $found") }
        assertTrue(looked < 20, "Looked $looked times")
    }

    /** Some phones cannot read every frame of a large video. */
    @Test
    fun aCutStaysWhenItCannotBeLookedAtClosely() {
        val stills = SceneFinder.times(6 * SECOND).map { Still(it, place(if (it < 3 * SECOND) 0 else 1, it / 1e5f)) }
        assertEquals(listOf(3 * SECOND), SceneFinder.cuts(stills, frame, 6 * SECOND) { null })
        // The ones around the cut are missing too.
        val fewer = stills.filter { it.time !in 2 * SECOND..3 * SECOND }
        assertEquals(1, SceneFinder.cuts(fewer, frame, 6 * SECOND) { null }.size)
    }

    @Test
    fun aMovingCameraIsNoCut() {
        // A quick pan: the picture is a completely different one each second.
        assertEquals(emptyList(), cutsOf(10 * SECOND) { time -> place(0, time / 1e4f) }.first)
        // And light that comes on slowly.
        assertEquals(emptyList(), cutsOf(10 * SECOND) { time -> place(1, light = 0.3f + 0.7f * time / (10 * SECOND)) }.first)
    }

    @Test
    fun aFlashIsNoScene() {
        val (cuts, _) = cutsOf(6 * SECOND) { time -> place(if (time in 2_950_000..3_050_000) 1 else 0) }
        assertTrue(cuts.size <= 1, "$cuts")
    }

    private fun scene(light: (Int) -> Float): Scene {
        val measures = List(8) { Measures.of(place(0, light = light(it))) }
        return Scene(0, 8 * SECOND, 0, PhotoFacts(1920, 1080, measures[0]), measures.mapIndexed { i, it -> Glimpse(i * SECOND, it) })
    }

    @Test
    fun steadyLightGetsOneLook() {
        // A few percent up and down, as when clouds pass or somebody walks by.
        val scene = scene { 0.6f + 0.03f * sin(it * PI.toFloat() / 2) }
        assertEquals(emptyList(), scene.keys(scene.plan(Choice(), AutoSettings())))
    }

    @Test
    fun changingLightIsFollowedWithoutJumps() {
        val scene = scene { 0.25f + 0.09f * it }
        val plan = scene.plan(Choice(style = Style.entries[0], strength = 100), AutoSettings())
        val keys = scene.keys(plan)
        assertEquals(8, keys.size)
        val exposures = keys.map { it.edits[EXPOSURE] }
        assertTrue(exposures.first() - exposures.last() >= 40, "$exposures")
        assertTrue(exposures.zipWithNext { a, b -> abs(a - b) }.max() <= 60, "$exposures")
        // Everything but the light is the same all the time.
        assertEquals(1, keys.map { it.edits.with(EXPOSURE, 0)[CONTRAST] }.toSet().size)
    }

    @Test
    fun oneChoiceCanGoToAllScenes() {
        val choice = VideoChoice(List(3) { Choice() }).with(1, Choice(style = Style.entries[1]))
        assertEquals(listOf(null, Style.entries[1], null), choice.scenes.map { it.style })
        val same = choice.sameEverywhere(true, Style.entries[2], 60)
        assertTrue(same.scenes.all { it.style == Style.entries[2] && it.strength == 60 })
        assertTrue(same.with(0, Choice(strength = 20, style = Style.entries[0])).scenes.all { it.strength == 20 })
    }
}
