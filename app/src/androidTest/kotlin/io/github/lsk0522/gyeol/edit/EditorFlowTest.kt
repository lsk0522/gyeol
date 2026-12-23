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
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.lsk0522.gyeol.GyeolApp
import io.github.lsk0522.gyeol.MainActivity
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.AppSettings
import io.github.lsk0522.gyeol.core.edit.Adjustment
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

    private fun brightness(screen: Bitmap): Double {
        // The photo is in the upper half.
        val part = Bitmap.createBitmap(screen, 0, screen.height / 6, screen.width, screen.height / 4)
        return part.pixels().map { it shr 8 and 0xFF }.average()
    }

    private fun slide(name: Int, to: Float) =
        rule.onNode(hasContentDescription(text(name))).performSemanticsAction(SemanticsActions.SetProgress) { it(to) }

    private fun awaitDescription(id: Int) =
        rule.waitUntil(TIMEOUT) { rule.onAllNodes(hasContentDescription(text(id))).fetchSemanticsNodes().isNotEmpty() }

    private fun tap(id: Int, byDescription: Boolean = false) {
        val matcher = if (byDescription) hasContentDescription(text(id)) else hasText(text(id)) and hasClickAction()
        rule.waitUntil(TIMEOUT) { rule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodes(matcher).onFirst().performClick()
    }

    private fun text(id: Int, vararg args: Any) = rule.activity.getString(id, *args)

    private companion object {
        const val TIMEOUT = 30_000L
        const val SCREENS = "/data/local/tmp/gyeol-screens"
    }
}
