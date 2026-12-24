package io.github.lsk0522.gyeol

import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import io.github.lsk0522.gyeol.core.edit.Adjustment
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
}
