package io.github.lsk0522.gyeol.edit

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.lsk0522.gyeol.GyeolApp
import io.github.lsk0522.gyeol.MainActivity
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.AppSettings
import io.github.lsk0522.gyeol.core.edit.Adjustment
import io.github.lsk0522.gyeol.core.edit.Edits
import io.github.lsk0522.gyeol.core.edit.Presets
import io.github.lsk0522.gyeol.core.edit.Shape
import io.github.lsk0522.gyeol.library.LibraryPermissions
import io.github.lsk0522.gyeol.library.shell
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** From the gallery through the editor to a saved photo, by touching the real app. */
@RunWith(AndroidJUnit4::class)
class EditorFlowTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val app = ApplicationProvider.getApplicationContext<Context>() as GyeolApp
    private val file = "/sdcard/Pictures/gyeol-flow-${System.currentTimeMillis()}.png"

    @Before
    fun openThePhoto() {
        LibraryPermissions.toRequest.forEach { shell("pm grant ${app.packageName} $it") }
        if (Build.VERSION.SDK_INT < 29) shell("pm grant ${app.packageName} android.permission.WRITE_EXTERNAL_STORAGE")
        else shell("pm grant ${app.packageName} android.permission.ACCESS_MEDIA_LOCATION")
        rule.waitUntil(TIMEOUT) { app.settingsStore.settings.value != null }
        app.settingsStore.update { AppSettings(welcomed = true) }
        shell("mkdir -p /sdcard/Pictures")
        shell("screencap -p $file")
        shell("am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file://$file")
        app.library.refresh()

        val photo = hasContentDescription(text(R.string.photo_taken, "").substringBefore(","), true) and hasClickAction()
        rule.waitUntil(TIMEOUT) { rule.onAllNodes(photo).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodes(photo).onFirst().performClick()
        tap(R.string.viewer_manual)
        // Only there once the graphics chip has drawn the photo and measured it.
        awaitDescription(R.string.edit_histogram)
    }

    @After
    fun tidyUp() {
        shell("rm $file")
        // Without this it would stay in the gallery's list and disturb the next test.
        shell("content delete --uri content://media/external/images/media --where _data='$file'")
    }

    @Test
    fun aChangeIsSeenKeptAndSaved() {
        val before = screen("1_opened")
        slide(R.string.adjust_exposure, -150f)
        val after = screen("2_darker")
        assertTrue("From ${brightness(before)} to ${brightness(after)}", brightness(after) < brightness(before) - 10)
        tap(R.string.edit_undo, byDescription = true)
        rule.runOnIdle { }
        tap(R.string.edit_redo, byDescription = true)

        tap(R.string.panel_curve)
        screen("3_curve")
        tap(R.string.group_crop)
        rule.onNode(hasText("1:1")).performClick()
        slide(R.string.crop_angle, 5f)
        screen("4_crop")

        tap(R.string.edit_save)
        screen("5_save")
        val count = savedPhotos().size
        rule.onNode(hasText(text(R.string.save_to_gallery))).performScrollTo().performClick()
        rule.waitUntil(TIMEOUT) { rule.onAllNodes(hasText(text(R.string.save_done))).fetchSemanticsNodes().isNotEmpty() }
        screen("6_saved")
        assertEquals(count + 1, savedPhotos().size)
        rule.onNode(hasText(text(R.string.save_finish))).performScrollTo().performClick()
        rule.waitForIdle()
        savedPhotos().forEach { app.contentResolver.delete(it, null, null) }
    }

    @Test
    fun turningTheScreenKeepsTheEdits() {
        slide(R.string.adjust_contrast, 40f)
        rule.activityRule.scenario.recreate()
        awaitDescription(R.string.edit_histogram)
        rule.onNode(hasContentDescription(text(R.string.edit_undo))).performClick()
        rule.runOnIdle { }
        tap(R.string.edit_redo, byDescription = true)
        rule.runOnIdle { }
        val draft = checkNotNull(app.drafts.drafts.value).first()
        assertEquals(40, draft.edits[Adjustment.CONTRAST])
        slide(R.string.adjust_contrast, 0f)
    }

    @Test
    fun aPresetOfAFilterWorksAfterARestart() {
        val before = screen("7_before_filter")
        tap(R.string.group_collection)
        tap(R.string.filters_mono)
        tap(R.string.filter_strong_mono)
        // The small pictures of all filters are drawn at the same time, which can take a slow emulator a while.
        var filtered = screen("8_filter")
        val end = System.currentTimeMillis() + TIMEOUT
        while (colour(filtered) >= 3 && System.currentTimeMillis() < end) filtered = screen("8_filter")
        val filter = app.drafts.drafts.value?.firstOrNull()?.edits?.filter
        assertTrue("$filter went from ${colour(before)} to ${colour(filtered)}", colour(filtered) < 3)
        tap(R.string.panel_presets)
        tap(R.string.preset_new)
        rule.onNode(hasContentDescription(text(R.string.edit_name))).performTextInput(PRESET)
        rule.onAllNodes(hasText(text(R.string.edit_save)) and hasClickAction()).onLast().performClick()
        rule.waitUntil(TIMEOUT) { app.presets.presets.value?.all?.lastOrNull()?.name == PRESET }
        val preset = app.presets.presets.value!!.all.last()

        // What a new start of the app would find.
        val file = app.filesDir.resolve("presets.txt")
        rule.waitUntil(TIMEOUT) { file.exists() && Presets.decode(file.readText()).all.lastOrNull() == preset }
        tap(R.string.edit_undo, byDescription = true)
        rule.runOnIdle { }
        tap(PRESET)
        screen("9_preset")
        assertTrue(preset.isApplied(app.drafts.drafts.value!!.first().edits))
        app.presets.update { it.without(it.all.lastIndex) }
        tap(R.string.edit_undo, byDescription = true)
    }

    @Test
    fun everyExpertToolCanBeOpened() {
        val groups = mapOf(
            R.string.group_light to listOf(R.string.panel_curve, R.string.panel_zones),
            R.string.group_color to listOf(
                R.string.panel_mix, R.string.panel_pick, R.string.panel_grade, R.string.panel_mono, R.string.panel_profile,
            ),
            R.string.group_effect to listOf(R.string.panel_vignette, R.string.panel_grain, R.string.panel_glow),
            R.string.group_detail to listOf(R.string.panel_noise),
            R.string.group_crop to listOf(R.string.panel_perspective, R.string.panel_lens),
        )
        for ((group, panels) in groups) {
            tap(group)
            for (panel in panels) {
                rule.onAllNodes(hasText(text(panel)) and hasClickAction()).onFirst().performScrollTo().performClick()
                screen("tool_${rule.activity.resources.getResourceEntryName(panel)}")
            }
        }
        // Finds lines on the graphics chip's own terms.
        tap(R.string.panel_perspective)
        tap(R.string.upright_auto)
        rule.waitForIdle()
        tap(R.string.upright_guided)
        val photo = rule.onNode(hasContentDescription(text(R.string.guide_photo)))
        photo.performTouchInput { swipe(percentOffset(0.4f, 0.3f), percentOffset(0.42f, 0.7f)) }
        photo.performTouchInput { swipe(percentOffset(0.6f, 0.3f), percentOffset(0.58f, 0.7f)) }
        screen("tool_guides")
        tap(R.string.edit_done)
        screen("tool_guided")
        rule.waitUntil(TIMEOUT) { app.drafts.drafts.value!!.first().edits[Adjustment.WARP_VERTICAL] != 0 }
        tap(R.string.edit_undo, byDescription = true)
    }

    @Test
    fun placesAreChangedAndErasedByTouch() {
        val photo = rule.onNode(hasContentDescription(text(R.string.edit_photo)))
        fun edits() = app.drafts.drafts.value?.firstOrNull()?.edits ?: Edits()
        tap(R.string.group_mask)
        tap(R.string.mask_radial)
        // Dragged a little to the right by its middle, which stays under it.
        photo.performTouchInput { swipe(center, percentOffset(0.55f, 0.5f)) }
        screen("places_2_radial")
        // The same word is at the bottom, for the whole photo.
        tap(R.string.group_light)
        // Around the middle of the mask.
        val middle = photo.fetchSemanticsNode().boundsInWindow.center
        fun brightness(screen: Bitmap) =
            Bitmap.createBitmap(screen, middle.x.toInt() - 10, middle.y.toInt() - 10, 20, 20).pixels().map { it shr 8 and 0xFF }.average()
        val before = screen("places_1_opened")
        slide(R.string.adjust_exposure, -200f)
        rule.waitUntil(TIMEOUT) { edits().masks.singleOrNull()?.edits?.get(Adjustment.EXPOSURE) == -200 }
        val radial = edits().masks.single().parts.single().shape as Shape.Radial
        assertTrue("The mask is at ${radial.middle}", radial.middle.x in 0.51f..0.7f)
        val darker = screen("places_3_darker")
        assertTrue("From ${brightness(before)} to ${brightness(darker)}", brightness(darker) < brightness(before) * 0.7f)
        assertEquals(0, edits()[Adjustment.EXPOSURE])

        tap(R.string.panel_area)
        tap(R.string.mask_new)
        tap(R.string.mask_subject)
        rule.waitUntil(TIMEOUT) { edits().masks.size == 2 }
        screen("places_4_subject")

        rule.onAllNodes(hasText(text(R.string.group_erase)) and hasClickAction()).onLast().performClick()
        photo.performTouchInput { swipe(percentOffset(0.4f, 0.5f), percentOffset(0.6f, 0.52f)) }
        screen("places_5_painted")
        tap(R.string.erase_go)
        rule.waitUntil(TIMEOUT) { edits().repairs.size == 1 }
        screen("places_6_erased")
        tap(R.string.edit_undo, byDescription = true)
        rule.waitUntil(TIMEOUT) { edits().repairs.isEmpty() }

        tap(R.string.group_effect)
        // At the end of a row that a narrow screen does not show all of.
        rule.onNode(hasText(text(R.string.panel_lens_blur)) and hasClickAction()).performScrollTo().performClick()
        awaitDescription(R.string.blur_amount)
        slide(R.string.blur_amount, 60f)
        screen("places_7_blurred")
        assertEquals(60, edits()[Adjustment.LENS_BLUR])
        repeat(8) { rule.onNode(hasContentDescription(text(R.string.edit_undo))).performClick() }
    }

    private fun savedPhotos(): List<Uri> {
        val all = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val name = MediaStore.MediaColumns.DISPLAY_NAME
        return app.contentResolver.query(all, arrayOf("_id"), "$name LIKE '%\\_Gyeol%' ESCAPE '\\'", null, null)!!.use {
            buildList { while (it.moveToNext()) add(Uri.withAppendedPath(all, it.getString(0))) }
        }
    }

    /** The whole screen as a person sees it, kept for the report. */
    private fun screen(name: String): Bitmap {
        rule.waitForIdle()
        // The graphics chip draws on its own time.
        Thread.sleep(1500)
        rule.waitForIdle()
        // Kept outside of the app, which is removed after the tests.
        shell("mkdir -p $SCREENS")
        shell("screencap -p $SCREENS/$name.png")
        val shot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        return shot.copy(Bitmap.Config.ARGB_8888, false)
    }

    /** How far the photo is from grey. */
    private fun colour(screen: Bitmap): Double {
        val part = Bitmap.createBitmap(screen, screen.width / 4, screen.height / 6, screen.width / 4, screen.height / 4)
        return part.pixels().map { maxOf(it shr 16 and 0xFF, it shr 8 and 0xFF, it and 0xFF) - minOf(it shr 16 and 0xFF, it shr 8 and 0xFF, it and 0xFF) }
            .average()
    }

    private fun brightness(screen: Bitmap): Double {
        // The photo is in the upper half.
        val part = Bitmap.createBitmap(screen, 0, screen.height / 6, screen.width, screen.height / 4)
        return part.pixels().map { it shr 8 and 0xFF }.average()
    }

    private fun slide(name: Int, to: Float) =
        rule.onNode(hasContentDescription(text(name))).performSemanticsAction(SemanticsActions.SetProgress) { it(to) }

    private fun awaitDescription(id: Int) =
        rule.waitUntil(TIMEOUT) { rule.onAllNodes(hasContentDescription(text(id))).fetchSemanticsNodes().isNotEmpty() }

    private fun tap(id: Int, byDescription: Boolean = false) = tap(text(id), byDescription)

    private fun tap(name: String, byDescription: Boolean = false) {
        val matcher = if (byDescription) hasContentDescription(name) else hasText(name) and hasClickAction()
        rule.waitUntil(TIMEOUT) { rule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodes(matcher).onFirst().performClick()
    }

    private fun text(id: Int, vararg args: Any) = rule.activity.getString(id, *args)

    private companion object {
        const val TIMEOUT = 30_000L
        const val PRESET = "Grey days"
        const val SCREENS = "/data/local/tmp/gyeol-screens"
    }
}
