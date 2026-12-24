package io.github.lsk0522.gyeol

import io.github.lsk0522.gyeol.ui.Panel
import io.github.lsk0522.gyeol.ui.PhotoMenu
import io.github.lsk0522.gyeol.ui.ToolGroup
import io.github.lsk0522.gyeol.ui.ToolStart
import io.github.lsk0522.gyeol.ui.MaskShapes
import io.github.lsk0522.gyeol.ui.VideoMenu
import org.junit.Assert.assertEquals
import org.junit.Test

class MenuToolsTest {
    /** Filters and presets have rows of their own, and what is done inside of a mask starts with the mask. */
    private val elsewhere = ToolGroup.COLLECTION.panels.toSet() + ToolGroup.MASK.panels - Panel.MASK_AREA

    /** A finished tool that nobody can find in the menu is as good as none. */
    @Test
    fun everyToolIsInTheMenu() {
        assertEquals(ToolGroup.OfPhotos.flatMap { it.panelsFor(isVideo = false) }.toSet() - elsewhere, PhotoMenu.flatMap { it.panels.asList() }.toSet())
        assertEquals(ToolGroup.OfVideos.flatMap { it.panelsFor(isVideo = true) }.toSet() - elsewhere, VideoMenu.flatMap { it.panels.asList() }.toSet())
    }

    @Test
    fun everyToolIsInItsOwnGroupOnce() = listOf(PhotoMenu, VideoMenu).forEach { menu ->
        menu.forEach { row -> row.panels.forEach { assertEquals(row.group, it.group) } }
        val all = menu.flatMap { it.panels.asList() }
        assertEquals(all.distinct(), all)
    }

    @Test
    fun whatWasChosenSurvivesARestart() = MaskShapes.forEach { shape ->
        val start = ToolStart(Panel.MASK_AREA, shape = shape)
        assertEquals(start, ToolStart.restore(start.save()))
    }
}
