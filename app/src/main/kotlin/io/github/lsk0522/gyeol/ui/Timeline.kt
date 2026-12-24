package io.github.lsk0522.gyeol.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.video.Clip
import io.github.lsk0522.gyeol.core.video.SECOND
import io.github.lsk0522.gyeol.core.video.VideoEdits
import io.github.lsk0522.gyeol.video.Filmstrips
import io.github.lsk0522.gyeol.video.VideoSession
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.collectLatest

private val StripHeight = 54.dp
private val KeysHeight = 16.dp
private val WaveHeight = 28.dp

/** The gap between two clips. */
private val Gap = 3.dp

/** How far next to the end of a clip a finger still gets hold of it. */
private val HandleReach = 26.dp

/** One small frame of the strip. */
private data class Tile(val source: Int, val time: Long)

/**
 * The clips of a video one after the other, with their sound below. The line in the middle is what is seen above.
 *
 * Sliding moves through the video, two fingers make it longer or shorter, and tapping goes to a place.
 *
 * @param trims whether the ends of the chosen clip can be moved
 */
@Composable
internal fun Timeline(session: VideoSession, trims: Boolean, modifier: Modifier = Modifier) {
    val video = session.video ?: return
    val player = session.player ?: return
    val colors = LocalColors.current
    val density = LocalDensity.current
    val haptics = rememberHaptics()
    var width by remember { mutableIntStateOf(0) }
    // At first a third of the video, or some seconds of a longer one, can be seen at once.
    val whole = video.length / SECOND.toFloat()
    var perSecond by rememberSaveable { mutableFloatStateOf(with(density) { (900.dp.toPx() / whole).coerceIn(12.dp.toPx(), 80.dp.toPx()) }) }
    val scale by rememberUpdatedState(perSecond / SECOND)
    val now by rememberUpdatedState(video)
    val canTrim by rememberUpdatedState(trims)
    val hasKeys = video.clips[session.clip.coerceIn(video.clips.indices)].keys.isNotEmpty()
    val frames = rememberFrames(session, width) { scale }
    val waves = video.sources.map { source ->
        produceState(FloatArray(0), source.uri) { value = session.videos.strips.wave(source) }.value
    }
    val description = stringResource(R.string.video_timeline)
    val height = StripHeight + WaveHeight + 4.dp + if (hasKeys) KeysHeight else 0.dp

    Spacer(
        modifier
            .fillMaxWidth()
            .height(height)
            .clipToBounds()
            .onSizeChanged { width = it.width }
            .semantics {
                contentDescription = description
                progressBarRangeInfo = ProgressBarRangeInfo(session.position / 1e6f, 0f..video.length / 1e6f)
                setProgress {
                    player.pause()
                    player.seek((it * SECOND).toLong())
                    true
                }
            }
            .pointerInput(session) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val from = session.position
                    val middle = size.width / 2f
                    val edits = now
                    val clip = edits.at(from).clip
                    fun x(time: Long) = middle + (time - from) * scale
                    val left = abs(down.position.x - x(edits.starts[clip]))
                    val right = abs(down.position.x - x(edits.endOf(clip)))
                    val isOnEnd = canTrim && minOf(left, right) < HandleReach.toPx() && down.position.y < StripHeight.toPx()
                    val atStart = left < right
                    var moved = 0f
                    var isMoving = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.isEmpty()) break
                        if (pressed.size > 1 && !(isMoving && isOnEnd)) {
                            val shortest = middle / (edits.length / SECOND.toFloat())
                            perSecond = (perSecond * event.calculateZoom()).coerceIn(minOf(shortest, 12.dp.toPx()), 240.dp.toPx())
                            // Whatever the first finger did before is not what was meant.
                            moved = 0f
                            event.changes.forEach { it.consume() }
                            continue
                        }
                        val change = pressed.first()
                        moved += change.positionChange().x
                        if (!isMoving && abs(moved) < viewConfiguration.touchSlop) continue
                        if (!isMoving) {
                            isMoving = true
                            haptics.grab()
                        }
                        change.consume()
                        if (isOnEnd) {
                            val piece = edits.clips[clip]
                            val end = if (atStart) piece.from else piece.to
                            session.trim(clip, atStart, end + (moved / scale * piece.speed / 100).toLong())
                        } else {
                            val wanted = from - (moved / scale).toLong()
                            val next = wanted.coerceIn(0, edits.length)
                            if (edits.at(next).clip != edits.at(session.position).clip) haptics.tick()
                            player.scrub(next)
                        }
                    }
                    when {
                        isMoving && isOnEnd -> session.commit()
                        isMoving -> player.endScrub()
                        else -> {
                            haptics.step()
                            player.pause()
                            player.seek((from + ((down.position.x - middle) / scale).toLong()).coerceIn(0, edits.length))
                        }
                    }
                    if (isMoving) haptics.drop()
                }
            }
            .drawBehind {
                val middle = size.width / 2
                val at = session.position
                val strip = StripHeight.toPx()
                fun x(time: Long) = middle + (time - at) * scale
                video.clips.forEachIndexed { i, clip ->
                    val left = x(video.starts[i])
                    val right = x(video.endOf(i)) - if (i < video.clips.lastIndex) Gap.toPx() else 0f
                    if (right < 0 || left > size.width) return@forEachIndexed
                    val area = Rect(left, 0f, maxOf(right, left + 2), strip)
                    drawFrames(area, video, clip, scale, frames, colors.field)
                    val below = strip + 4.dp.toPx() + if (hasKeys) KeysHeight.toPx() else 0f
                    drawWave(area.copy(top = below, bottom = below + WaveHeight.toPx()), clip, scale, waves[clip.source], colors.field, colors.muted)
                    if (i == session.clip) {
                        drawChosen(area, colors.tint, colors.onTint, trims)
                        if (hasKeys) drawKeys(clip, left, area.right, strip + 2.dp.toPx(), scale, colors.tint)
                    }
                }
                drawRect(colors.ink, Offset(middle - 1.dp.toPx(), 0f), Size(2.dp.toPx(), size.height))
            },
    )
}

private fun VideoEdits.tileWidth(clip: Clip, height: Float): Float {
    val source = sources[clip.source]
    return height * (source.width.toFloat() / source.height).coerceIn(0.6f, 1.8f)
}

/** Loads what can be seen, and a little to both sides of it. */
@Composable
private fun rememberFrames(session: VideoSession, width: Int, scale: () -> Float): Map<Tile, ImageBitmap> {
    val frames = remember(session) { mutableStateMapOf<Tile, ImageBitmap>() }
    val height = with(LocalDensity.current) { StripHeight.toPx() }
    LaunchedEffect(session, width) {
        if (width == 0) return@LaunchedEffect
        snapshotFlow {
            val video = session.video ?: return@snapshotFlow emptyList()
            // Whole steps, so sliding does not start this over all the time.
            val step = (width / 4 / scale()).toLong().coerceAtLeast(1)
            val middle = session.position / step * step
            val from = middle - (width * 0.8f / scale()).toLong()
            val to = middle + (width * 1.1f / scale()).toLong()
            video.clips.flatMapIndexed { i, clip ->
                val across = video.tileWidth(clip, height) / scale()
                val start = video.starts[i]
                (0..(clip.length / across).toInt())
                    .filter { start + it * across in from.toFloat()..to.toFloat() }
                    .map { tileAt(clip, it, across) }
            }.distinct()
        }.collectLatest { wanted ->
            val video = session.video ?: return@collectLatest
            for (tile in wanted) {
                if (tile in frames) continue
                session.videos.strips.frame(video.sources[tile.source], tile.time)?.let { frames[tile] = it.asImageBitmap() }
            }
        }
    }
    return frames
}

/** @param across how long one tile lasts */
private fun tileAt(clip: Clip, place: Int, across: Float): Tile {
    val time = clip.from + (place * across * clip.speed / 100).toLong()
    return Tile(clip.source, time / (SECOND / 2) * (SECOND / 2))
}

private fun DrawScope.drawFrames(
    area: Rect, video: VideoEdits, clip: Clip, scale: Float, frames: Map<Tile, ImageBitmap>, empty: Color,
) {
    val shape = Path().apply { addRoundRect(RoundRect(area, CornerRadius(5.dp.toPx()))) }
    clipPath(shape) {
        drawRect(empty, area.topLeft, area.size)
        val across = video.tileWidth(clip, area.height)
        val first = ((-area.left) / across).toInt().coerceAtLeast(0)
        var last: ImageBitmap? = null
        var place = first
        while (area.left + place * across < minOf(area.right, size.width)) {
            // Until the right one is there, its neighbour comes closest.
            val frame = frames[tileAt(clip, place, across / scale)] ?: last
            if (frame != null) {
                val target = Offset(area.left + place * across, area.top)
                val fill = maxOf(across / frame.width, area.height / frame.height)
                val seen = IntSize((across / fill).roundToInt().coerceIn(1, frame.width), (area.height / fill).roundToInt().coerceIn(1, frame.height))
                drawImage(
                    frame, IntOffset((frame.width - seen.width) / 2, (frame.height - seen.height) / 2), seen,
                    IntOffset(target.x.roundToInt(), target.y.roundToInt()), IntSize(across.roundToInt() + 1, area.height.roundToInt()),
                )
                last = frame
            }
            place++
        }
    }
}

private fun DrawScope.drawWave(area: Rect, clip: Clip, scale: Float, wave: FloatArray, back: Color, color: Color) {
    drawRoundRect(back, area.topLeft, area.size, CornerRadius(4.dp.toPx()))
    if (wave.isEmpty()) return
    val step = 4.dp.toPx()
    val loudness = if (clip.sound.isMuted) 0f else clip.sound.volume / 100f
    var x = maxOf(area.left, (area.left % step)) + step / 2
    while (x < minOf(area.right, size.width)) {
        val time = clip.from + ((x - area.left) / scale * clip.speed / 100).toLong()
        val heard = (wave.getOrElse((time / Filmstrips.WAVE_STEP).toInt()) { 0f } * loudness).coerceAtMost(1f)
        val bar = maxOf(2.dp.toPx(), heard * (area.height - 6.dp.toPx()))
        drawRoundRect(color, Offset(x, area.center.y - bar / 2), Size(2.dp.toPx(), bar), CornerRadius(1.dp.toPx()))
        x += step
    }
}

private fun DrawScope.drawChosen(area: Rect, tint: Color, onTint: Color, trims: Boolean) {
    val line = 3.dp.toPx()
    drawRoundRect(
        tint, Offset(area.left + line / 2, area.top + line / 2), Size(area.width - line, area.height - line),
        CornerRadius(5.dp.toPx()), Stroke(line),
    )
    if (!trims) return
    val grip = 11.dp.toPx()
    for (left in listOf(area.left, area.right - grip)) {
        drawRoundRect(tint, Offset(left, area.top), Size(grip, area.height), CornerRadius(5.dp.toPx()))
        val bar = Size(2.dp.toPx(), 16.dp.toPx())
        drawRoundRect(onTint, Offset(left + (grip - bar.width) / 2, area.center.y - bar.height / 2), bar, CornerRadius(bar.width))
    }
}

private fun DrawScope.drawKeys(clip: Clip, left: Float, right: Float, top: Float, scale: Float, tint: Color) {
    val height = KeysHeight.toPx()
    drawRoundRect(tint, Offset(left, top), Size(right - left, height), CornerRadius(4.dp.toPx()), alpha = 0.12f)
    val half = 5.5.dp.toPx()
    for (key in clip.keys) {
        val x = left + (key.at - clip.from) * 100f / clip.speed * scale
        val y = top + height / 2
        drawPath(
            Path().apply {
                moveTo(x, y - half)
                lineTo(x + half, y)
                lineTo(x, y + half)
                lineTo(x - half, y)
                close()
            },
            tint,
        )
    }
}
