package io.github.lsk0522.gyeol.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.edit.Curve
import io.github.lsk0522.gyeol.core.edit.CurveChannel
import io.github.lsk0522.gyeol.core.edit.CurvePoint
import io.github.lsk0522.gyeol.core.edit.Curves
import io.github.lsk0522.gyeol.core.edit.Edits
import io.github.lsk0522.gyeol.core.edit.Histogram
import io.github.lsk0522.gyeol.core.edit.ToneTable
import kotlin.math.abs
import kotlin.math.roundToInt

private const val HISTOGRAM_COLUMNS = 64

@get:StringRes
internal val CurveChannel.label: Int
    get() = when (this) {
        CurveChannel.ALL -> R.string.curve_all
        CurveChannel.RED -> R.string.curve_red
        CurveChannel.GREEN -> R.string.curve_green
        CurveChannel.BLUE -> R.string.curve_blue
    }

@Composable
private fun CurveChannel.color(): Color = when (this) {
    CurveChannel.ALL -> LocalColors.current.ink
    CurveChannel.RED -> Color(0xFFE5484D)
    CurveChannel.GREEN -> Color(0xFF2E9E5B)
    CurveChannel.BLUE -> Color(0xFF3E7BFA)
}

/** The colour correction graph: which colour, the line to drag, and the point that was picked. */
@Composable
fun CurveEditor(curves: Curves, histogram: Histogram?, onChange: (Curves) -> Unit, onDone: () -> Unit) {
    val colors = LocalColors.current
    var channel by rememberSaveable { mutableStateOf(CurveChannel.ALL) }
    var picked by rememberSaveable(channel) { mutableIntStateOf(-1) }
    val curve = curves[channel]
    // Undo can take the picked point away.
    val point = curve.points.getOrNull(picked)

    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
            CurveChannel.entries.forEach { option ->
                val on = option == channel
                val touch = rememberTouch()
                Row(
                    Modifier
                        .selectable(on, touch.interaction, indication = null, role = Role.Tab) { channel = option }
                        .fades(touch)
                        .heightIn(min = 40.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SceneDot(option.color())
                    Text(
                        stringResource(option.label),
                        size = 16.sp,
                        weight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (on) colors.ink else colors.muted,
                    )
                }
            }
        }
        CurveGraph(
            curves, channel, picked, histogram,
            onPick = { picked = it },
            onChange = { onChange(curves.with(channel, it)) },
            onDone = onDone,
        )
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (point == null) stringResource(R.string.curve_hint)
                else stringResource(R.string.curve_point, point.input, point.output),
                Modifier.weight(1f),
                size = 15.sp, color = colors.muted,
            )
            if (point != null) {
                TextKey(
                    stringResource(R.string.curve_remove),
                    {
                        onChange(curves.with(channel, curve.remove(picked)))
                        picked = -1
                        onDone()
                    },
                    enabled = curve.canRemove(picked),
                )
            }
        }
    }
}

@Composable
private fun CurveGraph(
    curves: Curves,
    channel: CurveChannel,
    picked: Int,
    histogram: Histogram?,
    onPick: (Int) -> Unit,
    onChange: (Curve) -> Unit,
    onDone: () -> Unit,
) {
    val colors = LocalColors.current
    val haptics = rememberHaptics()
    val now by rememberUpdatedState(curves[channel])
    val change by rememberUpdatedState(onChange)
    val pick by rememberUpdatedState(onPick)
    val done by rememberUpdatedState(onDone)
    val lineColors = CurveChannel.entries.associateWith { it.color() }
    val description = stringResource(R.string.curve_graph)
    val heights = remember(histogram, channel) {
        histogram?.let {
            val counts = when (channel) {
                CurveChannel.ALL -> it.brightness
                CurveChannel.RED -> it.red
                CurveChannel.GREEN -> it.green
                CurveChannel.BLUE -> it.blue
            }
            Histogram.heights(counts, HISTOGRAM_COLUMNS)
        }
    }

    Spacer(
        Modifier
            .fillMaxWidth()
            .height(220.dp)
            .semantics { contentDescription = description }
            .pointerInput(channel) {
                val rim = Rim.toPx()
                val reach = 26.dp.toPx()
                val wide = size.width - 2 * rim
                val high = size.height - 2 * rim
                fun placeOf(point: CurvePoint) = Offset(rim + point.input / 255f * wide, rim + (1 - point.output / 255f) * high)
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val start = down.position
                    val nearest = now.points.indices.minBy { (placeOf(now.points[it]) - start).getDistance() }
                    val index = if ((placeOf(now.points[nearest]) - start).getDistance() <= reach) {
                        nearest
                    } else {
                        // Anywhere else on the line makes a new point there.
                        val input = ((start.x - rim) / wide).coerceIn(0f, 1f)
                        val line = rim + (1 - now(input)) * high
                        if (abs(line - start.y) > reach) return@awaitEachGesture
                        val at = (input * 255).roundToInt()
                        val added = now.add(at)
                        if (added === now) return@awaitEachGesture
                        change(added)
                        added.points.indexOfFirst { it.input == at }
                    }
                    // The graph is inside a list that would scroll otherwise.
                    down.consume()
                    pick(index)
                    haptics.grab()
                    var place = now.points.getOrNull(index)?.let(::placeOf) ?: start
                    drag(down.id) {
                        it.consume()
                        place += it.position - it.previousPosition
                        val input = ((place.x - rim) / wide * 255).roundToInt()
                        val output = ((1 - (place.y - rim) / high) * 255).roundToInt()
                        if (index in now.points.indices) change(now.move(index, CurvePoint(input, output)))
                    }
                    haptics.drop()
                    done()
                }
            }
            .drawBehind {
                val frame = GraphFrame(this, size)
                grid(frame, heights, colors)
                CurveChannel.entries.filter { it != channel && !curves[it].isStraight }
                    .forEach { line(frame, lineColors.getValue(it), 1.5.dp.toPx(), 0.75f, curves[it]::invoke) }
                line(frame, lineColors.getValue(channel), 2.5.dp.toPx(), 1f, curves[channel]::invoke)
                curves[channel].points.forEachIndexed { index, point ->
                    val at = frame.place(point.input / 255f, point.output / 255f)
                    val on = index == picked
                    val radius = if (on) 8.dp.toPx() else 6.dp.toPx()
                    drawCircle(if (on) colors.background else lineColors.getValue(channel), radius, at)
                    drawCircle(if (on) colors.tint else colors.background, radius - 2.dp.toPx(), at)
                }
            },
    )
}

/** Room around the graph for the points at its corners. */
private val Rim = 9.dp

/** Where things are in a graph, with black at the bottom left. */
private class GraphFrame(density: Density, size: Size) {
    private val rim = with(density) { Rim.toPx() }
    val wide = size.width - 2 * rim
    private val high = size.height - 2 * rim

    fun place(input: Float, output: Float) = Offset(rim + input * wide, rim + (1 - output) * high)
}

/** How bright the photo is, under lines for every quarter. */
private fun DrawScope.grid(frame: GraphFrame, heights: FloatArray?, colors: GyeolColors) {
    if (heights != null) {
        val path = Path().apply {
            frame.place(0f, 0f).let { moveTo(it.x, it.y) }
            heights.forEachIndexed { i, height ->
                frame.place(i / (HISTOGRAM_COLUMNS - 1f), height * 0.92f).let { lineTo(it.x, it.y) }
            }
            frame.place(1f, 0f).let { lineTo(it.x, it.y) }
            close()
        }
        drawPath(path, colors.faint, alpha = 0.45f)
    }
    val line = hairline()
    for (part in 0..4) {
        val at = part / 4f
        drawLine(colors.line, frame.place(at, 0f), frame.place(at, 1f), line)
        drawLine(colors.line, frame.place(0f, at), frame.place(1f, at), line)
    }
    val dash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))
    drawLine(colors.faint, frame.place(0f, 0f), frame.place(1f, 1f), 1.dp.toPx(), pathEffect = dash)
}

private fun DrawScope.line(frame: GraphFrame, color: Color, width: Float, alpha: Float, output: (Float) -> Float) {
    val steps = (frame.wide / 3.dp.toPx()).roundToInt().coerceAtLeast(2)
    val path = Path()
    for (step in 0..steps) {
        val input = step / steps.toFloat()
        val at = frame.place(input, output(input))
        if (step == 0) path.moveTo(at.x, at.y) else path.lineTo(at.x, at.y)
    }
    drawPath(path, color, alpha, Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

/** What the sliders for the four zones make of each brightness. */
@Composable
internal fun ZoneGraph(edits: Edits, histogram: Histogram?) {
    val colors = LocalColors.current
    val zones = Panel.ZONES.adjustments.map { it to edits[it] }
    val tones = remember(zones) { ToneTable(Edits().with(*zones.toTypedArray())).values }
    val heights = remember(histogram) { histogram?.let { Histogram.heights(it.brightness, HISTOGRAM_COLUMNS) } }
    val description = stringResource(R.string.curve_graph)
    Spacer(
        Modifier.fillMaxWidth().height(130.dp).semantics { contentDescription = description }.drawBehind {
            val frame = GraphFrame(this, size)
            grid(frame, heights, colors)
            line(frame, colors.ink, 2.5.dp.toPx(), 1f) { tones[(it * (ToneTable.SIZE - 1)).roundToInt() * 4] }
        },
    )
}
