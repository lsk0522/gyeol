package io.github.lsk0522.gyeol.ui

import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.toSize

private const val MAX_ZOOM = 8f
private const val DOUBLE_TAP_ZOOM = 2.5f

/** How far a photo is zoomed in, and how far it was moved from the middle of the view. */
@Stable
class Zoom {
    var scale by mutableFloatStateOf(1f)
        private set
    var shift by mutableStateOf(Offset.Zero)
        private set

    /** Zooms around [center], and keeps the photo from leaving the view. */
    fun change(photo: Size, view: Size, center: Offset, to: Float, pan: Offset = Offset.Zero) {
        val next = to.coerceIn(1f, MAX_ZOOM)
        val fromMiddle = center - Offset(view.width / 2, view.height / 2)
        val moved = fromMiddle - (fromMiddle - shift) * (next / scale) + pan
        val room = roomToMove(photo, view, next)
        shift = Offset(moved.x.coerceIn(-room.x, room.x), moved.y.coerceIn(-room.y, room.y))
        scale = next
    }

    /** Zooms in on [center], or back out. */
    fun toggle(photo: Size, view: Size, center: Offset) =
        change(photo, view, center, if (scale > 1f) 1f else DOUBLE_TAP_ZOOM)

    /** Where the photo lies in the view, which it can reach past. */
    fun area(photo: Size, view: Size): Rect {
        val fit = minOf(view.width / photo.width, view.height / photo.height) * scale
        val middle = Offset(view.width / 2, view.height / 2) + shift
        val half = Offset(photo.width * fit / 2, photo.height * fit / 2)
        return Rect(middle - half, middle + half)
    }
}

/** Two fingers change [zoom]. One finger moves a zoomed photo. */
fun Modifier.zoomedBy(zoom: Zoom, photo: () -> Size): Modifier = pointerInput(zoom) {
    detectTransformGestures { center, pan, by, _ -> zoom.change(photo(), size.toSize(), center, zoom.scale * by, pan) }
}

/** How far a photo that fits in [view] can move from the middle, each way, once zoomed. */
internal fun roomToMove(photo: Size, view: Size, zoom: Float): Offset {
    val fit = minOf(view.width / photo.width, view.height / photo.height)
    return Offset(
        ((photo.width * fit * zoom - view.width) / 2).coerceAtLeast(0f),
        ((photo.height * fit * zoom - view.height) / 2).coerceAtLeast(0f),
    )
}
