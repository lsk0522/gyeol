package io.github.lsk0522.gyeol.core

import io.github.lsk0522.gyeol.core.Destination.EXPERT
import io.github.lsk0522.gyeol.core.Destination.FILTER
import io.github.lsk0522.gyeol.core.Destination.MENU
import io.github.lsk0522.gyeol.core.Destination.PHOTO
import io.github.lsk0522.gyeol.core.Destination.SETTINGS
import io.github.lsk0522.gyeol.core.Destination.VIDEO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class BottomBarTest {
    private val default = BottomBar.Default

    @Test
    fun menuCannotBeRemoved() {
        assertFalse(default.canRemove(MENU))
        assertEquals(default, default.remove(MENU))
    }

    @Test
    fun keepsAtLeastThreeTabs() {
        val smallest = default.remove(PHOTO).remove(VIDEO)
        assertEquals(listOf(MENU, EXPERT, SETTINGS), smallest.tabs)
        assertEquals(smallest, smallest.remove(SETTINGS))
    }

    @Test
    fun holdsAtMostFiveTabs() {
        assertEquals(default, default.add(FILTER))
        assertEquals(listOf(PHOTO, VIDEO, MENU, EXPERT, FILTER), default.remove(SETTINGS).add(FILTER).tabs)
    }

    @Test
    fun moveStopsAtTheEnds() {
        assertEquals(listOf(VIDEO, PHOTO, MENU, EXPERT, SETTINGS), default.move(PHOTO, 1).tabs)
        assertEquals(default, default.move(PHOTO, -1))
        assertEquals(default, default.move(SETTINGS, 1))
        assertEquals(default, default.move(FILTER, 1))
    }

    @Test
    fun survivesSavingAndLoading() {
        val bar = default.remove(VIDEO).add(FILTER).move(FILTER, -2)
        assertEquals(bar, BottomBar.decode(bar.encode()))
    }

    @Test
    fun brokenSavedValuesFallBackToDefault() {
        listOf(null, "", "photo,menu", "photo,video,settings", "menu,menu,menu").forEach {
            assertEquals(default, BottomBar.decode(it), "saved as $it")
        }
        assertEquals(listOf(MENU, PHOTO, VIDEO), BottomBar.decode("menu,gone,photo,video").tabs)
    }
}
