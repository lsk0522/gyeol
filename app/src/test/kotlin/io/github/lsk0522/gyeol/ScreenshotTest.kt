package io.github.lsk0522.gyeol

import android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.lsk0522.gyeol.core.AppSettings
import io.github.lsk0522.gyeol.auto.fakeAutoTools
import io.github.lsk0522.gyeol.core.LibraryAccess
import io.github.lsk0522.gyeol.core.auto.AutoSettings
import io.github.lsk0522.gyeol.core.auto.Style
import io.github.lsk0522.gyeol.core.MediaKind
import io.github.lsk0522.gyeol.library.FakeGallery
import io.github.lsk0522.gyeol.library.LibraryPermissions
import io.github.lsk0522.gyeol.library.Thumbnails
import io.github.lsk0522.gyeol.ui.GyeolRoot
import io.github.lsk0522.gyeol.ui.GyeolTheme
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ShortBuffer
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Draws every screen to build/outputs/roborazzi so a change in the look can be seen in CI. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = GyeolApp::class)
class ScreenshotTest(private val name: String, private val qualifiers: String, private val fontScale: Float) {
    @get:Rule
    val rule = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<GyeolApp>()
    private val gallery = Robolectric.setupContentProvider(FakeGallery::class.java, "media")
    private val thumbnails = Thumbnails(app)

    private val tools = fakeAutoTools(app)

    private var settings by mutableStateOf(AppSettings(welcomed = true))

    /** Robolectric's drawing library aborts when a background thread is the first to open a picture. */
    @Before
    fun openAPictureOnThisThread() {
        val jpeg = ByteArrayOutputStream()
        val picture = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        picture.compress(Bitmap.CompressFormat.JPEG, 90, jpeg)
        picture.copyPixelsToBuffer(ShortBuffer.allocate(8 * 8 * 2))
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(jpeg.toByteArray())))
    }

    @Test
    fun allScreens() {
        RuntimeEnvironment.setQualifiers(qualifiers)
        RuntimeEnvironment.setFontScale(fontScale)
        rule.setContent { App() }

        shoot("photo_denied")
        tap(R.string.tab_menu)
        shoot("menu")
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
    }

    @Test
    fun galleryScreens() {
        RuntimeEnvironment.setQualifiers(qualifiers)
        RuntimeEnvironment.setFontScale(fontScale)
        gallery.fill()
        settings = AppSettings()
        rule.setContent { App() }
        shoot("welcome")

        // Some photos allowed, then all of them.
        shadowOf(app).grantPermissions(READ_MEDIA_VISUAL_USER_SELECTED)
        app.library.refresh()
        tap(R.string.welcome_later)
        awaitPhotos()
        shoot("photo_selected")
        shadowOf(app).grantPermissions(*LibraryPermissions.toRequest)
        app.library.refresh()
        rule.waitUntil(TIMEOUT) { app.library.library(MediaKind.PHOTO).value?.access == LibraryAccess.ALL }
        gallery.add(app, FakeGallery.Row(id = 100, taken = System.currentTimeMillis()))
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
        rule.onNode(hasText(plural(R.plurals.select_go, 6)) and hasClickAction()).performClick()
        rule.waitUntil(TIMEOUT) { rule.onAllNodes(hasText(plural(R.plurals.batch_save, 6))).fetchSemanticsNodes().isNotEmpty() }
        awaitPhotos()
        rule.onNode(hasContentDescription(string(R.string.batch_leave_out, 4))).performScrollTo().performClick()
        rule.waitForIdle()
        shoot("batch")
        rule.onNode(hasText(plural(R.plurals.batch_save, 5)) and hasClickAction()).performClick()
        rule.waitUntil(TIMEOUT) { tools.saver.progress.value?.done == 2 }
        awaitPhotos()
        shoot("batch_saving")
        tap(R.string.batch_stop)
        shoot("batch_stopped")
        tap(R.string.auto_saved_done)
    }

    private fun openGallery() {
        RuntimeEnvironment.setQualifiers(qualifiers)
        RuntimeEnvironment.setFontScale(fontScale)
        gallery.fill()
        shadowOf(app).grantPermissions(*LibraryPermissions.toRequest)
        shadowOf(app).grantPermissions("android.permission.ACCESS_MEDIA_LOCATION", "android.permission.POST_NOTIFICATIONS")
        rule.setContent { App() }
        app.library.refresh()
        rule.waitUntil(TIMEOUT) { app.library.library(MediaKind.PHOTO).value?.items?.isNotEmpty() == true }
        awaitPhotos()
    }

    private fun back() = rule.onAllNodes(hasContentDescription(string(R.string.back))).onLast().performClick()

    /** Without a graphics chip the preview stays as it was opened, but everything around it is real. */
    @Test
    fun editorScreens() {
        RuntimeEnvironment.setQualifiers(qualifiers)
        RuntimeEnvironment.setFontScale(fontScale)
        gallery.fill()
        shadowOf(app).grantPermissions(*LibraryPermissions.toRequest)
        rule.setContent { App() }
        app.library.refresh()
        rule.waitUntil(TIMEOUT) { app.library.library(MediaKind.PHOTO).value?.items?.isNotEmpty() == true }
        awaitPhotos()
        rule.onAllNodes(isPhoto()).onFirst().performClick()
        awaitDescription(string(R.string.viewer_photo))
        tap(R.string.viewer_manual)
        awaitDescription(string(R.string.adjust_exposure))
        awaitPhotos()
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
    }

    private fun slide(name: Int, to: Float) =
        rule.onNode(hasContentDescription(string(name))).performSemanticsAction(SemanticsActions.SetProgress) { it(to) }

    private fun isPhoto() = hasContentDescription(string(R.string.photo_taken, ""), substring = true)

    /** Pictures come from another thread, so nothing in Compose knows when they are all there. */
    private fun awaitPhotos() = repeat(5) {
        Thread.sleep(150)
        rule.waitForIdle()
    }

    private fun awaitDescription(text: String) =
        rule.waitUntil(TIMEOUT) { rule.onAllNodes(hasContentDescription(text)).fetchSemanticsNodes().isNotEmpty() }

    @Composable
    private fun App() {
        GyeolTheme(settings.themeMode.isDark("night" in qualifiers.split("-"))) {
            GyeolRoot(settings, app.library, thumbnails, tools) { change -> settings = change(settings) }
        }
    }

    private fun tap(id: Int) {
        val node = rule.onAllNodes(hasText(string(id)) and (hasClickAction() or isToggleable())).onLast()
        runCatching { node.performScrollTo() } // Tabs in the bar have nothing to scroll.
        node.performClick()
    }

    private fun string(id: Int, vararg args: Any) =
        app.createConfigurationContext(RuntimeEnvironment.getApplication().resources.configuration).getString(id, *args)

    private fun plural(id: Int, count: Int) =
        app.createConfigurationContext(RuntimeEnvironment.getApplication().resources.configuration)
            .resources.getQuantityString(id, count, count)

    private fun shoot(screen: String) = rule.onRoot().captureRoboImage("build/outputs/roborazzi/${name}_$screen.png")

    companion object {
        private const val TIMEOUT = 10_000L
        private const val PHONE = "w412dp-h892dp"

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun cases() = listOf(
            arrayOf<Any>("ko_light", "ko-$PHONE-notnight-xhdpi", 1f),
            arrayOf<Any>("ko_dark", "ko-$PHONE-night-xhdpi", 1f),
            arrayOf<Any>("en_light", "en-$PHONE-notnight-xhdpi", 1f),
            arrayOf<Any>("en_small_large_text", "en-w360dp-h640dp-notnight-xhdpi", 1.5f),
        )
    }
}
