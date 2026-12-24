package io.github.lsk0522.gyeol

import io.github.lsk0522.gyeol.core.edit.OnlyForPhotos
import io.github.lsk0522.gyeol.ui.Panel
import io.github.lsk0522.gyeol.ui.ToolGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The video editor must not offer what does nothing to a video. */
class VideoToolsTest {
    @Test
    fun videosHaveNoToolsForPhotos() {
        assertTrue(ToolGroup.OfVideos.none { it == ToolGroup.MASK || it == ToolGroup.ERASE })
        val panels = ToolGroup.OfVideos.flatMap { it.panelsFor(isVideo = true) }
        for (panel in panels) {
            // The panel for the lens leaves the profile out itself.
            val useless = if (panel == Panel.LENS) emptyList() else panel.adjustments.filter { it in OnlyForPhotos }
            assertEquals("$panel offers $useless", emptyList<Any>(), useless)
        }
        assertTrue(panels.none { it == Panel.MARGINS || it == Panel.MOTION })
    }

    @Test
    fun photosHaveAllOfTheirTools() {
        assertTrue(ToolGroup.OfPhotos.all { group -> group.panelsFor(isVideo = false) == group.panels.toList() })
        assertTrue(ToolGroup.OfPhotos.none { group -> Panel.TRIM in group.panels || Panel.SOUND in group.panels })
    }
}
