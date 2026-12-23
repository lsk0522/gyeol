package io.github.lsk0522.gyeol.ui

import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.HapticFeedbackConstantsCompat
import androidx.core.view.ViewCompat
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** How long the face takes to go down. It always gets there, so even a quick tap can be seen. */
private const val PUSH_MILLIS = 60

/** After a hold this long the finger can tell the release apart from the press. */
private const val HOLD_MILLIS = 150L

private const val PRESSED_FADE = 0.65f

/**
 * The vibrations of the app, one per kind of touch so each keeps its meaning.
 *
 * They use the system's own effects, so they feel like the rest of the phone and stay silent when
 * the user has turned touch vibration off, on the phone or in this app. ViewCompat picks a near
 * match on older versions.
 */
class Haptics(private val view: View, private val isOn: () -> Boolean) {
    /** A button goes down. */
    fun press() = play(HapticFeedbackConstantsCompat.VIRTUAL_KEY)

    /** A held button comes back up. */
    fun release() = play(HapticFeedbackConstantsCompat.VIRTUAL_KEY_RELEASE)

    /** A switch reached its other side. */
    fun toggle(on: Boolean) =
        play(if (on) HapticFeedbackConstantsCompat.TOGGLE_ON else HapticFeedbackConstantsCompat.TOGGLE_OFF)

    /** Something was picked up and now follows the finger. */
    fun grab() = play(HapticFeedbackConstantsCompat.GESTURE_THRESHOLD_ACTIVATE)

    /** What is being dragged moved into the next place. */
    fun step() = play(HapticFeedbackConstantsCompat.SEGMENT_TICK)

    /** A value passed a mark. Very light, because many come in a row. */
    fun tick() = play(HapticFeedbackConstantsCompat.SEGMENT_FREQUENT_TICK)

    /** What was being dragged was let go. */
    fun drop() = play(HapticFeedbackConstantsCompat.GESTURE_END)

    private fun play(effect: Int) {
        if (isOn()) ViewCompat.performHapticFeedback(view, effect)
    }
}

/** The app's own vibration setting. */
val LocalTouchVibration = staticCompositionLocalOf { true }

@Composable
fun rememberHaptics(): Haptics {
    val view = LocalView.current
    val isOn = rememberUpdatedState(LocalTouchVibration.current)
    return remember(view) { Haptics(view) { isOn.value } }
}

/** The press state of one pressable thing. */
@Stable
class Touch {
    val interaction = MutableInteractionSource()
    private val motion = Animatable(0f)

    /** 0 at rest and 1 fully down. Dips below 0 for a moment when it springs back. */
    val depth: Float get() = motion.value

    /** [depth] without the spring, for colours. */
    val shade: Float get() = motion.value.coerceIn(0f, 1f)

    /** Moves with the finger. [haptics] is null for something with a vibration of its own. */
    suspend fun follow(haptics: Haptics?) = coroutineScope {
        var moving: Job? = null
        var shortTap: Job? = null
        interaction.interactions.collect { event ->
            when (event) {
                is PressInteraction.Press -> {
                    haptics?.press()
                    shortTap?.cancel()
                    shortTap = launch { delay(HOLD_MILLIS) }
                    moving?.cancel()
                    moving = launch { motion.animateTo(1f, tween(PUSH_MILLIS)) }
                }
                is PressInteraction.Release, is PressInteraction.Cancel -> {
                    val held = shortTap?.isActive == false
                    if (held && event is PressInteraction.Release) haptics?.release()
                    val push = moving
                    moving = launch {
                        push?.join()
                        motion.animateTo(0f, spring(dampingRatio = 0.45f, stiffness = 600f))
                    }
                }
            }
        }
    }
}

@Composable
fun rememberTouch(vibrates: Boolean = true): Touch {
    val haptics = rememberHaptics().takeIf { vibrates }
    val touch = remember { Touch() }
    LaunchedEffect(touch, haptics) { touch.follow(haptics) }
    return touch
}

/** Like clickable, with [touch] showing the press instead of a ripple. */
fun Modifier.touchable(
    touch: Touch,
    enabled: Boolean = true,
    role: Role = Role.Button,
    onClick: () -> Unit,
): Modifier = clickable(touch.interaction, indication = null, enabled = enabled, role = role, onClick = onClick)

/** Pulls every edge in by up to [by] while pressed, the same amount whatever the size. */
fun Modifier.shrinks(touch: Touch, by: Dp = 2.dp): Modifier = graphicsLayer {
    val scale = 1 - touch.depth * 2 * by.toPx() / maxOf(size.width, size.height, 1f)
    scaleX = scale
    scaleY = scale
}

/** Lets what is behind it through while pressed, for things with no shape of their own to darken. */
fun Modifier.fades(touch: Touch, atRest: Float = 1f): Modifier =
    graphicsLayer { alpha = atRest * (1 - PRESSED_FADE * touch.shade) }
