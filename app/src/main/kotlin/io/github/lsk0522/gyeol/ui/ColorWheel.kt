package io.github.lsk0522.gyeol.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lsk0522.gyeol.R
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * All hues around a middle without colour. The further out the point is, the stronger the colour.
 *
 * The point moves along with the finger from wherever the finger is. A double tap puts it back in the middle.
 *
 * @param hue in degrees, from red over yellow to green
 * @param strength 0 to 100
 * @param on whether this is the chosen one of several
 */
@Composable
internal fun ColorWheel(
    name: String, hue: Int, strength: Int, on: Boolean, modifier: Modifier,
    onSelect: () -> Unit, onDone: () -> Unit, onChange: (hue: Int, strength: Int) -> Unit,
) {
    val colors = LocalColors.current
    val haptics = rememberHaptics()
    val now by rememberUpdatedState(hue to strength)
    val select by rememberUpdatedState(onSelect)
    val change by rememberUpdatedState(onChange)
    val done by rememberUpdatedState(onDone)
    val resetName = stringResource(R.string.edit_reset)

    fun reset(): Boolean {
        if (now.second == 0) return false
        haptics.step()
        change(0, 0)
        done()
        return true
    }
    Column(
        modifier, Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally,
    ) {
        Spacer(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clearAndSetSemantics {
                    contentDescription = name
                    selected = on
                    onClick { select(); true }
                    progressBarRangeInfo = ProgressBarRangeInfo(strength.toFloat(), 0f..100f)
                    setProgress { to ->
                        change(now.first, to.roundToInt().coerceIn(0, 100))
                        done()
                        true
                    }
                    customActions = listOf(CustomAccessibilityAction(resetName, ::reset))
                }
                .pointerInput(Unit) { detectTapGestures(onDoubleTap = { reset() }) }
                .pointerInput(Unit) {
                    val reach = (size.width / 2f - Rim.toPx()).coerceAtLeast(1f)
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        select()
                        val (startHue, startStrength) = now
                        var place = placeOf(startHue, startStrength) * reach
                        val touchSlop = viewConfiguration.touchSlop
                        var way = Offset.Zero
                        var moves = false
                        drag(down.id) {
                            way += it.position - it.previousPosition
                            if (!moves && way.getDistance() > touchSlop) {
                                moves = true
                                haptics.grab()
                            }
                            if (moves) {
                                place += it.position - it.previousPosition
                                val distance = (place.getDistance() / reach).coerceAtMost(1f)
                                // Hands shake: right around the middle there is no colour.
                                val next = if (distance < 0.04f) 0 else (distance * 100).roundToInt()
                                val angle = (atan2(-place.y, place.x) * 180 / PI).roundToInt().mod(360)
                                if (next == 0 && now.second != 0) haptics.tick()
                                change(if (next == 0) 0 else angle, next)
                                // The panel around it would scroll otherwise.
                                it.consume()
                            }
                        }
                        if (moves) {
                            haptics.drop()
                            done()
                        }
                    }
                }
                .drawBehind {
                    val radius = size.minDimension / 2 - Rim.toPx()
                    drawCircle(Brush.sweepGradient(Hues), radius)
                    drawCircle(Brush.radialGradient(listOf(Color.White, Color.White.copy(alpha = 0f)), radius = radius), radius)
                    if (on) drawCircle(colors.tint, radius + 3.dp.toPx(), style = Stroke(2.dp.toPx()))
                    val thumb = center + placeOf(hue, strength) * radius
                    drawCircle(Color(0xFF16161A), 11.dp.toPx(), thumb)
                    drawCircle(Color.White, 9.dp.toPx(), thumb)
                },
        )
        Text(
            name, size = 13.5.sp, maxLines = 1,
            weight = if (on) FontWeight.SemiBold else FontWeight.Normal, color = if (on) colors.tint else colors.muted,
        )
    }
}

/** Room for the ring around the chosen wheel. */
private val Rim = 5.dp

/** In the direction in which a sweep gradient goes, which is clockwise. */
private val Hues = (0..6).map { Color.hsv((360f - it * 60) % 360, 0.8f, 1f) }

/** From the middle, for a wheel of size 1. */
private fun placeOf(hue: Int, strength: Int): Offset {
    val angle = hue * PI.toFloat() / 180
    return Offset(cos(angle), -sin(angle)) * (strength / 100f)
}
