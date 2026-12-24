package io.github.lsk0522.gyeol

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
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
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.lsk0522.gyeol.auto.fakeAutoTools
import io.github.lsk0522.gyeol.core.AppSettings
import io.github.lsk0522.gyeol.core.MediaKind
import io.github.lsk0522.gyeol.library.FakeGallery
import io.github.lsk0522.gyeol.library.LibraryPermissions
import io.github.lsk0522.gyeol.library.Thumbnails
import io.github.lsk0522.gyeol.ui.GyeolRoot
import io.github.lsk0522.gyeol.ui.GyeolTheme
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ShortBuffer
import org.junit.After
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Draws screens to build/outputs/roborazzi so a change in the look can be seen in CI. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = GyeolApp::class)
abstract class Screenshots(private val name: String, private val qualifiers: String, private val fontScale: Float) {
    @get:Rule
    val rule = createComposeRule()

    protected val app = ApplicationProvider.getApplicationContext<GyeolApp>()
    protected val gallery = Robolectric.setupContentProvider(FakeGallery::class.java, "media")
    private val thumbnails = Thumbnails(app)

    protected val tools = fakeAutoTools(app)

    protected var settings by mutableStateOf(AppSettings(welcomed = true))

    /** Robolectric's drawing library aborts when a background thread is the first to open a picture. */
    @Before
    fun openAPictureOnThisThread() {
        val jpeg = ByteArrayOutputStream()
        val picture = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        picture.compress(Bitmap.CompressFormat.JPEG, 90, jpeg)
        picture.copyPixelsToBuffer(ShortBuffer.allocate(8 * 8 * 2))
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(jpeg.toByteArray())))
    }

    protected fun prepare() {
        RuntimeEnvironment.setQualifiers(qualifiers)
        RuntimeEnvironment.setFontScale(fontScale)
    }

    protected fun openGallery() {
        prepare()
        gallery.fill()
        shadowOf(app).grantPermissions(*LibraryPermissions.toRequest)
        shadowOf(app).grantPermissions("android.permission.ACCESS_MEDIA_LOCATION", "android.permission.POST_NOTIFICATIONS")
        rule.setContent { App() }
        app.library.refresh()
        rule.waitUntil(TIMEOUT) { app.library.library(MediaKind.PHOTO).value?.items?.isNotEmpty() == true }
        awaitPhotos()
    }

    protected fun back() = rule.onAllNodes(hasContentDescription(string(R.string.back))).onLast().performClick()

    protected fun openEditor() {
        openGallery()
        rule.onAllNodes(isPhoto()).onFirst().performClick()
        awaitDescription(string(R.string.viewer_photo))
        tap(R.string.viewer_manual)
        awaitDescription(string(R.string.adjust_exposure))
        awaitPhotos()
    }

    protected fun slide(name: Int, to: Float) =
        rule.onNode(hasContentDescription(string(name))).performSemanticsAction(SemanticsActions.SetProgress) { it(to) }

    protected fun isPhoto() = hasContentDescription(string(R.string.photo_taken, ""), substring = true)

    /** Pictures come from another thread, so nothing in Compose knows when they are all there. */
    protected fun awaitPhotos() = repeat(5) {
        Thread.sleep(150)
        rule.waitForIdle()
    }

    protected fun awaitDescription(text: String) =
        rule.waitUntil(TIMEOUT) { rule.onAllNodes(hasContentDescription(text)).fetchSemanticsNodes().isNotEmpty() }

    @Composable
    protected fun App() {
        GyeolTheme(settings.themeMode.isDark("night" in qualifiers.split("-"))) {
            GyeolRoot(settings, app.library, thumbnails, tools, app.videoTools) { change -> settings = change(settings) }
        }
    }

    protected fun tap(id: Int, vararg args: Any) {
        val node = rule.onAllNodes(hasText(string(id, *args)) and (hasClickAction() or isToggleable())).onLast()
        runCatching { node.performScrollTo() } // Tabs in the bar have nothing to scroll.
        node.performClick()
    }

    protected fun string(id: Int, vararg args: Any) =
        app.createConfigurationContext(RuntimeEnvironment.getApplication().resources.configuration).getString(id, *args)

    protected fun plural(id: Int, count: Int) =
        app.createConfigurationContext(RuntimeEnvironment.getApplication().resources.configuration)
            .resources.getQuantityString(id, count, count)

    /** Draws the screen and checks that everyone can use it. */
    protected fun shoot(screen: String) {
        rule.onRoot().captureRoboImage("build/outputs/roborazzi/${name}_$screen.png")
        runCatching { rule.onRoot().audit(screen) }.onFailure { problems += it.message.orEmpty() }
    }

    private val problems = mutableListOf<String>()

    /** At the end, so that one run tells about every screen. */
    @After
    fun everyoneCanUseTheScreens() {
        if (problems.isNotEmpty()) fail(problems.joinToString("\n\n"))
    }

    companion object {
        const val TIMEOUT = 10_000L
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
