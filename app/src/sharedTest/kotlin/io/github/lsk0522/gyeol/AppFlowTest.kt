package io.github.lsk0522.gyeol

import android.content.Context
import android.content.Intent
import androidx.annotation.StringRes
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.lsk0522.gyeol.core.AppIcon
import io.github.lsk0522.gyeol.core.AppSettings
import io.github.lsk0522.gyeol.core.BottomBar
import io.github.lsk0522.gyeol.core.Destination
import io.github.lsk0522.gyeol.core.IconChoice
import io.github.lsk0522.gyeol.core.Scene
import io.github.lsk0522.gyeol.core.SceneColors
import io.github.lsk0522.gyeol.core.ThemeMode
import io.github.lsk0522.gyeol.ui.label
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Walks through the real app. Runs on the JVM and on Android itself. */
@RunWith(AndroidJUnit4::class)
class AppFlowTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val app: GyeolApp = ApplicationProvider.getApplicationContext<Context>() as GyeolApp

    @Before
    fun startFresh() {
        onApp { AppSettings(welcomed = true) }
        openTab(Destination.PHOTO)
    }

    @Test
    fun everyTabOpens() {
        BottomBar.Default.tabs.forEach { tab ->
            openTab(tab)
            tab(tab).assertIsSelected()
            title(tab.label).assertExists()
        }
    }

    @Test
    fun removedTabIsStillReachableFromTheMenu() {
        openSettings(R.string.settings_bar)
        rule.onNode(hasContentDescription(text(R.string.bar_remove_tab, text(R.string.tab_settings)))).performClick()
        assertEquals(4, tabCount())

        openTab(Destination.MENU)
        rule.onNode(hasText(text(R.string.tab_settings)) and hasClickAction()).performClick()
        title(R.string.tab_settings).assertExists()
        tab(Destination.MENU).assertIsSelected()

        pressBack()
        title(R.string.tab_menu).assertExists()
    }

    @Test
    fun fullBarRefusesAnotherTabUntilThereIsRoom() {
        val addFilter = hasContentDescription(text(R.string.bar_add_tab, text(R.string.tab_filter)))
        openSettings(R.string.settings_bar)
        rule.onNode(addFilter).assertIsNotEnabled()
        rule.onNode(hasContentDescription(text(R.string.bar_remove_tab, text(R.string.tab_video)))).performClick()
        rule.onNode(addFilter).performScrollTo().performClick()
        tab(Destination.FILTER).assertExists()
        assertEquals(5, tabCount())
    }

    @Test
    fun draggingReordersTheBar() {
        openSettings(R.string.settings_bar)
        rule.onNode(hasContentDescription(text(R.string.bar_reorder_tab, text(R.string.tab_photo))))
            .performTouchInput { swipe(center, center.copy(y = center.y + height * 3.2f), durationMillis = 600) }
        rule.waitForIdle()
        waitUntilSaved { it.bottomBar.tabs.take(3) == listOf(Destination.VIDEO, Destination.MENU, Destination.PHOTO) }
    }

    @Test
    fun choicesAreSaved() {
        openSettings(R.string.settings_theme)
        rule.onNode(hasText(text(R.string.theme_dark)) and hasClickAction()).performClick()
        waitUntilSaved { it.themeMode == ThemeMode.DARK }

        pressBack()
        rule.onNode(hasText(text(R.string.settings_scene)) and hasClickAction()).performScrollTo().performClick()
        val teal = SceneColors.Palette[8]
        rule.onNode(hasContentDescription(teal.toHex())).performScrollTo().performClick()
        waitUntilSaved { it.sceneColors.custom == mapOf(Scene.LANDSCAPE to teal) }

        rule.activityRule.scenario.recreate()
        rule.onNode(hasContentDescription(teal.toHex())).assertIsSelected()
    }

    @Test
    fun buttonVibrationCanBeTurnedOff() {
        openTab(Destination.SETTINGS)
        val switch = rule.onNode(hasText(text(R.string.settings_vibration)) and isToggleable())
        switch.performScrollTo().assertIsOn().performClick().assertIsOff()
        waitUntilSaved { !it.touchVibration }
        switch.performClick().assertIsOn()
        waitUntilSaved { it.touchVibration }
    }

    @Test
    fun liveGalleryLinkCanBeTurnedOff() {
        openTab(Destination.SETTINGS)
        val switch = rule.onNode(hasText(text(R.string.settings_sync)) and isToggleable())
        switch.performScrollTo().assertIsOn().performClick().assertIsOff()
        waitUntilSaved { !it.liveLibrary }
    }

    @Test
    fun theIntroductionIsShownOnlyOnce() {
        onApp { AppSettings() }
        fun press(name: Int) = rule.onNode(hasText(text(name)) and hasClickAction()).performClick()
        press(R.string.intro_next)
        title(R.string.intro_photo).assertExists()
        press(R.string.intro_next)
        rule.onNode(hasText(text(R.string.style_mood))).performScrollTo().performClick().assertIsSelected()
        press(R.string.intro_next)
        press(R.string.intro_next)
        title(R.string.intro_allow).assertExists()
        // Tests on a device may already have every permission, and then nothing is left to ask.
        if (rule.onAllNodes(hasText(text(R.string.welcome_later))).fetchSemanticsNodes().isEmpty()) press(R.string.intro_next)
        else press(R.string.welcome_later)
        press(R.string.intro_start)
        title(R.string.tab_photo).assertExists()
        waitUntilSaved { it.welcomed }

        rule.activityRule.scenario.recreate()
        title(R.string.tab_photo).assertExists()
        rule.onNode(hasText(text(R.string.intro_skip))).assertDoesNotExist()
    }

    @Test
    fun theIntroductionCanBeSeenAgain() {
        openSettings(R.string.settings_about)
        rule.onNode(hasText(text(R.string.about_introduction)) and hasClickAction()).performClick()
        rule.onNode(hasText(text(R.string.intro_skip)) and hasClickAction()).performClick()
        rule.onNode(hasText(text(R.string.about_introduction))).assertExists()
    }

    @Test
    fun chosenIconReachesTheHomeScreenOnceTheUserLeaves() {
        onApp { it.copy(themeMode = ThemeMode.LIGHT) }
        openSettings(R.string.settings_icon)
        rule.onNode(hasText(text(R.string.icon_ring))).performScrollTo().performClick().assertIsSelected()
        waitUntilSaved { it.icon == IconChoice(AppIcon.RING) }

        leaveAndReturn()
        assertEquals(listOf("RingLight"), launcherEntries())

        onApp { it.copy(themeMode = ThemeMode.DARK) }
        leaveAndReturn()
        assertEquals(listOf("RingDark"), launcherEntries())
    }

    @Test
    fun iconCanStayDarkInALightApp() {
        onApp { it.copy(themeMode = ThemeMode.LIGHT) }
        openSettings(R.string.settings_icon)
        rule.onNode(hasText(text(R.string.icon_follow)) and isToggleable()).performScrollTo().performClick()
        val dark = text(R.string.icon_dark_version, text(R.string.icon_folded))
        rule.onNode(hasContentDescription(dark)).performScrollTo().performClick().assertIsSelected()
        waitUntilSaved { it.icon == IconChoice(AppIcon.FOLDED, ThemeMode.DARK) }

        leaveAndReturn()
        assertEquals(listOf("FoldedDark"), launcherEntries())
    }

    @Test
    fun menuSearchFindsFeatures() {
        openTab(Destination.MENU)
        val search = rule.onNode(hasContentDescription(text(R.string.menu_search)))
        search.performTextInput(text(R.string.panel_perspective))
        // Once for photos and once for videos.
        rule.onAllNodes(hasText(text(R.string.panel_perspective)) and hasClickAction() and !hasSetTextAction()).assertCountEquals(2)
        rule.onAllNodesWithText(text(R.string.tool_stabilize)).assertCountEquals(0)
        search.performTextInput("zzz")
        rule.onNode(hasText(text(R.string.menu_no_results))).assertExists()
    }

    private fun text(@StringRes id: Int, vararg args: Any) = rule.activity.getString(id, *args)

    private val isTab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)

    private fun tab(tab: Destination) = rule.onNode(isTab and hasText(text(tab.label)))

    private fun openTab(tab: Destination) = tab(tab).performClick()

    private fun tabCount() = rule.onAllNodes(isTab).fetchSemanticsNodes().size

    private fun title(@StringRes id: Int) = rule.onNode(isHeading() and hasText(text(id)))

    private fun pressBack() {
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
    }

    private fun leaveAndReturn() {
        rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        rule.waitForIdle()
    }

    /** What the home screen can show for this app. There must always be exactly one. */
    private fun launcherEntries(): List<String> {
        val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(app.packageName)
        return app.packageManager.queryIntentActivities(query, 0).map { it.activityInfo.name.substringAfterLast('.') }
    }

    private fun openSettings(@StringRes row: Int) {
        openTab(Destination.SETTINGS)
        rule.onNode(hasText(text(row)) and hasClickAction()).performScrollTo().performClick()
        title(row).assertExists()
    }

    private fun onApp(change: (AppSettings) -> AppSettings) {
        rule.waitUntil(TIMEOUT) { app.settingsStore.settings.value != null }
        app.settingsStore.update(change)
        rule.waitForIdle()
    }

    private fun waitUntilSaved(check: (AppSettings) -> Boolean) =
        rule.waitUntil(TIMEOUT) { check(runBlocking { app.settingsStore.load() }) }

    private companion object {
        const val TIMEOUT = 10_000L
    }
}
