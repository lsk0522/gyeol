package io.github.lsk0522.gyeol

import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.lsk0522.gyeol.ui.Key
import io.github.lsk0522.gyeol.ui.LocalTouchVibration
import io.github.lsk0522.gyeol.ui.Touch
import io.github.lsk0522.gyeol.ui.rememberTouch
import io.github.lsk0522.gyeol.ui.touchable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class TouchTest {
    @get:Rule
    val rule = createComposeRule()

    private lateinit var view: View
    private lateinit var touch: Touch
    private var clicks = 0

    private val lastHaptic get() = shadowOf(view).lastHapticFeedbackPerformed()

    private fun showTouchable() = rule.setContent {
        view = LocalView.current
        touch = rememberTouch()
        Box(
            Modifier.size(80.dp).testTag("key").touchable(touch) { clicks++ },
        )
    }

    @Test
    fun quickTapGoesAllTheWayDownAndSpringsBack() {
        showTouchable()
        rule.mainClock.autoAdvance = false
        rule.onNodeWithTag("key").performTouchInput { click() }

        val depths = List(60) {
            rule.mainClock.advanceTimeByFrame()
            rule.runOnIdle { touch.depth }
        }
        assertEquals(1f, depths.max(), 0.01f)
        assertTrue("springs past rest", depths.min() < -0.02f)
        assertEquals(0f, depths.last(), 0.02f)
        assertEquals(1, clicks)
        assertEquals(HapticFeedbackConstants.VIRTUAL_KEY, lastHaptic)
    }

    @Test
    fun heldButtonVibratesAgainWhenReleased() {
        showTouchable()
        rule.onNodeWithTag("key").performTouchInput { down(center) }
        rule.waitForIdle()
        assertEquals(1f, touch.depth, 0.01f)
        assertEquals(HapticFeedbackConstants.VIRTUAL_KEY, lastHaptic)

        rule.onNodeWithTag("key").performTouchInput { advanceEventTime(400); up() }
        rule.waitForIdle()
        assertEquals(HapticFeedbackConstants.VIRTUAL_KEY_RELEASE, lastHaptic)
    }

    @Test
    fun vibrationOffKeepsTheMovementButStaysSilent() {
        rule.setContent {
            view = LocalView.current
            CompositionLocalProvider(LocalTouchVibration provides false) {
                touch = rememberTouch()
                Box(Modifier.size(80.dp).testTag("key").touchable(touch) { clicks++ })
            }
        }
        rule.onNodeWithTag("key").performTouchInput { down(center) }
        rule.waitForIdle()
        assertEquals(1f, touch.depth, 0.01f)
        assertEquals(-1, lastHaptic)
    }

    @Test
    fun disabledButtonStaysStill() {
        rule.setContent {
            view = LocalView.current
            Key({ clicks++ }, Modifier.size(80.dp).testTag("key"), enabled = false) {}
        }
        rule.onNodeWithTag("key").performTouchInput { click() }
        rule.waitForIdle()
        assertEquals(0, clicks)
        assertEquals(-1, lastHaptic)
    }
}
