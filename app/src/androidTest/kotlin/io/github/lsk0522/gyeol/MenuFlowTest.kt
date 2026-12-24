package io.github.lsk0522.gyeol

import android.app.Activity
import android.app.Instrumentation
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Build
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.lsk0522.gyeol.core.AppSettings
import io.github.lsk0522.gyeol.core.edit.Shape
import io.github.lsk0522.gyeol.core.edit.Thing
import io.github.lsk0522.gyeol.library.Album
import io.github.lsk0522.gyeol.library.LibraryPermissions
import io.github.lsk0522.gyeol.library.shell
import io.github.lsk0522.gyeol.video.TestVideo
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** From a tool in the menu over Android's picker to that tool, in the real app. Only what is picked is made up. */
@RunWith(AndroidJUnit4::class)
class MenuFlowTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val app = ApplicationProvider.getApplicationContext<Context>() as GyeolApp
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val pickers = mutableListOf<Instrumentation.ActivityMonitor>()
    private val added = mutableListOf<Uri>()
    private val picture = File(app.cacheDir, "menu.jpg")

    @Before
    fun openTheMenu() {
        LibraryPermissions.toRequest.forEach { shell("pm grant ${app.packageName} $it") }
        if (Build.VERSION.SDK_INT < 29) shell("pm grant ${app.packageName} android.permission.WRITE_EXTERNAL_STORAGE")
        rule.waitUntil(TIMEOUT) { app.settingsStore.settings.value != null }
        app.settingsStore.update { AppSettings(welcomed = true) }
        tap(R.string.tab_menu)
    }

    @After
    fun tidyUp() {
        pickers.forEach(instrumentation::removeMonitor)
        added.forEach { app.contentResolver.delete(it, null, null) }
        picture.delete()
    }

    @Test
    fun aPhotoToolOpensWithThePickedPhoto() {
        val bitmap = Bitmap.createBitmap(1200, 900, Bitmap.Config.ARGB_8888)
        for (y in 0 until 900) for (x in 0 until 1200) bitmap.setPixel(x, y, Color.rgb(90 + x / 12, 120, 200 - y / 6))
        picture.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        pick(Uri.fromFile(picture), "image/*")

        tap(R.string.panel_blemish)
        await(R.string.edit_histogram)
        assertOpen(R.string.panel_blemish)
        assertPicked()
        tap(R.string.tab_menu)

        tap(R.string.mask_subject)
        await(R.string.edit_histogram)
        rule.waitUntil(TIMEOUT) { app.drafts.drafts.value?.firstOrNull()?.edits?.masks?.size == 1 }
        val part = app.drafts.drafts.value!!.first().edits.masks.single().parts.single()
        assertEquals(Shape.Found(Thing.SUBJECT), part.shape)
        assertOpen(R.string.panel_area)
        app.drafts.remove(Uri.fromFile(picture))
    }

    @Test
    fun aVideoToolOpensWithThePickedVideo() {
        val file = File(app.cacheDir, "menu.mp4")
        TestVideo.write(file, frames = 60) { Color.rgb(90, 120, 150) }
        added += runBlocking { Album(app).addVideo(file, "menu-${System.currentTimeMillis()}") }
        pick(added.single(), "video/*")

        tap(R.string.menu_video_tools)
        tap(R.string.panel_speed)
        await(R.string.video_split)
        assertOpen(R.string.panel_speed)
        assertPicked()
    }

    /** Answers in the place of whichever picker this Android has. */
    private fun pick(uri: Uri, type: String) {
        val answer = Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(uri))
        pickers += PICKERS.map { instrumentation.addMonitor(IntentFilter(it).apply { addDataType(type) }, answer, true) }
    }

    private fun assertPicked() = assertTrue("No picker was opened", pickers.sumOf { it.hits } > 0)

    private fun assertOpen(panel: Int) {
        rule.waitUntil(TIMEOUT) { rule.onAllNodes(hasText(text(panel)) and isSelected()).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun await(id: Int) = rule.waitUntil(TIMEOUT) {
        rule.onAllNodes(hasContentDescription(text(id)) or hasText(text(id))).fetchSemanticsNodes().isNotEmpty()
    }

    private fun tap(id: Int) {
        // Going back is called after the place that it leads to.
        val matcher = (hasText(text(id)) or hasContentDescription(text(id))) and hasClickAction()
        rule.waitUntil(TIMEOUT) { rule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
        val node = rule.onAllNodes(matcher).onFirst()
        // What is fixed on the screen has nothing to scroll.
        runCatching { node.performScrollTo() }
        node.performClick()
    }

    private fun text(id: Int) = rule.activity.getString(id)

    private companion object {
        const val TIMEOUT = 60_000L
        val PICKERS = listOf(
            "android.provider.action.PICK_IMAGES", "androidx.activity.result.contract.action.PICK_IMAGES",
            "com.google.android.gms.provider.action.PICK_IMAGES", Intent.ACTION_OPEN_DOCUMENT,
        )
    }
}
