package io.github.lsk0522.gyeol

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.core.app.ActivityOptionsCompat
import io.github.lsk0522.gyeol.core.MediaKind
import io.github.lsk0522.gyeol.core.edit.Shape
import io.github.lsk0522.gyeol.core.edit.Thing
import io.github.lsk0522.gyeol.library.LibraryPermissions
import io.github.lsk0522.gyeol.library.uri
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.Shadows.shadowOf

/** Tools that are chosen in the menu, before there is a photo. */
class MenuScreenshotTest(name: String, qualifiers: String, fontScale: Float) : Screenshots(name, qualifiers, fontScale) {
    /** What the user picks next. */
    private var picks = emptyList<Uri>()
    private var asked: Intent? = null

    private val picker = object : ActivityResultRegistryOwner {
        override val activityResultRegistry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
                asked = contract.createIntent(app, input)
                @Suppress("UNCHECKED_CAST")
                dispatchResult(requestCode, (if (contract.parseResult(0, null) is List<*>) picks else picks.firstOrNull()) as O)
            }
        }
    }

    private fun openMenu() {
        prepare()
        gallery.fill()
        shadowOf(app).grantPermissions(*LibraryPermissions.toRequest)
        rule.setContent { CompositionLocalProvider(LocalActivityResultRegistryOwner provides picker) { App() } }
        app.library.refresh()
        rule.waitUntil(TIMEOUT) { app.library.library(MediaKind.PHOTO).value?.items?.isNotEmpty() == true }
        picks = app.library.library(MediaKind.PHOTO).value!!.items.map { it.uri }.take(3)
        tap(R.string.tab_menu)
    }

    private val search get() = rule.onNode(hasContentDescription(string(R.string.menu_search)))

    private fun isOpen(panel: Int) = rule.onNode(hasText(string(panel)) and isSelected() and hasClickAction()).assertExists()

    @Test
    fun menuScreens() {
        openMenu()
        shoot("menu")
        rule.onNode(hasText(string(R.string.panel_eyes))).performScrollTo()
        shoot("menu_erase")
        rule.onNode(hasText(string(R.string.merge_panorama))).performScrollTo()
        shoot("menu_end")
        tap(R.string.menu_video_tools)
        rule.onNode(hasText(string(R.string.group_time))).performScrollTo()
        shoot("menu_videos")
        rule.onNode(hasText(string(R.string.tool_stabilize))).performScrollTo()
        shoot("menu_videos_end")
        search.performScrollTo().performTextInput(string(R.string.panel_noise))
        shoot("menu_found")
        search.performTextReplacement(string(R.string.mask_sky))
        shoot("menu_found_mask")
        search.performTextReplacement("zzz")
        rule.onNode(hasText(string(R.string.menu_no_results))).assertIsDisplayed()
        search.performTextReplacement(string(R.string.panel_presets))
        tap(R.string.panel_presets)
        shoot("menu_presets")
    }

    @Test
    fun aToolOpensWithThePickedPhoto() {
        openMenu()
        tap(R.string.panel_blemish)
        awaitDescription(string(R.string.blemish_amount))
        assertEquals("image/*", asked?.type)
        awaitPhotos()
        isOpen(R.string.panel_blemish)
        shoot("menu_opened")
        back()

        // A value that was found opens where it can be changed.
        search.performTextInput(string(R.string.adjust_dehaze))
        // The same is found for videos, further down.
        rule.onAllNodes(hasText(string(R.string.adjust_dehaze)) and hasClickAction() and !hasSetTextAction()).onFirst().performScrollTo().performClick()
        awaitDescription(string(R.string.adjust_dehaze))
        isOpen(R.string.panel_texture)
        back()

        // Nothing is picked, so nothing happens.
        search.performTextReplacement("")
        picks = emptyList()
        tap(R.string.panel_curve)
        search.assertExists()
    }

    @Test
    fun aMaskIsMadeOfThePickedPhoto() {
        openMenu()
        fun masks() = tools.editor.drafts.drafts.value?.firstOrNull()?.edits?.masks.orEmpty()
        repeat(2) {
            // The second time, the mask is already there.
            tap(R.string.mask_sky)
            awaitPhotos()
            rule.waitUntil(TIMEOUT) { masks().isNotEmpty() }
            awaitPhotos()
            assertEquals(listOf(Shape.Found(Thing.SKY)), masks().single().parts.map { it.shape })
            isOpen(R.string.panel_area)
            if (it == 0) shoot("menu_mask")
            back()
        }
        tap(R.string.mask_brush)
        awaitDescription(string(R.string.mask_size))
        shoot("menu_brush")
        assertEquals(1, masks().size)
    }

    @Test
    fun severalPhotosArePickedForSomeTools() {
        openMenu()
        val all = picks
        picks = all.take(1)
        tap(R.string.menu_hdr)
        rule.onNode(hasText(string(R.string.menu_pick_two))).performScrollTo().assertIsDisplayed()
        shoot("menu_pick_two")
        picks = all
        tap(R.string.menu_hdr)
        rule.onNode(hasText(string(R.string.merge_title))).assertExists()
        rule.waitUntil(TIMEOUT) { rule.onAllNodes(hasText(string(R.string.merge_hdr)) and isSelected()).fetchSemanticsNodes().isNotEmpty() }
        back()
        rule.onNode(hasText(string(R.string.menu_pick_two))).assertDoesNotExist()
        tap(R.string.merge_panorama)
        rule.waitUntil(TIMEOUT) { rule.onAllNodes(hasText(string(R.string.merge_panorama)) and isSelected()).fetchSemanticsNodes().isNotEmpty() }
        back()
        tap(R.string.menu_batch)
        rule.waitUntil(TIMEOUT) { rule.onAllNodes(hasText(plural(R.plurals.batch_save, 3))).fetchSemanticsNodes().isNotEmpty() }
    }
}
