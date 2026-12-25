package io.github.lsk0522.gyeol

import android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import io.github.lsk0522.gyeol.core.AppSettings
import io.github.lsk0522.gyeol.core.LibraryAccess
import io.github.lsk0522.gyeol.core.MediaKind
import io.github.lsk0522.gyeol.core.auto.AutoSettings
import io.github.lsk0522.gyeol.core.auto.Style
import io.github.lsk0522.gyeol.library.FakeGallery
import io.github.lsk0522.gyeol.library.LibraryPermissions
import io.github.lsk0522.gyeol.ui.License
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/** Every screen but the editor's. */
class ScreenshotTest(name: String, qualifiers: String, fontScale: Float) : Screenshots(name, qualifiers, fontScale) {
    @Test
    fun allScreens() {
        prepare()
        rule.setContent { App() }

        shoot("photo_denied")
        tap(R.string.tab_settings)
        shoot("settings")
        rule.onNode(hasText(string(R.string.settings_donate))).performScrollTo()
        shoot("settings_end")
        rule.onNode(hasText(string(R.string.settings_correction))).performScrollTo()
        tap(R.string.tab_auto)
        tap(R.string.auto_at_once)
        shoot("settings_auto")
        tap(R.string.tab_settings)
        tap(R.string.settings_bar)
        shoot("settings_bar")
        tap(R.string.tab_settings)
        tap(R.string.settings_theme)
        shoot("settings_theme")
        tap(R.string.tab_settings)
        tap(R.string.settings_scene)
        shoot("settings_scene")
        tap(R.string.tab_settings)
        tap(R.string.settings_icon)
        shoot("settings_icon")
        tap(R.string.icon_follow)
        shoot("settings_icon_fixed")
        tap(R.string.tab_settings)
        tap(R.string.settings_format)
        shoot("settings_saving")
        tap(R.string.tab_settings)
        tap(R.string.settings_about)
        shoot("settings_about")
        tap(R.string.about_licenses)
        shoot("settings_licenses")
        License.entries.indices.forEach { index ->
            rule.onAllNodes(hasText(string(R.string.about_read_license)))[index].performScrollTo().performClick()
            rule.waitUntil(TIMEOUT) { rule.onAllNodes(hasText(string(R.string.about_read_license))).fetchSemanticsNodes().isEmpty() }
            awaitPhotos()
            if (index == 1) shoot("settings_license")
            rule.onAllNodes(hasContentDescription(string(R.string.back))).onFirst().performClick()
        }
        tap(R.string.tab_menu)
        tap(R.string.tab_recent)
        shoot("recent_empty")
    }

    @Test
    fun introduction() {
        prepare()
        seeTheIntroduction("intro")
    }

    @Test
    fun introductionInAWideWindow() {
        prepare()
        RuntimeEnvironment.setQualifiers("+land")
        seeTheIntroduction("intro_wide")
    }

    private fun seeTheIntroduction(name: String) {
        settings = AppSettings()
        rule.setContent { App() }
        // Its pictures come from another thread, and the name turns only once they are there.
        awaitPhotos()
        shoot("${name}_1_question")
        rule.mainClock.autoAdvance = false
        rule.mainClock.advanceTimeBy(2_400)
        shoot("${name}_1_turning")
        rule.mainClock.autoAdvance = true
        rule.mainClock.advanceTimeBy(4_000)
        shoot("${name}_1_answer")
        tap(R.string.intro_next)
        shoot("${name}_2_photo")
        tap(R.string.intro_next)
        tap(R.string.style_natural)
        tap(R.string.style_vivid)
        shoot("${name}_3_choose")
        tap(R.string.intro_next)
        shoot("${name}_4_adjust")
        slide(R.string.adjust_exposure, -60f)
        shoot("${name}_4_darker")
        tap(R.string.intro_next)
        shoot("${name}_5_allow")
        tap(R.string.welcome_later)
        shoot("${name}_6_start")
        assertFalse(settings.welcomed)
        tap(R.string.intro_start)
        rule.waitForIdle()
        assertTrue(settings.welcomed)
    }

    @Test
    fun galleryScreens() {
        prepare()
        gallery.fill()
        settings = AppSettings()
        rule.setContent { App() }
        tap(R.string.intro_skip)

        // Some photos allowed, then all of them.
        shadowOf(app).grantPermissions(READ_MEDIA_VISUAL_USER_SELECTED)
        app.library.refresh()
        tap(R.string.welcome_later)
        shoot("intro_start_selected")
        tap(R.string.intro_start)
        awaitPhotos()
        shoot("photo_selected")
        shadowOf(app).grantPermissions(*LibraryPermissions.toRequest)
        app.library.refresh()
        rule.waitUntil(TIMEOUT) { app.library.library(MediaKind.PHOTO).value?.access == LibraryAccess.ALL }
        gallery.add(app, FakeGallery.Row(id = 100, taken = gallery.newest + 60_000))
        rule.waitUntil(TIMEOUT) { app.library.library(MediaKind.PHOTO).value?.arrived?.isNotEmpty() == true }
        awaitPhotos()
        shoot("photo")

        rule.onAllNodes(isPhoto()).onFirst().performClick()
        awaitDescription(string(R.string.viewer_photo))
        shoot("viewer")
        rule.onNode(hasContentDescription(string(R.string.back))).performClick()
        tap(R.string.tab_video)
        rule.waitUntil(TIMEOUT) { app.library.library(MediaKind.VIDEO).value?.items?.isNotEmpty() == true }
        awaitPhotos()
        shoot("video")
    }

    @Test
    fun autoScreens() {
        openGallery()
        rule.onAllNodes(isPhoto()).onFirst().performClick()
        awaitDescription(string(R.string.viewer_photo))
        tap(R.string.viewer_auto)
        awaitDescription(string(R.string.auto_compare))
        awaitPhotos()
        shoot("auto")
        tap(R.string.style_vivid)
        slide(R.string.auto_strength, 55f)
        awaitPhotos()
        shoot("auto_changed")
        tap(R.string.auto_change)
        shoot("auto_why")
        tap(R.string.auto_why_done)
        back()

        settings = settings.copy(auto = AutoSettings(usesAi = false))
        tap(R.string.viewer_auto)
        awaitDescription(string(R.string.auto_compare))
        tap(R.string.scene_portrait)
        awaitPhotos()
        shoot("auto_without_ai")
        back()

        settings = settings.copy(auto = AutoSettings(appliesAtOnce = true, style = Style.VIVID))
        tap(R.string.viewer_auto)
        awaitDescription(string(R.string.auto_compare))
        awaitPhotos()
        shoot("auto_at_once")
        back()
        back()
        tap(R.string.tab_menu)
        tap(R.string.tab_auto)
        shoot("auto_start")
    }

    @Test
    fun manyPhotos() {
        openGallery()
        tap(R.string.select)
        repeat(6) { rule.onAllNodes(isPhoto())[if (it < 2) it else it + 1].performClick() }
        awaitPhotos()
        shoot("select")
        // One less fits on a small screen.
        val count = if (rule.onAllNodes(hasText(plural(R.plurals.select_go, 6))).fetchSemanticsNodes().isEmpty()) 5 else 6
        rule.onNode(hasText(string(R.string.merge_go)) and hasClickAction()).performClick()
        awaitPhotos()
        shoot("merge")
        back()
        awaitPhotos()
        rule.onNode(hasText(plural(R.plurals.select_go, count)) and hasClickAction()).performClick()
        rule.waitUntil(TIMEOUT) { rule.onAllNodes(hasText(plural(R.plurals.batch_save, count))).fetchSemanticsNodes().isNotEmpty() }
        awaitPhotos()
        rule.onNode(hasContentDescription(string(R.string.batch_leave_out, 4))).performScrollTo().performClick()
        rule.waitForIdle()
        shoot("batch")
        tap(R.string.batch_same)
        shoot("batch_looks")
        tap(R.string.filter_warm)
        awaitPhotos()
        shoot("batch_same")
        tap(R.string.batch_each)
        rule.onNode(hasText(plural(R.plurals.batch_save, count - 1)) and hasClickAction()).performClick()
        rule.waitUntil(TIMEOUT) { tools.saver.progress.value?.done == 2 }
        awaitPhotos()
        shoot("batch_saving")
        tap(R.string.batch_stop)
        shoot("batch_stopped")
        tap(R.string.auto_saved_done)
    }
}
