package io.github.lsk0522.gyeol

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import io.github.lsk0522.gyeol.ui.DarkColors
import io.github.lsk0522.gyeol.ui.GyeolColors
import io.github.lsk0522.gyeol.ui.LightColors
import org.junit.Assert.assertTrue
import org.junit.Test

/** Words must be readable for people with weaker sight: 4.5 to 1, as WCAG asks. Scene colours have their own test in core. */
class ContrastTest {
    @Test
    fun lightColorsAreReadable() = check(LightColors)

    @Test
    fun darkColorsAreReadable() = check(DarkColors)

    private fun check(colors: GyeolColors) = with(colors) {
        val surfaces = mapOf("background" to background, "bar" to bar, "page" to page, "cell" to cell, "sheet" to sheet, "field" to field)
        for ((name, surface) in surfaces) {
            for ((words, color) in mapOf("ink" to ink, "muted" to muted, "tint" to tint)) {
                val contrast = contrast(color, surface)
                // Only icons have this colour there, for which 3 to 1 is enough.
                val least = if (words == "tint" && name == "field") 3f else 4.5f
                assertTrue("$words on $name is only %.2f".format(contrast), contrast >= least)
            }
        }
        assertTrue(contrast(onTint, tint) >= 4.5f)
    }

    private fun contrast(one: Color, other: Color): Float {
        val (dark, light) = listOf(one.luminance(), other.luminance()).sorted()
        return (light + 0.05f) / (dark + 0.05f)
    }
}
