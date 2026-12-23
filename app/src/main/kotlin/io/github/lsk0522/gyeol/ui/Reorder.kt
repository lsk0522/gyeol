package io.github.lsk0522.gyeol.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import io.github.lsk0522.gyeol.R
import kotlin.math.roundToInt

/** A drag in progress: which item, where it started and how far the finger has gone since. */
private data class Drag<T>(val item: T, val startIndex: Int, val distance: Float = 0f)

/**
 * The rows of a [Group] that can be put in another order.
 *
 * @param onMove gets an item and by how many places it moved
 * @param row draws an item, with the handle to drag it by at its end
 */
@Composable
internal fun <T : Any> ReorderRows(
    items: List<T>,
    name: @Composable (T) -> String,
    onMove: (T, Int) -> Unit,
    row: @Composable (T, handle: @Composable () -> Unit) -> Unit,
) {
    var drag by remember { mutableStateOf<Drag<T>?>(null) }
    var rowHeight by remember { mutableIntStateOf(1) }
    Column {
        items.forEachIndexed { index, item ->
            key(item) {
                val own = drag?.takeIf { it.item == item }
                Column(
                    Modifier
                        .zIndex(if (own != null) 1f else 0f)
                        // Solid, so the rows it passes over do not show through.
                        .background(LocalColors.current.cell)
                        .onSizeChanged { rowHeight = maxOf(1, it.height) }
                        .graphicsLayer {
                            // Stay under the finger, whatever place the item has moved to so far.
                            translationY = own?.let { it.distance - (index - it.startIndex) * rowHeight } ?: 0f
                            alpha = if (own != null) 0.85f else 1f
                        },
                ) {
                    row(item) {
                        DragHandle(
                            item, name(item), index, items.lastIndex,
                            rowHeight = { rowHeight }, onDrag = { drag = it }, onMove = { onMove(item, it) },
                        )
                    }
                }
            }
        }
    }
}

/** Drag to reorder. Screen readers get "move up" and "move down" actions instead. */
@Composable
private fun <T> DragHandle(
    item: T,
    name: String,
    index: Int,
    lastIndex: Int,
    rowHeight: () -> Int,
    onDrag: (Drag<T>?) -> Unit,
    onMove: (Int) -> Unit,
) {
    val haptics = rememberHaptics()
    val currentIndex by rememberUpdatedState(index)
    val last by rememberUpdatedState(lastIndex)
    val move by rememberUpdatedState(onMove)
    val description = stringResource(R.string.bar_reorder_tab, name)
    val up = stringResource(R.string.bar_move_up)
    val down = stringResource(R.string.bar_move_down)
    Box(
        Modifier
            .size(48.dp)
            .semantics {
                contentDescription = description
                customActions = listOfNotNull(
                    CustomAccessibilityAction(up) { onMove(-1); true }.takeIf { index > 0 },
                    CustomAccessibilityAction(down) { onMove(1); true }.takeIf { index < lastIndex },
                )
            }
            .pointerInput(item) {
                var drag = Drag(item, 0)
                // Counted here because the new order only reaches this row with the next frame.
                var position = 0
                detectVerticalDragGestures(
                    onDragStart = {
                        drag = Drag(item, currentIndex)
                        position = currentIndex
                        haptics.grab()
                        onDrag(drag)
                    },
                    onDragEnd = {
                        haptics.drop()
                        onDrag(null)
                    },
                    onDragCancel = { onDrag(null) },
                ) { change, amount ->
                    change.consume()
                    val top = -drag.startIndex * rowHeight().toFloat()
                    val bottom = (last - drag.startIndex) * rowHeight().toFloat()
                    drag = drag.copy(distance = (drag.distance + amount).coerceIn(top, bottom))
                    val target = drag.startIndex + (drag.distance / rowHeight()).roundToInt()
                    if (target != position) {
                        haptics.step()
                        move(target - position)
                        position = target
                    }
                    onDrag(drag)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(R.drawable.ic_list, color = LocalColors.current.muted)
    }
}
