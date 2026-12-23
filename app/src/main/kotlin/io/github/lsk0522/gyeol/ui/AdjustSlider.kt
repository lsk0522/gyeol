package io.github.lsk0522.gyeol.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.edit.Adjustment
import io.github.lsk0522.gyeol.core.edit.HueBand
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** How the value is written: "+0.35", "-46", "1.0". */
internal fun Adjustment.format(value: Int): String = when {
    this == Adjustment.EXPOSURE && value == 0 -> "0"
    this == Adjustment.EXPOSURE -> String.format(Locale.ROOT, "%+.2f", value / 100f)
    this == Adjustment.WARP_ROTATE && value == 0 || this == Adjustment.GLOW_ANGLE && value == 0 -> "0°"
    this == Adjustment.WARP_ROTATE -> String.format(Locale.ROOT, "%+.1f°", value / 10f)
    this == Adjustment.GLOW_ANGLE -> "%+d°".format(Locale.ROOT, value)
    this == Adjustment.WARP_SCALE -> "$value%"
    this == Adjustment.SHARPEN_RADIUS -> String.format(Locale.ROOT, "%.1f", value / 10f)
    this == Adjustment.HDR_PEAK -> String.format(Locale.ROOT, "x%.1f", value / 10f)
    range.first < 0 && value > 0 -> "+$value"
    else -> "$value"
}

/** The smallest change by finger. */
private val Adjustment.step get() = if (this == Adjustment.EXPOSURE) 5 else 1

/** The colours that a slider leads to, for the ones where a number says little. */
private val Adjustment.trackColors: List<Color>?
    get() = when (this) {
        Adjustment.TEMPERATURE -> listOf(Color(0xFF3F7FF0), Color(0xFFC4C4C9), Color(0xFFF0B030))
        Adjustment.TINT, Adjustment.PRIMARY_SHADOW_TINT ->
            listOf(Color(0xFF3DAA55), Color(0xFFC4C4C9), Color(0xFFD04FC0))
        in Adjustment.MIX_RED_HUE..Adjustment.MONO_MAGENTA -> HueBand.entries.firstNotNullOfOrNull { band ->
            when (this) {
                band.shift -> listOf(band.next(-1).color, band.color, band.next(1).color)
                band.saturation -> listOf(Color(0xFF9A9AA1), band.color)
                band.brightness -> listOf(lerp(Color.Black, band.color, 0.3f), band.color, lerp(band.color, Color.White, 0.75f))
                band.mono -> listOf(Color(0xFF222222), band.color, Color(0xFFEEEEEE))
                else -> null
            }
        }
        else -> null
    }

private fun HueBand.next(by: Int) = HueBand.entries[(ordinal + by).mod(HueBand.entries.size)]

/** How the colour is shown to choose it. */
internal val HueBand.color: Color
    get() = when (this) {
        HueBand.RED -> Color(0xFFD8353F)
        HueBand.ORANGE -> Color(0xFFE57F22)
        HueBand.YELLOW -> Color(0xFFDDB210)
        HueBand.GREEN -> Color(0xFF2E9E4B)
        HueBand.AQUA -> Color(0xFF17A3A8)
        HueBand.BLUE -> Color(0xFF2F6FD6)
        HueBand.PURPLE -> Color(0xFF7B4AC9)
        HueBand.MAGENTA -> Color(0xFFC93A9B)
    }

@Composable
fun AdjustSlider(
    name: String, adjustment: Adjustment, value: Int, onChange: (Int) -> Unit, onDone: () -> Unit,
    onExplain: (() -> Unit)? = null,
) = ValueSlider(
    name, value, adjustment.range, adjustment.default, adjustment.format(value), onChange, onDone,
    adjustment.step, trackColors = adjustment.trackColors, onExplain = onExplain,
)

/**
 * One line with a name, a track and a value.
 *
 * The thumb moves along with the finger from wherever the finger is, so touching the line never makes it jump.
 * A double tap sets it back.
 *
 * @param shown [value] as it is written
 * @param origin where the coloured part of the track begins
 * @param onDone called when the finger lifts, and after a change made in one go
 * @param onExplain called when the name is held
 */
@Composable
fun ValueSlider(
    name: String,
    value: Int,
    range: IntRange,
    default: Int,
    shown: String,
    onChange: (Int) -> Unit,
    onDone: () -> Unit,
    step: Int = 1,
    origin: Int = default,
    trackColors: List<Color>? = null,
    onExplain: (() -> Unit)? = null,
) {
    val colors = LocalColors.current
    val haptics = rememberHaptics()
    val now by rememberUpdatedState(value)
    val change by rememberUpdatedState(onChange)
    val done by rememberUpdatedState(onDone)
    val length = range.last - range.first
    val explain by rememberUpdatedState(onExplain)
    val resetName = stringResource(R.string.edit_reset)
    val explainName = stringResource(R.string.explain)
    val trackPart = if (hasLargeText()) 1f else TRACK_PART
    val mirrored = LocalLayoutDirection.current == LayoutDirection.Rtl

    fun reset(): Boolean {
        if (now == default) return false
        haptics.step()
        change(default)
        done()
        return true
    }

    val touch = Modifier
        .clearAndSetSemantics {
            contentDescription = name
            stateDescription = shown
            progressBarRangeInfo = ProgressBarRangeInfo(value.toFloat(), range.first.toFloat()..range.last.toFloat())
            setProgress { to ->
                change(to.roundToInt().coerceIn(range))
                done()
                true
            }
            customActions = listOfNotNull(
                CustomAccessibilityAction(resetName, ::reset),
                onExplain?.let {
                    CustomAccessibilityAction(explainName) {
                        it()
                        true
                    }
                },
            )
        }
        .pointerInput(range, default) { detectTapGestures(onDoubleTap = { reset() }) }
        .pointerInput(range, default, trackPart) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                // Moving up or down still scrolls the list.
                var exact = now.toFloat()
                val track = (size.width * trackPart).coerceAtLeast(1f)
                fun move(by: Float) {
                    exact = (exact + (if (mirrored) -by else by) / track * length)
                        .coerceIn(range.first.toFloat(), range.last.toFloat())
                    val next = ((exact / step).roundToInt() * step).coerceIn(range)
                    // The start is easy to feel and to stop at.
                    val near = if (abs(next - default) <= length / 100) default else next
                    val before = now
                    if (near == before) return
                    if (near == default || near == range.first || near == range.last) haptics.tick()
                    change(near)
                }
                val start = awaitHorizontalTouchSlopOrCancellation(down.id) { event, _ -> event.consume() }
                    ?: return@awaitEachGesture
                haptics.grab()
                horizontalDrag(start.id) {
                    move(it.position.x - it.previousPosition.x)
                    it.consume()
                }
                haptics.drop()
                done()
            }
        }

    val track = Modifier.height(if (hasLargeText()) 32.dp else 44.dp).drawBehind {
        val radius = 11.dp.toPx()
        val thickness = 4.dp.toPx()
        fun x(of: Int): Float {
            val part = (of - range.first).toFloat() / length
            return radius + (size.width - 2 * radius) * if (mirrored) 1 - part else part
        }
        val middle = size.height / 2
        val top = Offset(radius, middle - thickness / 2)
        val bar = Size(size.width - 2 * radius, thickness)
        val round = CornerRadius(thickness / 2)
        val special = trackColors
        if (special != null) {
            drawRoundRect(Brush.horizontalGradient(if (mirrored) special.reversed() else special), top, bar, round)
        } else {
            drawRoundRect(colors.faint, top, bar, round)
            val from = minOf(x(origin), x(value))
            val to = maxOf(x(origin), x(value))
            drawRect(colors.tint, Offset(from, top.y), Size(to - from, thickness))
        }
        if (origin != range.first) {
            val mark = Size(1.5.dp.toPx(), 12.dp.toPx())
            drawRect(colors.muted, Offset(x(origin) - mark.width / 2, middle - mark.height / 2), mark)
        }
        drawCircle(colors.background, radius, Offset(x(value), middle))
        drawCircle(colors.tint, radius - 2.dp.toPx(), Offset(x(value), middle))
    }
    // Only the name, because a finger may also rest on the track before it moves.
    val held = Modifier.pointerInput(range, default) {
        detectTapGestures(
            onDoubleTap = { reset() },
            onLongPress = {
                explain?.let {
                    haptics.grab()
                    it()
                }
            },
        )
    }
    val valueColor = if (value == default) colors.muted else colors.ink

    if (hasLargeText()) {
        Column(Modifier.fillMaxWidth().then(touch).padding(vertical = 4.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(name, held.weight(1f), size = 16.sp)
                Text(shown, size = 16.sp, color = valueColor)
            }
            Spacer(track.fillMaxWidth())
        }
    } else {
        Row(Modifier.fillMaxWidth().then(touch), verticalAlignment = Alignment.CenterVertically) {
            Text(name, held.width(94.dp).padding(vertical = 10.dp), size = 16.sp, maxLines = 1)
            Spacer(track.weight(1f))
            Text(shown, Modifier.width(52.dp), size = 16.sp, color = valueColor, align = TextAlign.End, maxLines = 1)
        }
    }
}

/** About how much of the line is track, next to the name and value. Close enough for the thumb to stay under the finger. */
private const val TRACK_PART = 0.56f
