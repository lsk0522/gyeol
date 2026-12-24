package io.github.lsk0522.gyeol.video

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Build
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.lsk0522.gyeol.GyeolApp
import io.github.lsk0522.gyeol.MainActivity
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.audit
import io.github.lsk0522.gyeol.core.AppSettings
import io.github.lsk0522.gyeol.core.edit.Adjustment
import io.github.lsk0522.gyeol.core.video.SECOND
import io.github.lsk0522.gyeol.library.Album
import io.github.lsk0522.gyeol.library.LibraryPermissions
import io.github.lsk0522.gyeol.library.shell
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.junit.runner.RunWith

/** From the gallery to a saved video, by touching the real app. */
@RunWith(AndroidJUnit4::class)
class VideoFlowTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val app = ApplicationProvider.getApplicationContext<Context>() as GyeolApp
    private val added = mutableListOf<Uri>()

    /** Two scenes: two dark seconds and two bright ones. */
    @Before
    fun openTheVideo() {
        LibraryPermissions.toRequest.forEach { shell("pm grant ${app.packageName} $it") }
        if (Build.VERSION.SDK_INT < 29) shell("pm grant ${app.packageName} android.permission.WRITE_EXTERNAL_STORAGE")
        else shell("pm grant ${app.packageName} android.permission.ACCESS_MEDIA_LOCATION")
        if (Build.VERSION.SDK_INT >= 33) shell("pm grant ${app.packageName} android.permission.POST_NOTIFICATIONS")
        rule.waitUntil(TIMEOUT) { app.settingsStore.settings.value != null }
        app.settingsStore.update { AppSettings(welcomed = true) }
        val file = File(app.cacheDir, "flow.mp4")
        TestVideo.write(file, frames = 120) { if (it < 60) Color.rgb(40, 50, 70) else Color.rgb(190, 180, 150) }
        added += runBlocking { Album(app).addVideo(file, "flow-${System.currentTimeMillis()}") }
        app.library.refresh()

        tap(R.string.tab_video)
        val video = hasContentDescription(text(R.string.video_taken, "", "").substringBefore(","), true) and hasClickAction()
        rule.waitUntil(TIMEOUT) { rule.onAllNodes(video).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodes(video).onFirst().performClick()
    }

    /** Shows what was on the screen when something went wrong. */
    @get:Rule
    val watcher = object : TestWatcher() {
        override fun failed(e: Throwable, description: Description) {
            shell("mkdir -p $SCREENS")
            shell("screencap -p $SCREENS/failed_${description.methodName}.png")
        }
    }

    /** What would keep someone from using a screen. All of it is told at the end. */
    private val problems = mutableListOf<String>()

    @After
    fun tidyUp() {
        added.forEach { app.contentResolver.delete(it, null, null) }
        if (problems.isNotEmpty()) fail(problems.joinToString("\n\n"))
    }

    @Test
    fun aVideoIsCutChangedAndSaved() {
        tap(R.string.viewer_manual)
        await(R.string.video_split)
        val before = screen("video_1_opened")
        seek(1f)
        tap(R.string.video_split)
        assertEquals(2, draft().clips.size)
        screen("video_2_split")

        tap(R.string.panel_speed)
        screen("video_3_speed")
        tap("2×")
        rule.waitUntil(TIMEOUT) { draft().clips[1].speed == 200 }
        assertEquals(2.5, draft().length / SECOND.toDouble(), 0.05)
        tap(R.string.panel_order)
        screen("video_4_order")
        tap(R.string.group_sound)
        slide(R.string.video_volume, 50f)
        screen("video_5_sound")

        tap(R.string.group_light)
        seek(0.5f)
        slide(R.string.adjust_exposure, 150f)
        val brighter = screen("video_6_brighter")
        assertTrue("From ${brightness(before)} to ${brightness(brighter)}", brightness(brighter) > brightness(before) + 15)
        rule.waitUntil(TIMEOUT) { draft().clips[0].edits[Adjustment.EXPOSURE] == 150 }
        tap(R.string.video_look_everywhere)
        rule.waitUntil(TIMEOUT) { draft().clips[1].edits[Adjustment.EXPOSURE] == 150 }

        // The line moves on by itself, over the cut and to the end.
        seek(0f)
        tap(R.string.viewer_play, byDescription = true)
        rule.waitUntil(TIMEOUT) { position() > 1.2f }
        screen("video_7_playing")
        rule.waitUntil(TIMEOUT) { position() > 2.4f }

        tap(R.string.edit_save)
        await(R.string.save_to_gallery)
        screen("video_8_save")
        save()
        assertEquals(2.5, length(added.last()), 0.15)
    }

    /** The frame that is seen goes with it, and so does the place where the line stood. */
    @Test
    fun theLastPieceCanBeRemovedAndBroughtBack() {
        // The sound is a little longer than the four seconds of picture on some phones.
        val whole = length(added.last())
        tap(R.string.viewer_manual)
        await(R.string.video_split)
        seek(3f)
        tap(R.string.video_split)
        tap(R.string.video_remove)
        assertEquals(3.0, draft().length / SECOND.toDouble(), 0.05)
        screen("video_cut_1_removed")
        tap(R.string.edit_undo, byDescription = true)
        assertEquals(whole, draft().length / SECOND.toDouble(), 0.05)
        tap(R.string.edit_redo, byDescription = true)
        assertEquals(1, draft().clips.size)
        tap(R.string.group_light)
        slide(R.string.adjust_exposure, 150f)
        rule.waitUntil(TIMEOUT) { draft().clips[0].edits[Adjustment.EXPOSURE] == 150 }
        screen("video_cut_2_brighter")
    }

    @Test
    fun everySceneIsCorrectedByItself() {
        tap(R.string.viewer_auto)
        rule.waitUntil(2 * TIMEOUT) { rule.onAllNodes(hasText(text(R.string.auto_save))).fetchSemanticsNodes().isNotEmpty() }
        screen("video_auto_1_first")
        val second = hasText(text(R.string.video_scene_plain, 2), true) and hasClickAction()
        rule.onNode(second).performScrollTo().performClick()
        rule.waitUntil(TIMEOUT) { position() > 2f }
        tap(R.string.style_vivid)
        screen("video_auto_2_second")
        tap(R.string.auto_edit)
        await(R.string.video_split)
        assertEquals(2, draft().clips.size)
        screen("video_auto_3_editor")
        rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        await(R.string.auto_save)
        // Nothing has to be looked at again.
        rule.onNode(second).assertExists()
        rule.onNode(hasText(text(R.string.auto_save))).performScrollTo()
        save(R.string.auto_save)
        assertEquals(4.0, length(added.last()), 0.15)
    }

    private fun save(key: Int = R.string.save_to_gallery) {
        rule.onNode(hasText(text(key))).performScrollTo().performClick()
        rule.waitUntil("Saving starts", TIMEOUT) { app.videoSaver.now.value != null }
        // On a fast computer, so short a video is finished before this screen can be looked at.
        rule.waitUntil("The screen for saving", TIMEOUT) {
            app.videoSaver.now.value !is VideoSaving.Working || shows(R.string.video_saving)
        }
        screen("video_9_saving")
        rule.waitUntil(4 * TIMEOUT) { app.videoSaver.now.value !is VideoSaving.Working }
        val saved = app.videoSaver.now.value
        assertTrue("$saved", saved is VideoSaving.Done)
        added += (saved as VideoSaving.Done).uri
        await(R.string.video_saved)
        screen("video_10_saved")
        tap(R.string.auto_saved_done)
        rule.waitForIdle()
    }

    private fun length(uri: Uri): Double = app.videoTools.let { tools ->
        runBlocking { tools.files.open(uri) }!!.length / SECOND.toDouble()
    }

    /** What was kept last. */
    private fun draft() = rule.runOnIdle { }.let {
        rule.waitUntil(TIMEOUT) { app.videoTools.drafts.drafts.value?.isNotEmpty() == true }
        Thread.sleep(300)
        app.videoTools.drafts.drafts.value!!.first().edits
    }

    private val line get() = hasContentDescription(text(R.string.video_timeline))

    private fun position() =
        rule.onNode(line).fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current

    private fun seek(seconds: Float) {
        rule.onNode(line).performSemanticsAction(SemanticsActions.SetProgress) { it(seconds) }
        rule.waitForIdle()
        Thread.sleep(1500)
    }

    /** The whole screen as a person sees it, kept for the report. */
    private fun screen(name: String): Bitmap {
        // The graphics chip and the decoder take their own time.
        Thread.sleep(1500)
        shell("mkdir -p $SCREENS")
        shell("screencap -p $SCREENS/$name.png")
        runCatching { rule.onAllNodes(isRoot()).onLast().audit(name) }.onFailure { problems += it.message.orEmpty() }
        return InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot().copy(Bitmap.Config.ARGB_8888, false)
    }

    private fun brightness(screen: Bitmap): Double {
        val part = Bitmap.createBitmap(screen, screen.width / 4, screen.height / 5, screen.width / 2, screen.height / 8)
        return IntArray(part.width * part.height).also { part.getPixels(it, 0, part.width, 0, 0, part.width, part.height) }
            .map { it shr 8 and 0xFF }.average()
    }

    private fun slide(name: Int, to: Float) {
        rule.onNode(hasContentDescription(text(name))).performSemanticsAction(SemanticsActions.SetProgress) { it(to) }
        rule.waitForIdle()
    }

    private fun shows(id: Int) = rule.onAllNodes(hasText(text(id))).fetchSemanticsNodes().isNotEmpty()

    private fun await(id: Int) = rule.waitUntil(TIMEOUT) { shows(id) }

    private fun tap(id: Int, byDescription: Boolean = false) = tap(text(id), byDescription)

    private fun tap(name: String, byDescription: Boolean = false) {
        val matcher = if (byDescription) hasContentDescription(name) else hasText(name) and hasClickAction()
        rule.waitUntil(TIMEOUT) { rule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
        // On a small screen, part of a panel lies below its edge, where a touch would hit something else.
        val scrolls = matcher and hasAnyAncestor(hasScrollAction())
        if (rule.onAllNodes(scrolls).fetchSemanticsNodes().isNotEmpty()) rule.onAllNodes(scrolls).onFirst().performScrollTo()
        rule.onAllNodes(matcher).onFirst().performClick()
        rule.waitForIdle()
    }

    private fun text(id: Int, vararg args: Any) = rule.activity.getString(id, *args)

    private companion object {
        const val TIMEOUT = 40_000L
        const val SCREENS = "/data/local/tmp/gyeol-screens"
    }
}
