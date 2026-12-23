package io.github.lsk0522.gyeol.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AppIconTest {
    @Test
    fun followsTheAppUnlessFixed() {
        assertTrue(IconChoice().isDark(appIsDark = true))
        assertFalse(IconChoice().isDark(appIsDark = false))
        assertTrue(IconChoice(mode = ThemeMode.DARK).isDark(appIsDark = false))
        assertFalse(IconChoice(mode = ThemeMode.LIGHT).isDark(appIsDark = true))
    }

    @Test
    fun unknownSavedIconFallsBackToTheDefault() {
        AppIcon.entries.forEach { assertEquals(it, AppIcon.decode(it.id)) }
        assertEquals(AppIcon.SILK, AppIcon.decode("gone"))
        assertEquals(AppIcon.SILK, AppIcon.decode(null))
    }
}
