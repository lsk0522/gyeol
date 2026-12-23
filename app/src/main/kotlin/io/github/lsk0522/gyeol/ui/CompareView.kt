package io.github.lsk0522.gyeol.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.auto.Comparison
import kotlin.math.roundToInt

private val HandleSize = 36.dp

/** The photo before on the left and after on the right, with a line between them that follows the finger. */
@Composable
internal fun CompareView(comparison: Comparison, modifier: Modifier = Modifier) {
    var split by rememberSaveable { mutableFloatStateOf(0.5f) }
    val before = remember(comparison.before) { comparison.before.asImageBitmap() }
    val after = remember(comparison.after) { comparison.after.asImageBitmap() }
    SplitView(IntSize(after.width, after.height), split, { split = it }, modifier) {
        Canvas(Modifier.fillMaxSize()) {
            val x = size.width * split
            val whole = IntSize(size.width.roundToInt(), size.height.roundToInt())
            clipRect(right = x) { drawImage(before, dstSize = whole, filterQuality = FilterQuality.Medium) }
            clipRect(left = x) { drawImage(after, dstSize = whole, filterQuality = FilterQuality.Medium) }
        }
    }
}

/**
 * Something of the shape [size], as large as fits, with a line across it that a finger can move.
 *
 * @param split where the line is, from 0 on the left to 1
 */
@Composable
internal fun SplitView(
    size: IntSize, split: Float, onSplit: (Float) -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit,
) {
    val haptics = rememberHaptics()
    val name = stringResource(R.string.auto_compare)
    val now by rememberUpdatedState(split)
    val change by rememberUpdatedState(onSplit)
    fun move(to: Float) {
        val next = to.coerceIn(0f, 1f)
        if (next == now) return
        // The middle and both ends can be felt.
        if (next == 0f || next == 1f || (now < 0.5f) != (next < 0.5f)) haptics.tick()
        change(next)
    }
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val scale = minOf(maxWidth / size.width, maxHeight / size.height)
        val width = scale * size.width
        val height = scale * size.height
        Box(
            Modifier
                .size(width, height)
                .clearAndSetSemantics {
                    contentDescription = name
                    progressBarRangeInfo = ProgressBarRangeInfo(split, 0f..1f)
                    setProgress {
                        move(it)
                        true
                    }
                }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val start = awaitHorizontalTouchSlopOrCancellation(down.id) { event, _ -> event.consume() }
                            ?: return@awaitEachGesture
                        haptics.grab()
                        // The line stays the same distance from the finger, so it never jumps under it.
                        val apart = now * this.size.width - start.position.x
                        horizontalDrag(start.id) {
                            move((it.position.x + apart) / this.size.width)
                            it.consume()
                        }
                        haptics.drop()
                    }
                },
        ) {
            content()
            Canvas(Modifier.fillMaxSize()) {
                val line = 1.5.dp.toPx()
                drawRect(Color.White, Offset(this.size.width * split - line / 2, 0f), Size(line, this.size.height))
            }
            Caption(stringResource(R.string.auto_before), Modifier.align(Alignment.BottomStart)) { split * 4 }
            Caption(stringResource(R.string.auto_after), Modifier.align(Alignment.BottomEnd)) { (1 - split) * 4 }
            Row(
                Modifier
                    .align(Alignment.CenterStart)
                    .offset { IntOffset((width.toPx() * split - HandleSize.toPx() / 2).roundToInt(), 0) }
                    .size(HandleSize)
                    .background(Color.White, CircleShape),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(R.drawable.ic_caret_left, size = 18.dp, color = Color.Black)
                Icon(R.drawable.ic_caret_right, size = 18.dp, color = Color.Black)
            }
        }
    }
}

/** @param room how much is left of the side it names. It fades out before the line covers it. */
@Composable
private fun Caption(text: String, modifier: Modifier, room: () -> Float) {
    Text(
        text,
        modifier
            .graphicsLayer { alpha = (room() - 0.6f).coerceIn(0f, 1f) }
            .padding(10.dp)
            .background(Color.Black.copy(alpha = 0.45f), CircleShape)
            .padding(horizontal = 9.dp, vertical = 3.dp),
        size = 13.sp, weight = FontWeight.SemiBold, color = Color.White, maxLines = 1,
    )
}
