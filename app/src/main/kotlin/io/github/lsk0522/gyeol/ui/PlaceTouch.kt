package io.github.lsk0522.gyeol.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isUnspecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.edit.Adjustment
import io.github.lsk0522.gyeol.core.edit.Point
import io.github.lsk0522.gyeol.core.edit.Repair
import io.github.lsk0522.gyeol.core.edit.SIZE_STEPS
import io.github.lsk0522.gyeol.core.edit.Shape
import io.github.lsk0522.gyeol.core.edit.Stroke
import io.github.lsk0522.gyeol.edit.EditorSession
import io.github.lsk0522.gyeol.library.EditablePhoto
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import androidx.compose.ui.graphics.drawscope.Stroke as Line

/** A second finger that comes this soon was meant to zoom, not to end what the first one began. */
private const val ZOOM_AFTER = 300L

/** Handles that are nearly level become level. */
private const val LEVEL_WITHIN = 4

private const val SMALLEST = 100

/** What a finger is doing on the photo right now, to show it under the finger. */
private sealed interface Finger {
    data class Brush(val at: Offset, val radius: Float, val stroke: Stroke) : Finger
    data class Box(val from: Offset, val to: Offset) : Finger
}

/** Something on the photo that can be moved. */
private class Handle(val at: Offset, val move: (Offset) -> Unit)

/** What fingers do on the photo while masks and repairs are made. */
@Composable
internal fun rememberPlaceTouch(
    session: EditorSession, photo: EditablePhoto, state: EditorState, zoom: Zoom, spot: State<Spot>,
): PlaceTouch {
    val haptics = rememberHaptics()
    val ai = rememberUpdatedState(LocalAi.current)
    return remember(session, photo, state, zoom, spot, haptics) {
        PlaceTouch(session, photo, state, zoom, spot, haptics, ai)
    }
}

internal class PlaceTouch(
    private val session: EditorSession,
    private val photo: EditablePhoto,
    private val state: EditorState,
    private val zoom: Zoom,
    private val spot: State<Spot>,
    private val haptics: Haptics,
    private val ai: State<Ai>,
) {
    private val places get() = state.places
    private var finger by mutableStateOf<Finger?>(null)

    /** Where the photo was touched to make it sharp there. */
    private var focus by mutableStateOf<Point?>(null)

    private val shape: Shape? get() = if (state.panel == Panel.MASK_AREA) places.partIn(session.edits)?.shape else null

    /** Whether a finger that moves draws something, and does not move a zoomed photo. */
    val draws: Boolean
        get() = when (state.panel) {
            Panel.MASK_AREA -> shape is Shape.Painted || shape is Shape.Touched
            Panel.ERASE_OBJECT, Panel.HEAL, Panel.CLONE -> true
            else -> false
        }

    /** Whether a tap means something that should happen at once. */
    val picks: Boolean get() = places.picksColor && shape is Shape.Colors

    /** What can be done by touching the photo, while nothing has been done yet. */
    val hint: Int?
        get() {
            val edits = session.edits
            val isNew = edits.repairs.none { it in state.panel } && finger == null
            return when (state.panel) {
                Panel.MASK_AREA -> when {
                    picks -> R.string.mask_color_hint
                    places.draft == null || finger != null -> null
                    shape is Shape.Painted -> R.string.mask_paint_hint
                    shape is Shape.Touched -> R.string.mask_object_hint
                    else -> null
                }
                Panel.ERASE_OBJECT -> when {
                    !isNew || session.places.hasMarks -> null
                    places.erasesTouched -> R.string.erase_touch_hint
                    else -> R.string.erase_paint_hint
                }
                Panel.HEAL -> R.string.erase_heal_hint.takeIf { isNew }
                Panel.CLONE -> R.string.erase_clone_hint.takeIf { isNew }
                Panel.RED_EYE -> R.string.red_eye_hint.takeIf { isNew }
                Panel.BLUR -> R.string.blur_hint.takeIf { focus == null && edits[Adjustment.LENS_BLUR] > 0 }
                else -> null
            }
        }

    /** Whether the tap at [at] was meant for one of these tools. */
    fun tap(at: Offset): Boolean {
        val point = spot.value.pointAt(at)
        when (state.panel) {
            Panel.MASK_AREA -> {
                val colors = shape as? Shape.Colors
                val (red, green, blue) = (if (colors == null || !picks) null else spot.value.colorAt(at, photo.picture)) ?: return false
                fun level(value: Float) = (value * 255).roundToInt().coerceIn(0, 255)
                val color = level(red) shl 16 or (level(green) shl 8) or level(blue)
                places.put(session, colors!!.copy(colors = (colors.colors + color).takeLast(Shape.Colors.LIMIT)))
                session.commit()
                places.color = (shape as? Shape.Colors)?.colors?.lastIndex ?: 0
                places.picksColor = false
            }
            Panel.BLEMISH -> if (point == null) return false else {
                val radius = (13 * spot.value.density / spot.value.longest * SIZE_STEPS).roundToInt().coerceAtLeast(SMALLEST / 4)
                session.places.cover(Stroke(listOf(point), radius), heals = true)
            }
            Panel.RED_EYE -> {
                val dot = dotAt(at)
                when {
                    dot != null -> places.repair = dot.takeIf { it != places.repair }
                    point == null -> return false
                    else -> {
                        places.repair = null
                        places.foundNoEyes = false
                        session.places.findRedEyes(point) {}
                    }
                }
            }
            Panel.BLUR -> if (point == null) return false else state.withAi(ai.value) {
                focus = point
                session.places.focusOn(point)
            }
            else -> return false
        }
        haptics.step()
        return true
    }

    private fun dotAt(at: Offset): Repair? = session.edits.repairs.filter { it in state.panel }
        .minByOrNull { (spot.value.onScreen(it.place) - at).getDistance() }
        ?.takeIf { (spot.value.onScreen(it.place) - at).getDistance() < 24 * spot.value.density }

    /** Goes after everything else that listens to touches, because the last one hears them first. */
    val gestures: Modifier = Modifier.pointerInput(this) {
        awaitEachGesture {
            val down = awaitFirstDown()
            val handle = handles().filter { (it.at - down.position).getDistance() < 28.dp.toPx() }
                .minByOrNull { (it.at - down.position).getDistance() }
            if (handle == null && !draws) return@awaitEachGesture
            down.consume()
            when {
                handle != null -> {
                    haptics.grab()
                    val away = handle.at - down.position
                    val isWhole = follow(down.uptimeMillis) { handle.move(it + away) }
                    if (isWhole) session.commit() else session.change(session.history.settled)
                    haptics.drop()
                }
                shape is Shape.Touched || state.panel == Panel.ERASE_OBJECT && places.erasesTouched -> touch(down.position, down.uptimeMillis)
                else -> paint(down.position, down.uptimeMillis)
            }
            finger = null
        }
    }

    /**
     * Tells [onMove] where the finger is until it lifts. A second finger zooms.
     *
     * @return false when it was meant to zoom from the start, so nothing should come of it
     */
    private suspend fun AwaitPointerEventScope.follow(since: Long, onMove: (Offset) -> Unit): Boolean {
        while (true) {
            val event = awaitPointerEvent()
            val pressed = event.changes.filter { it.pressed }
            event.changes.forEach { it.consume() }
            if (pressed.isEmpty()) return true
            if (pressed.size > 1) {
                val isWhole = pressed.maxOf { it.uptimeMillis } - since > ZOOM_AFTER
                finger = null
                do {
                    val moved = awaitPointerEvent()
                    val center = moved.calculateCentroid()
                    if (!center.isUnspecified) {
                        zoom.change(spot.value.shape, size.toSize(), center, zoom.scale * moved.calculateZoom(), moved.calculatePan())
                    }
                    moved.changes.forEach { it.consume() }
                } while (moved.changes.any { it.pressed })
                return isWhole
            }
            onMove(pressed[0].position)
        }
    }

    private suspend fun AwaitPointerEventScope.touch(start: Offset, since: Long) {
        var end = start
        val isWhole = follow(since) {
            end = it
            if ((end - start).getDistance() > viewConfiguration.touchSlop) finger = Finger.Box(start, end)
        }
        if (!isWhole) return
        val box = if ((end - start).getDistance() < 3 * viewConfiguration.touchSlop) null else Rect(
            minOf(start.x, end.x), minOf(start.y, end.y), maxOf(start.x, end.x), maxOf(start.y, end.y),
        )
        val point = spot.value.pointAt(start)
        val erases = state.panel == Panel.ERASE_OBJECT
        val before = if (erases) session.places.touched else shape as? Shape.Touched
        val next = when {
            box != null -> {
                val corners = listOf(box.topLeft, box.topRight, box.bottomLeft, box.bottomRight).map(spot.value::nearestPoint)
                Shape.Touched(
                    emptyList(), Point(corners.minOf { it.across }, corners.minOf { it.down }),
                    Point(corners.maxOf { it.across }, corners.maxOf { it.down }),
                )
            }
            erases && dotAt(start) != null -> {
                places.repair = dotAt(start).takeIf { it != places.repair }
                null
            }
            point == null -> null
            else -> Shape.Touched(before?.points.orEmpty() + point)
        } ?: return
        haptics.step()
        if (erases) {
            places.repair = null
            session.places.touched = next
        } else {
            places.put(session, next)
            session.commit()
        }
    }

    private suspend fun AwaitPointerEventScope.paint(start: Offset, since: Long) {
        val isMask = state.panel == Panel.MASK_AREA
        val erases = state.panel == Panel.ERASE_OBJECT
        val size = if (isMask) places.brushSize else if (erases) places.eraseSize else places.patchSize
        // Zooming in is how finer places are painted.
        val radius = (brushRadius(size) / zoom.scale).roundToInt().coerceAtLeast(3)
        var stroke = Stroke(listOf(spot.value.nearestPoint(start)), radius).let {
            when {
                isMask -> it.copy(
                    feather = places.brushFeather, flow = places.brushFlow, erases = places.brushErases, snaps = places.brushSnaps,
                )
                erases -> it.copy(feather = 0)
                else -> it.copy(feather = places.patchFeather)
            }
        }
        val before = if (erases) session.places.painted else (shape as? Shape.Painted)?.strokes.orEmpty()
        if (isMask && before.isEmpty() && stroke.erases) return
        val goBack = places.remember()
        fun show() {
            if (isMask) places.put(session, Shape.Painted(before + stroke)) else if (erases) session.places.painted = before + stroke
        }
        val onScreen = radius / SIZE_STEPS * spot.value.longest
        finger = Finger.Brush(start, onScreen, stroke)
        var moved = false
        val isWhole = follow(since) { at ->
            if (!moved && (at - start).getDistance() < viewConfiguration.touchSlop / 2) return@follow
            if (!moved) places.repair = null
            moved = true
            stroke = stroke.through(spot.value.nearestPoint(at), photo.width, photo.height)
            finger = Finger.Brush(at, onScreen, stroke)
            show()
        }
        when {
            !isWhole -> {
                if (isMask) session.change(session.history.settled)
                if (erases) session.places.painted = before
                goBack()
            }
            !moved && !isMask && dotAt(start) != null -> {
                haptics.step()
                places.repair = dotAt(start).takeIf { it != places.repair }
            }
            !moved && spot.value.pointAt(start) == null -> Unit
            isMask -> {
                if (!moved) show()
                session.commit()
            }
            else -> {
                places.repair = null
                if (erases) show()
                else session.places.cover(stroke, state.panel == Panel.HEAL, places.patchOpacity) { places.repair = it }
            }
        }
    }

    private fun change(shape: Shape) = places.put(session, shape)

    private fun handles(): List<Handle> {
        val spot = spot.value
        val shape = shape
        val chosen = places.repair
        return when {
            places.draft != null -> emptyList()
            shape is Shape.Linear -> {
                val from = spot.onScreen(shape.from)
                val to = spot.onScreen(shape.to)
                listOf(
                    Handle((from + to) / 2f) {
                        val by = it - (from + to) / 2f
                        change(Shape.Linear(spot.anyPoint(from + by), spot.anyPoint(to + by)))
                    },
                    Handle(from) { change(shape.copy(from = spot.anyPoint(it))) },
                    Handle(to) { change(shape.copy(to = spot.anyPoint(it))) },
                )
            }
            shape is Shape.Radial -> listOf(
                Handle(spot.onScreen(shape.middle)) { change(shape.copy(middle = spot.anyPoint(it))) },
            ) + listOf(0, 90, 180, 270).map { side ->
                Handle(shape.rim(side, spot)) { at ->
                    val (across, down) = spot.photoPixels(at) - spot.photoPixels(spot.onScreen(shape.middle))
                    val reach = (hypot(across, down) / spot.longestInPhoto * SIZE_STEPS).roundToInt().coerceIn(SMALLEST, 30_000)
                    val angle = (atan2(down, across) * 180 / PI).roundToInt() - side
                    val turned = Math.floorMod(angle + 180, 360) - 180
                    val level = (turned / 90f).roundToInt() * 90
                    val next = shape.copy(angle = if (abs(turned - level) <= LEVEL_WITHIN) level else turned)
                    change(if (side % 180 == 0) next.copy(width = reach) else next.copy(height = reach))
                }
            }
            chosen is Repair.Patch && chosen in state.panel -> listOf(
                Handle(spot.onScreen(chosen.source)) {
                    val to = spot.nearestPoint(it)
                    val next = chosen.copy(across = to.across - chosen.place.across, down = to.down - chosen.place.down)
                    val now = places.repair
                    session.change(session.edits.replacing(now, next))
                    places.repair = next
                },
            )
            else -> emptyList()
        }
    }

    /** Shows what there is to see and to hold on to. */
    @Composable
    fun Marks() {
        val tint = LocalColors.current.tint
        val spot = spot.value
        Spacer(
            Modifier.fillMaxSize().drawBehind {
                val shape = shape
                when {
                    shape is Shape.Linear && places.draft == null -> linear(shape, spot)
                    shape is Shape.Radial && places.draft == null -> radial(shape, spot)
                    shape is Shape.Touched -> touched(shape, spot, tint)
                }
                handles().takeIf { shape != null }?.forEach { dot(it.at, tint) }
                val panel = state.panel
                if (panel == Panel.ERASE_OBJECT) session.places.touched?.let { touched(it, spot, tint) }
                if (state.group == ToolGroup.ERASE) {
                    for (repair in session.edits.repairs) if (repair in panel) {
                        if (repair is Repair.RedEye) ring(spot.onScreen(repair.middle), repair.radius * 2 / SIZE_STEPS * spot.longest + 6.dp.toPx())
                        else if (repair != places.repair || repair is Repair.Erase) dot(spot.onScreen(repair.place), tint)
                        if (repair == places.repair && repair is Repair.RedEye) dot(spot.onScreen(repair.middle), tint)
                    }
                    (places.repair as? Repair.Patch)?.let { if (it in panel) patch(it, spot) }
                }
                if (panel == Panel.BLUR) focus?.let { ring(spot.onScreen(it), 16.dp.toPx()) }
                when (val now = finger) {
                    is Finger.Brush -> {
                        if (panel == Panel.HEAL || panel == Panel.CLONE) {
                            drawPath(
                                now.stroke.path(spot), Color.White, 0.4f, Line(2 * now.radius, cap = StrokeCap.Round, join = StrokeJoin.Round),
                            )
                        }
                        ring(now.at, now.radius)
                    }
                    is Finger.Box -> {
                        val box = Rect(
                            minOf(now.from.x, now.to.x), minOf(now.from.y, now.to.y), maxOf(now.from.x, now.to.x), maxOf(now.from.y, now.to.y),
                        )
                        drawRect(tint, box.topLeft, box.size, 0.2f)
                        outline(Path().apply { addRect(box) })
                    }
                    null -> Unit
                }
            },
        )
    }
}

/** Where [Repair.Patch] takes its pixels from. */
private val Repair.Patch.source: Point get() = Point(place.across + across, place.down + down)

private fun io.github.lsk0522.gyeol.core.edit.Edits.replacing(old: Repair?, new: Repair) =
    withRepairs(repairs.map { if (it == old) new else it })

/** The place on the rim in the direction of [side], in degrees from the first side. */
private fun Shape.Radial.rim(side: Int, spot: Spot, scale: Float = 1f): Offset {
    val along = side * PI / 180
    val turn = angle * PI / 180
    val across = cos(along) * width * scale
    val down = sin(along) * height * scale
    val x = (across * cos(turn) - down * sin(turn)) / SIZE_STEPS * spot.longestInPhoto
    val y = (across * sin(turn) + down * cos(turn)) / SIZE_STEPS * spot.longestInPhoto
    return spot.fromPhotoPixels(spot.photoPixels(middle) + Offset(x.toFloat(), y.toFloat()))
}

private fun Stroke.path(spot: Spot) = Path().apply {
    points.map(spot::onScreen).forEachIndexed { index, at ->
        if (index == 0) moveTo(at.x, at.y)
        // A line without a length would not be drawn.
        lineTo(at.x + 0.1f, at.y)
    }
}

/** A white line that can also be seen on something white. */
private fun DrawScope.outline(path: Path, isDashed: Boolean = false) {
    val dashes = if (isDashed) PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 5.dp.toPx())) else null
    drawPath(path, Color.Black, 0.35f, Line(3.5.dp.toPx(), pathEffect = dashes))
    drawPath(path, Color.White, style = Line(1.8.dp.toPx(), pathEffect = dashes))
}

private fun DrawScope.ring(at: Offset, radius: Float, isDashed: Boolean = false) =
    outline(Path().apply { addOval(Rect(at, radius)) }, isDashed)

private fun DrawScope.dot(at: Offset, tint: Color) {
    drawCircle(Color.Black, 9.dp.toPx(), at, 0.25f)
    drawCircle(Color.White, 8.dp.toPx(), at)
    drawCircle(tint, 6.dp.toPx(), at)
}

private fun DrawScope.linear(shape: Shape.Linear, spot: Spot) {
    val from = spot.onScreen(shape.from)
    val to = spot.onScreen(shape.to)
    val way = (to - from).let { if (it.getDistance() < 1f) Offset(0f, 1f) else it / it.getDistance() }
    val side = Offset(-way.y, way.x) * (size.width + size.height)
    fun line(at: Offset, isDashed: Boolean) = outline(
        Path().apply {
            moveTo(at.x - side.x, at.y - side.y)
            lineTo(at.x + side.x, at.y + side.y)
        },
        isDashed,
    )
    line(from, isDashed = false)
    line(to, isDashed = true)
    outline(
        Path().apply {
            moveTo(from.x, from.y)
            lineTo(to.x, to.y)
        },
    )
}

private fun DrawScope.radial(shape: Shape.Radial, spot: Spot) {
    fun oval(scale: Float) = Path().apply {
        for (step in 0 until 72) shape.rim(step * 5, spot, scale).let { if (step == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) }
        close()
    }
    if (shape.feather in 1..95) outline(oval(1 - shape.feather / 100f), isDashed = true)
    outline(oval(1f))
}

private fun DrawScope.touched(shape: Shape.Touched, spot: Spot, tint: Color) {
    val from = shape.from
    val to = shape.to
    if (from != null && to != null) {
        val corners = listOf(from, Point(to.across, from.down), to, Point(from.across, to.down)).map(spot::onScreen)
        outline(
            Path().apply {
                corners.forEachIndexed { index, at -> if (index == 0) moveTo(at.x, at.y) else lineTo(at.x, at.y) }
                close()
            },
        )
    }
    shape.points.forEach { dot(spot.onScreen(it), tint) }
}

/** What is covered, and with a dashed ring the place that covers it. */
private fun DrawScope.patch(patch: Repair.Patch, spot: Spot) {
    val radius = patch.stroke.radius / SIZE_STEPS * spot.longest
    val at = spot.onScreen(patch.place)
    val source = spot.onScreen(patch.source)
    if (patch.stroke.points.size > 1) {
        drawPath(patch.stroke.path(spot), Color.White, 0.25f, Line(2 * radius, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
    val rim = radius.coerceAtLeast(9.dp.toPx())
    val way = source - at
    val length = way.getDistance()
    if (length > 2 * rim) {
        val step = way / length * rim
        outline(
            Path().apply {
                moveTo((source - step).x, (source - step).y)
                lineTo((at + step).x, (at + step).y)
            },
        )
    }
    ring(at, rim)
    ring(source, rim, isDashed = true)
}
