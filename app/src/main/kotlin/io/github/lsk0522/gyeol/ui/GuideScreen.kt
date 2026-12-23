package io.github.lsk0522.gyeol.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.edit.Segment
import io.github.lsk0522.gyeol.core.edit.forGuides
import io.github.lsk0522.gyeol.core.edit.guided
import io.github.lsk0522.gyeol.core.edit.placement
import io.github.lsk0522.gyeol.edit.EditorSession
import io.github.lsk0522.gyeol.edit.Look
import io.github.lsk0522.gyeol.edit.Loupe
import io.github.lsk0522.gyeol.edit.Moving
import io.github.lsk0522.gyeol.edit.Preview
import io.github.lsk0522.gyeol.library.EditablePhoto
import kotlin.math.roundToInt

private const val MOST_LINES = 4
private const val FEWEST_LINES = 2

/** Shorter lines, against the longer side of the photo, are slips of the finger. */
private const val SHORTEST = 0.06f

private val LinesSaver = listSaver<List<Segment>, Float>(
    save = { lines -> lines.flatMap { listOf(it.x1, it.y1, it.x2, it.y2) } },
    restore = { all -> all.chunked(4) { (x1, y1, x2, y2) -> Segment(x1, y1, x2, y2) } },
)

/** Lets the user draw along walls and edges, which are then set straight. */
@Composable
internal fun GuideScreen(session: EditorSession, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val colors = LocalColors.current
    val photo = session.photo
    val preview = session.preview
    var lines by rememberSaveable(stateSaver = LinesSaver) { mutableStateOf(emptyList()) }
    Column(
        Modifier.fillMaxSize().background(colors.background).windowInsetsPadding(WindowInsets.safeDrawing),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TopBar(
            start = {
                TextKey(stringResource(R.string.edit_cancel), onClose, Modifier.padding(start = SideSpace - 4.dp))
            },
            end = {
                TextKey(
                    stringResource(R.string.edit_done),
                    {
                        if (photo != null) session.apply(session.edits.guided(lines, photo.width, photo.height))
                        onClose()
                    },
                    enabled = photo != null && lines.size >= FEWEST_LINES,
                )
            },
            middle = { Text(stringResource(R.string.upright_guided), weight = FontWeight.SemiBold, maxLines = 1) },
        )
        Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
            if (photo != null && preview != null) LinesOnPhoto(session, photo, preview, lines) { lines = it }
        }
        Column(
            Modifier.padding(start = 24.dp, end = 24.dp, top = 14.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp), horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(stringResource(R.string.guide_title), size = 16.sp, weight = FontWeight.SemiBold, align = TextAlign.Center)
            Text(stringResource(R.string.guide_detail), size = 14.sp, color = colors.muted, align = TextAlign.Center)
            TextKey(
                stringResource(R.string.guide_remove), { lines = lines.dropLast(1) },
                icon = R.drawable.ic_arrow_u_up_left, enabled = lines.isNotEmpty(),
            )
        }
    }
}

private val Segment.ends get() = listOf(Offset(x1, y1), Offset(x2, y2))

/** The end that a finger is moving, by the place of its line and which of the two it is. */
private data class Held(val line: Int, val end: Int)

@Composable
private fun LinesOnPhoto(
    session: EditorSession, photo: EditablePhoto, preview: Preview, lines: List<Segment>, onChange: (List<Segment>) -> Unit,
) {
    val colors = LocalColors.current
    val haptics = rememberHaptics()
    val density = LocalDensity.current
    val surroundings = if (colors.isDark) colors.bar else colors.page
    val edits = session.edits.forGuides()
    val (width, height) = edits.crop.resultSize(photo.width, photo.height)
    val shape = Size(width.toFloat(), height.toFloat())
    var view by remember { mutableStateOf(IntSize.Zero) }
    var held by remember { mutableStateOf<Held?>(null) }
    val area = if (view == IntSize.Zero) Rect.Zero else remember { Zoom() }.area(shape, view.toSize())
    val at = held?.let { lines.getOrNull(it.line)?.ends?.get(it.end) }
    val loupe = at?.let {
        with(density) {
            val edge = LoupeSize.toPx().roundToInt().toFloat()
            val rim = 14.dp.toPx().roundToInt().toFloat()
            // Moves out of the way of the finger.
            val finger = Offset(area.left + it.x * area.width, area.top + it.y * area.height)
            val isInTheWay = finger.x < edge + 3 * rim && finger.y < edge + 3 * rim
            val left = if (isInTheWay) view.width - rim - edge else rim
            Loupe(it, Rect(Offset(left, rim), Size(edge, edge)), area.width / width * LOUPE_TIMES, edge / 2)
        }
    }
    val look = Look(
        edits, edits.placement(photo.width, photo.height), width, height, area,
        background = surroundings.parts, loupe = loupe, moving = Moving.FIXED,
    )
    if (view != IntSize.Zero) SideEffect { preview.show(look) }

    val now by rememberUpdatedState(lines)
    val change by rememberUpdatedState(onChange)
    val nowArea by rememberUpdatedState(area)
    val description = stringResource(R.string.guide_photo)
    Box(Modifier.fillMaxSize().onSizeChanged { view = it }) {
        PreviewSurface(session, preview, surroundings)
        Spacer(
            Modifier
                .fillMaxSize()
                .semantics { contentDescription = description }
                .pointerInput(session) {
                    fun onScreen(place: Offset) =
                        Offset(nowArea.left + place.x * nowArea.width, nowArea.top + place.y * nowArea.height)

                    fun onPhoto(place: Offset) = Offset(
                        ((place.x - nowArea.left) / nowArea.width).coerceIn(0f, 1f),
                        ((place.y - nowArea.top) / nowArea.height).coerceIn(0f, 1f),
                    )
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        val ends = now.indices.flatMap { line -> listOf(Held(line, 0), Held(line, 1)) }
                        fun distance(of: Held) = (onScreen(now[of.line].ends[of.end]) - down.position).getDistance()
                        val near = ends.minByOrNull(::distance)?.takeIf { distance(it) < 32.dp.toPx() }
                        if (near == null && (now.size >= MOST_LINES || !nowArea.contains(down.position))) {
                            return@awaitEachGesture
                        }
                        haptics.grab()
                        // An end that is moved keeps its distance to the finger.
                        var place = near?.let { onScreen(now[it.line].ends[it.end]) } ?: down.position
                        val moved = near ?: Held(now.size, 1)
                        val other = near?.let { now[it.line].ends[1 - it.end] } ?: onPhoto(down.position)
                        val before = now
                        fun put(end: Offset): List<Segment> {
                            val line = if (moved.end == 1) Segment(other.x, other.y, end.x, end.y)
                            else Segment(end.x, end.y, other.x, other.y)
                            return before.take(moved.line) + line + before.drop(moved.line + 1)
                        }
                        change(put(onPhoto(place)))
                        held = moved
                        drag(down.id) {
                            it.consume()
                            place += it.position - it.previousPosition
                            change(put(onPhoto(place)))
                        }
                        held = null
                        val length = (onScreen(onPhoto(place)) - onScreen(other)).getDistance()
                        if (length < SHORTEST * maxOf(nowArea.width, nowArea.height)) change(before)
                        haptics.drop()
                    }
                }
                .drawBehind {
                    lines.forEach { line ->
                        val (from, to) = line.ends.map { Offset(area.left + it.x * area.width, area.top + it.y * area.height) }
                        drawLine(Color.Black, from, to, 4.dp.toPx(), alpha = 0.3f)
                        drawLine(Color.White, from, to, 2.dp.toPx())
                        for (end in listOf(from, to)) {
                            drawCircle(Color.White, 9.dp.toPx(), end)
                            drawCircle(colors.tint, 7.dp.toPx(), end)
                        }
                    }
                },
        )
        if (loupe != null) {
            Box(
                Modifier
                    .offset { IntOffset(loupe.area.left.roundToInt(), loupe.area.top.roundToInt()) }
                    .size(LoupeSize)
                    .border(3.dp, Color.White, CircleShape)
                    .drawBehind {
                        drawLine(Color.White, Offset(center.x, 0f), Offset(center.x, size.height), 1.dp.toPx())
                        drawLine(Color.White, Offset(0f, center.y), Offset(size.width, center.y), 1.dp.toPx())
                    },
            )
        }
    }
}

private val LoupeSize = 116.dp

/** How much larger things are under the loupe. */
private const val LOUPE_TIMES = 3f
