package io.github.lsk0522.gyeol

import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.core.net.toUri
import io.github.lsk0522.gyeol.core.edit.Adjustment
import io.github.lsk0522.gyeol.core.edit.Edits
import io.github.lsk0522.gyeol.core.video.Source
import io.github.lsk0522.gyeol.core.video.VideoEdits
import io.github.lsk0522.gyeol.edit.Draft
import io.github.lsk0522.gyeol.video.VideoDraft
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Without a graphics chip the preview stays as it was opened, but everything around it is real. */
class EditorScreenshotTest(name: String, qualifiers: String, fontScale: Float) : Screenshots(name, qualifiers, fontScale) {
    @Test
    fun editorScreens() {
        openEditor()
        slide(R.string.adjust_exposure, 35f)
        slide(R.string.adjust_highlights, -46f)
        shoot("editor_light")
        tap(R.string.panel_curve)
        rule.onNode(hasContentDescription(string(R.string.curve_graph))).performTouchInput {
            click(percentOffset(0.75f, 0.25f))
        }
        shoot("editor_curve")
        tap(R.string.group_color)
        shoot("editor_color")
        tap(R.string.group_effect)
        shoot("editor_effect")
        tap(R.string.group_detail)
        shoot("editor_sharpen")
        tap(R.string.panel_noise)
        shoot("editor_noise")
        tap(R.string.group_crop)
        rule.onNode(hasText("4:5")).performClick()
        slide(R.string.crop_angle, 1.5f)
        shoot("editor_crop")
        tap(R.string.edit_save)
        awaitPhotos()
        shoot("save")
        rule.onNode(hasText(string(R.string.save_note))).performScrollTo()
        shoot("save_end")
        repeat(3) { rule.onAllNodes(hasContentDescription(string(R.string.back))).onLast().performClick() }
        tap(R.string.tab_expert)
        awaitPhotos()
        shoot("expert")
        tap(R.string.tab_menu)
        tap(R.string.tab_recent)
        awaitPhotos()
        shoot("recent")
    }

    @Test
    fun editsCanBeDeletedFromTheList() {
        openGallery()
        val brighter = Edits().with(Adjustment.EXPOSURE, 35)
        val now = System.currentTimeMillis()
        val store = tools.editor.drafts
        repeat(3) { store.put(Draft("content://media/$it".toUri(), brighter, editedAt = now - (it + 1) * DAY)) }
        repeat(2) { store.put(Draft("content://media/1$it".toUri(), brighter, editedAt = now - (it + 1) * DAY, isSaved = true)) }
        val film = "content://media/20".toUri()
        val films = app.videoTools.drafts
        films.put(VideoDraft(film, VideoEdits(Source("$film", 1920, 1080, 6_000_000)).split(2_000_000), editedAt = now), null)
        rule.waitUntil(TIMEOUT) { store.drafts.value?.size == 5 && films.drafts.value?.size == 1 }
        tap(R.string.tab_expert)
        awaitPhotos()
        shoot("expert_list")
        val trash = hasContentDescription(string(R.string.recent_delete_named, ""), substring = true) and hasClickAction()

        // The newest one is the video. Asking changes nothing yet.
        rule.onAllNodes(trash).onFirst().performScrollTo().performClick()
        shoot("recent_delete_ask")
        tap(R.string.edit_cancel)
        assertEquals(1, films.drafts.value?.size)
        rule.onAllNodes(trash).onFirst().performClick()
        tap(R.string.recent_delete)
        rule.waitUntil(TIMEOUT) { films.drafts.value?.isEmpty() == true }
        assertEquals(5, store.drafts.value?.size)

        // Only the list it belongs to becomes empty.
        tap(R.string.tab_menu)
        tap(R.string.tab_recent)
        awaitPhotos()
        shoot("recent_lists")
        rule.onAllNodes(hasText(string(R.string.recent_delete_all)) and hasClickAction()).onFirst().performScrollTo().performClick()
        rule.onNode(hasText(plural(R.plurals.recent_delete_all_ask, 3))).assertIsDisplayed()
        shoot("recent_delete_all_ask")
        tap(R.string.recent_delete)
        rule.waitUntil(TIMEOUT) { store.drafts.value?.size == 2 }
        assertTrue(store.drafts.value.orEmpty().all { it.isSaved })
        tap(R.string.recent_delete_all)
        tap(R.string.recent_delete)
        rule.waitUntil(TIMEOUT) { store.drafts.value?.isEmpty() == true }
        rule.onNode(hasText(string(R.string.recent_empty))).assertIsDisplayed()
    }

    @Test
    fun collectionScreens() {
        openEditor()
        slide(R.string.adjust_exposure, 35f)
        tap(R.string.group_collection)
        tap(R.string.filter_clear)
        awaitPhotos()
        shoot("editor_filters")
        tap(R.string.panel_presets)
        tap(R.string.preset_new)
        shoot("editor_preset_new")
        tap(R.string.edit_save)
        awaitPhotos()
        tap(R.string.preset_numbered, 1)
        shoot("editor_presets")
        tap(R.string.preset_copy)
        tap(R.string.group_light)
        slide(R.string.adjust_exposure, -20f)
        tap(R.string.group_collection)
        tap(R.string.panel_presets)
        awaitPhotos()
        tap(R.string.preset_paste)
        shoot("editor_paste")
        tap(R.string.edit_cancel)
        tap(R.string.panel_mine)
        shoot("editor_mine")
        tap(R.string.tools_pick)
        shoot("editor_tools")
        back()
        rule.onNode(hasContentDescription(string(R.string.edit_history))).performClick()
        awaitPhotos()
        shoot("editor_history")
        tap(R.string.history_versions)
        tap(R.string.version_add)
        awaitPhotos()
        shoot("editor_versions")
        tap(R.string.edit_done)
        back()
        back()
        tap(R.string.tab_expert)
        tap(R.string.panel_presets)
        awaitPhotos()
        shoot("presets")
        back()
        tap(R.string.tab_menu)
        tap(R.string.tab_filter)
        shoot("filter_start")
    }

    @Test
    fun findingScreens() {
        openEditor()
        slide(R.string.adjust_contrast, 12f)
        rule.onNode(hasContentDescription(string(R.string.find_tool))).performClick()
        shoot("editor_find")
        tap(R.string.find_hazy)
        shoot("editor_found")
        rule.onNode(hasContentDescription(string(R.string.find_keep, string(R.string.adjust_dehaze)))).performClick()
        assertTrue(Adjustment.DEHAZE in settings.tools.all)
        tap(R.string.find_apply, "${string(R.string.adjust_dehaze)} +30")
        val dehaze = rule.onNode(hasContentDescription(string(R.string.adjust_dehaze)))
        dehaze.assert(hasStateDescription("+30"))
        dehaze.performTouchInput { longClick(percentOffset(0.05f, if (height > 60 * density) 0.2f else 0.5f)) }
        rule.onNode(hasText(string(R.string.help_dehaze))).assertIsDisplayed()
        shoot("editor_explain")
    }

    @Test
    fun maskScreens() {
        openEditor()
        tap(R.string.group_mask)
        shoot("mask_new")
        tap(R.string.mask_sky)
        awaitPhotos()
        shoot("mask_area")
        tap(R.string.mask_subtract)
        shoot("mask_subtract")
        tap(R.string.mask_brush)
        shoot("mask_brush")
        photo().performTouchInput { swipe(percentOffset(0.3f, 0.5f), percentOffset(0.6f, 0.45f)) }
        shoot("mask_painted")
        tap(R.string.mask_part_done)
        awaitPhotos()
        shoot("mask_parts")
        tab(R.string.group_light)
        slide(R.string.adjust_exposure, -60f)
        shoot("mask_light")
        for ((name, panel) in listOf(
            "color" to R.string.group_color, "effect" to R.string.group_effect, "detail" to R.string.group_detail,
        )) {
            tab(panel)
            shoot("mask_$name")
        }
        tab(R.string.panel_area)
        tap(R.string.mask_new)
        tap(R.string.mask_radial)
        shoot("mask_radial")
        photo().performTouchInput { swipe(center, percentOffset(0.35f, 0.45f)) }
        tap(R.string.mask_part_done)
        tap(R.string.mask_new)
        tap(R.string.mask_colors)
        photo().performTouchInput { click(percentOffset(0.5f, 0.42f)) }
        shoot("mask_colors")
        tap(R.string.mask_part_done)
        tap(R.string.mask_new)
        tap(R.string.mask_linear)
        shoot("mask_linear")
        tap(R.string.mask_part_done)
        tap(R.string.mask_new)
        tap(R.string.mask_person)
        awaitPhotos()
        tap(R.string.mask_person_number, 2)
        tap(R.string.mask_face)
        awaitPhotos()
        shoot("mask_people")
        tap(R.string.mask_choose)
        awaitPhotos()
        tap(R.string.mask_more)
        shoot("mask_more")
        tap(R.string.edit_rename)
        shoot("mask_rename")
        tap(R.string.edit_cancel)
        tap(R.string.mask_new)
        tap(R.string.mask_landscape)
        awaitPhotos()
        shoot("mask_landscape")
        tap(R.string.mask_water)
        awaitPhotos()
        rule.onNode(hasContentDescription(string(R.string.edit_history))).performClick()
        awaitPhotos()
        shoot("mask_history")
    }

    @Test
    fun eraseScreens() {
        openEditor()
        tap(R.string.group_erase)
        photo().performTouchInput { swipe(percentOffset(0.3f, 0.5f), percentOffset(0.6f, 0.45f)) }
        shoot("erase_object")
        tab(R.string.erase_go)
        awaitPhotos()
        shoot("erase_done")
        tap(R.string.panel_heal)
        photo().performTouchInput { click(percentOffset(0.4f, 0.5f)) }
        awaitPhotos()
        shoot("erase_heal")
        tap(R.string.panel_blemish)
        slide(R.string.blemish_amount, 40f)
        awaitPhotos()
        shoot("erase_blemish")
        tap(R.string.panel_red_eye)
        tap(R.string.red_eye_find)
        awaitPhotos()
        shoot("erase_red_eye")
        tap(R.string.group_effect)
        tap(R.string.panel_lens_blur)
        slide(R.string.blur_amount, 50f)
        awaitPhotos()
        shoot("editor_blur")
    }

    @Test
    fun remadeScreens() {
        openEditor()
        tap(R.string.panel_hdr)
        shoot("editor_hdr")
        tap(R.string.group_detail)
        tap(R.string.panel_restore)
        shoot("editor_restore")
        tap(R.string.group_erase)
        tap(R.string.panel_dust)
        awaitPhotos()
        shoot("erase_dust")
        tap(R.string.panel_people)
        awaitPhotos()
        shoot("erase_people")
        tap(R.string.panel_eyes)
        shoot("erase_eyes")
        tap(R.string.eyes_open)
        awaitPhotos()
        shoot("eyes")
        back()
        tap(R.string.group_crop)
        tap(R.string.panel_margins)
        shoot("editor_margins")
        tap(R.string.margins_open)
        awaitPhotos()
        shoot("margins")
        back()
        tap(R.string.group_effect)
        tap(R.string.panel_motion)
        tap(R.string.motion_open)
        awaitPhotos()
        shoot("motion")
        back()
    }

    @Test
    fun theAiIsAskedFor() {
        settings = settings.copy(auto = settings.auto.copy(usesAi = false))
        openEditor()
        tap(R.string.group_mask)
        tap(R.string.mask_sky)
        shoot("mask_ask")
        assertFalse(settings.auto.usesAi)
        tap(R.string.ai_ask_yes)
        awaitPhotos()
        assertTrue(settings.auto.usesAi)
        rule.onNode(hasText(string(R.string.mask_add))).assertIsDisplayed()
    }

    /** The same words are at the bottom, for the whole photo. */
    private fun tab(name: Int) = rule.onAllNodes(hasText(string(name)) and hasClickAction()).onFirst().performClick()

    private fun photo() = rule.onNode(hasContentDescription(string(R.string.edit_photo)))

    @Test
    fun expertScreens() {
        openEditor()
        tap(R.string.panel_zones)
        slide(R.string.zone_darks, -20f)
        shoot("editor_zones")
        tap(R.string.group_color)
        tap(R.string.panel_mix)
        tap(R.string.mix_rub)
        shoot("editor_mix")
        tap(R.string.panel_pick)
        shoot("editor_pick_empty")
        rule.onNode(hasContentDescription(string(R.string.pick_color))).performClick()
        rule.onNode(hasContentDescription(string(R.string.edit_photo))).performTouchInput { click(center) }
        slide(R.string.adjust_hue, -20f)
        shoot("editor_pick")
        tap(R.string.panel_grade)
        shoot("editor_grade")
        tap(R.string.panel_mono)
        tap(R.string.panel_mono)
        shoot("editor_mono")
        tap(R.string.panel_profile)
        awaitPhotos()
        shoot("editor_profile")
        tap(R.string.group_effect)
        tap(R.string.panel_vignette)
        shoot("editor_vignette")
        tap(R.string.panel_grain)
        shoot("editor_grain")
        tap(R.string.panel_glow)
        shoot("editor_glow")
        tap(R.string.group_crop)
        tap(R.string.panel_perspective)
        shoot("editor_warp")
        tap(R.string.upright_guided)
        rule.onNode(hasContentDescription(string(R.string.guide_photo))).performTouchInput {
            swipe(percentOffset(0.3f, 0.35f), percentOffset(0.32f, 0.65f))
        }
        rule.onNode(hasContentDescription(string(R.string.guide_photo))).performTouchInput {
            down(percentOffset(0.7f, 0.35f))
            moveTo(percentOffset(0.68f, 0.65f))
        }
        shoot("guides")
        rule.onNode(hasContentDescription(string(R.string.guide_photo))).performTouchInput { up() }
        tap(R.string.edit_done)
        tap(R.string.panel_lens)
        shoot("editor_lens")
    }

    private companion object {
        const val DAY = 86_400_000L
    }
}
