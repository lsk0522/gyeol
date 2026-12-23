package io.github.lsk0522.gyeol.library

import android.content.Context
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.lsk0522.gyeol.GyeolApp
import io.github.lsk0522.gyeol.MainActivity
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.AppSettings
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Records the screen, then opens that video from the video tab. */
@RunWith(AndroidJUnit4::class)
class VideoPlaybackTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val app = ApplicationProvider.getApplicationContext<Context>() as GyeolApp

    @Test
    fun aVideoFromTheGalleryPlays() {
        LibraryPermissions.toRequest.forEach { shell("pm grant ${app.packageName} $it") }
        rule.waitUntil(TIMEOUT) { app.settingsStore.settings.value != null }
        app.settingsStore.update { AppSettings(welcomed = true) }
        app.library.refresh()
        rule.waitForIdle()

        val file = "/sdcard/Movies/gyeol-test-${System.currentTimeMillis()}.mp4"
        shell("mkdir -p /sdcard/Movies")
        val recording = startShell("screenrecord --size 640x360 --time-limit 5 $file")
        // A still screen would make a video of a single picture.
        repeat(5) {
            tap(R.string.tab_menu)
            Thread.sleep(500)
            tap(R.string.tab_video)
            Thread.sleep(500)
        }
        recording()
        shell("am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file://$file")

        val video = hasContentDescription(rule.activity.getString(R.string.video_taken, "", "").substringBefore(","), true) and
            hasClickAction()
        rule.waitUntil(TIMEOUT) { rule.onAllNodes(video).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodes(video).onFirst().performClick()

        val bar = hasContentDescription(rule.activity.getString(R.string.viewer_position))
        rule.waitUntil(TIMEOUT) {
            rule.onAllNodes(bar).fetchSemanticsNodes()
                .any { it.config[SemanticsProperties.ProgressBarRangeInfo].current > 500 }
        }
        shell("rm $file")
    }

    private fun tap(text: Int) =
        rule.onAllNodes(hasText(rule.activity.getString(text)) and hasClickAction()).onFirst().performClick()

    private companion object {
        const val TIMEOUT = 20_000L
    }
}
