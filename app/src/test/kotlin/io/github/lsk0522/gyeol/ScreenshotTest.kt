package io.github.lsk0522.gyeol

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.lsk0522.gyeol.core.AppSettings
import io.github.lsk0522.gyeol.ui.GyeolRoot
import io.github.lsk0522.gyeol.ui.GyeolTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Draws every screen to build/outputs/roborazzi so a change in the look can be seen in CI. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = GyeolApp::class)
class ScreenshotTest(private val name: String, private val qualifiers: String, private val fontScale: Float) {
    @get:Rule
    val rule = createComposeRule()

    private var settings by mutableStateOf(AppSettings())

    @Test
    fun allScreens() {
        RuntimeEnvironment.setQualifiers(qualifiers)
        RuntimeEnvironment.setFontScale(fontScale)
        rule.setContent { App() }

        shoot("photo")
        tap(R.string.tab_menu)
        shoot("menu")
        tap(R.string.tab_settings)
        shoot("settings")
        rule.onNode(hasText(text(R.string.settings_donate))).performScrollTo()
        shoot("settings_end")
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

    @Composable
    private fun App() {
        GyeolTheme(settings.themeMode.isDark("night" in qualifiers.split("-"))) {
            GyeolRoot(settings) { change -> settings = change(settings) }
        }
    }

    private fun text(id: Int): String = ApplicationProvider.getApplicationContext<GyeolApp>()
        .createConfigurationContext(RuntimeEnvironment.getApplication().resources.configuration).getString(id)

    private fun tap(id: Int) {
        val node = rule.onAllNodes(hasText(text(id)) and (hasClickAction() or isToggleable())).onLast()
        runCatching { node.performScrollTo() } // Tabs in the bar have nothing to scroll.
        node.performClick()
    }

    private fun shoot(screen: String) = rule.onRoot().captureRoboImage("build/outputs/roborazzi/${name}_$screen.png")

    companion object {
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
