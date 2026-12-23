package io.github.lsk0522.gyeol.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SceneColorsTest {
    @Test
    fun everyColorKeepsItsTextReadable() {
        val picks = SceneColors.Palette + listOf(0x000000, 0xFFFFFF, 0xFFFF00, 0x0000FF, 0x808080).map(::Rgb)
        for (scene in Scene.entries) for (dark in listOf(false, true)) {
            val accents = picks.map { SceneColors().with(scene, it).accent(scene, dark) } +
                SceneColors().accent(scene, dark)
            accents.forEach {
                assertTrue(it.fill.contrastWith(it.content) >= 4.5, "$scene dark=$dark ${it.fill.toHex()}")
            }
        }
    }

    @Test
    fun readableColorIsShownExactlyAsPicked() {
        val teal = Rgb(0x0B748E)
        assertEquals(teal, SceneColors.readable(teal, dark = false))
    }

    @Test
    fun paletteHasNoDuplicatesAndNeedsNoAdjustment() {
        assertEquals(18, SceneColors.Palette.toSet().size)
        SceneColors.Palette.forEach { assertEquals(it, SceneColors.readable(it, dark = false)) }
    }

    @Test
    fun changingOneSceneLeavesTheOthers() {
        val colors = SceneColors().with(Scene.NIGHT, Rgb(0x0B748E))
        assertEquals(Rgb(0x0B748E), colors.picked(Scene.NIGHT))
        assertEquals(Scene.PORTRAIT.light, colors.accent(Scene.PORTRAIT, dark = false).fill)
        assertEquals(Scene.PORTRAIT.dark, colors.accent(Scene.PORTRAIT, dark = true).fill)
    }

    @Test
    fun hsvRoundTripKeepsTheColor() {
        (Scene.entries.flatMap { listOf(it.light, it.dark) } + SceneColors.Palette + Rgb(0) + Rgb(0xFFFFFF))
            .forEach { assertEquals(it, it.toHsv().toRgb()) }
    }

    @Test
    fun readsColorCodes() {
        assertEquals(Rgb(0x0B7A4B), Rgb.parse("#0B7A4B"))
        assertEquals(Rgb(0x0B7A4B), Rgb.parse(" 0b7a4b "))
        listOf("", "#FFF", "#GGGGGG", "+12345", "#0B7A4B0").forEach { assertNull(Rgb.parse(it), it) }
        assertEquals("#00000A", Rgb(10).toHex())
    }
}
