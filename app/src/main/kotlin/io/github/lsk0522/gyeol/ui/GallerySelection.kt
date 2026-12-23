package io.github.lsk0522.gyeol.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import io.github.lsk0522.gyeol.auto.BatchSession
import kotlin.math.abs

/** The photos picked in the gallery, in the order they were picked. */
@Stable
class GallerySelection(isOn: Boolean = false, picked: List<Long> = emptyList()) {
    /** Whether a touch picks photos instead of opening them. */
    var isOn by mutableStateOf(isOn)
        private set
    var picked by mutableStateOf(picked)
        private set

    /** Whether the user wanted more photos than can be corrected together. */
    var isFull by mutableStateOf(false)
        private set

    fun start() {
        isOn = true
    }

    fun end() {
        isOn = false
        pick(emptyList())
    }

    fun toggle(id: Long) = if (id in picked) pick(picked - id) else add(listOf(id))

    /** Picks all of [ids], or none of them when all are picked already. */
    fun toggleAll(ids: List<Long>) {
        val before = picked.toHashSet()
        if (ids.all { it in before }) pick(picked - ids.toHashSet()) else add(ids)
    }

    private fun add(ids: List<Long>) {
        val all = (picked + ids).distinct()
        pick(all.take(BatchSession.MOST))
        isFull = all.size > BatchSession.MOST
    }

    private fun pick(ids: List<Long>) {
        picked = ids
        isFull = false
    }

    /** Leaves out photos that are gone. */
    fun keepOnly(ids: Set<Long>) {
        if (picked.any { it !in ids }) pick(picked.filter { it in ids })
    }

    // Where the photos on screen are, for a finger that moves over them.
    private val places = HashMap<Long, Rect>()
    internal var held: Long? = null

    fun place(id: Long, area: Rect?) {
        if (area == null) places -= id else places[id] = area
    }

    internal fun at(point: Offset): Long? = places.entries.find { point in it.value }?.key

    /** A long press starts picking, and the finger can go on to more photos. */
    fun hold(id: Long) {
        isOn = true
        held = id
        if (id !in picked) add(listOf(id))
    }

    /** One stroke of the finger. Photos between where it began and where it is now change together. */
    internal inner class Stroke(private val order: List<Long>, private val from: Long) {
        private val before = picked - from
        private val adds = held != null || from !in picked

        fun to(id: Long) {
            val start = order.indexOf(from)
            val end = order.indexOf(id)
            if (start < 0 || end < 0) return
            val between = order.subList(minOf(start, end), maxOf(start, end) + 1).let { if (end < start) it.asReversed() else it }
            pick(if (adds) before else before - between.toHashSet())
            if (adds) add(between)
        }
    }

    internal companion object {
        val Saver = listSaver<GallerySelection, Any>(
            save = { listOf(it.isOn, it.picked.toLongArray()) },
            restore = { (isOn, picked) -> GallerySelection(isOn as Boolean, (picked as LongArray).toList()) },
        )
    }
}

@Composable
internal fun rememberGallerySelection() = rememberSaveable(saver = GallerySelection.Saver) { GallerySelection() }

/** Tells [selection] where the photo is on screen. */
internal fun Modifier.placedIn(selection: GallerySelection, id: Long): Modifier =
    onGloballyPositioned { selection.place(id, it.boundsInWindow()) }

/**
 * Sideways strokes pick photos for [selection] while it is on. Up and down still scrolls.
 *
 * @param order all photos as they are shown
 * @param onStep called for each photo the finger comes to
 */
internal fun Modifier.picksFor(selection: GallerySelection, order: () -> List<Long>, onStep: () -> Unit): Modifier {
    var container: LayoutCoordinates? = null
    return onGloballyPositioned { container = it }.pointerInput(selection) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            selection.held = null
            var stroke: GallerySelection.Stroke? = null
            var last: Long? = null
            fun photoAt(position: Offset) = container?.takeIf { it.isAttached }?.let { selection.at(it.positionInWindow() + position) }
            while (true) {
                // First in line, so the list does not scroll with a stroke.
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val finger = event.changes.find { it.id == down.id } ?: break
                if (!finger.pressed) {
                    if (stroke != null) finger.consume()
                    break
                }
                if (stroke == null) {
                    val moved = finger.position - down.position
                    val far = viewConfiguration.touchSlop
                    val isStroke = if (selection.held != null) moved.getDistance() > far
                    else selection.isOn && abs(moved.x) > far && abs(moved.x) > 1.5f * abs(moved.y)
                    if (isStroke) stroke = (selection.held ?: photoAt(down.position))?.let { selection.Stroke(order(), it) }
                    else if (selection.held == null && moved.getDistance() > 2 * far) break
                }
                if (stroke != null) {
                    finger.consume()
                    val now = photoAt(finger.position)
                    if (now != null && now != last) {
                        last = now
                        stroke.to(now)
                        onStep()
                    }
                }
            }
            selection.held = null
        }
    }
}
