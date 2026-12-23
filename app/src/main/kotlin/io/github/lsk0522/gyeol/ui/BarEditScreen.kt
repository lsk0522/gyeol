package io.github.lsk0522.gyeol.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.BottomBar
import io.github.lsk0522.gyeol.core.Destination
import kotlin.math.roundToInt

@Composable
fun BarEditScreen(bar: BottomBar, onBack: () -> Unit, update: ((BottomBar) -> BottomBar) -> Unit) {
    val muted = LocalColors.current.muted
    Screen(
        stringResource(R.string.settings_bar),
        onBack,
        action = { HeaderAction(stringResource(R.string.bar_reset)) { update { BottomBar.Default } } },
    ) {
        SectionTitle(
            stringResource(R.string.bar_current),
            stringResource(R.string.bar_limit, BottomBar.MAX_TABS),
            first = true,
        )
        CurrentTabs(bar, update)
        if (bar.tabs.size == BottomBar.MIN_TABS) {
            Hint(stringResource(R.string.bar_minimum, BottomBar.MIN_TABS))
        }

        SectionTitle(stringResource(R.string.bar_available))
        bar.available.forEachIndexed { index, tab ->
            if (index > 0) Divider()
            val name = stringResource(tab.label)
            val addTab = stringResource(R.string.bar_add_tab, name)
            ListRow(tab.icon, name) {
                TextKey(
                    stringResource(R.string.bar_add),
                    { update { it.add(tab) } },
                    Modifier.semantics { contentDescription = addTab },
                    icon = R.drawable.ic_plus,
                    enabled = !bar.isFull,
                    minHeight = 44.dp,
                )
            }
        }
        if (bar.isFull) Hint(stringResource(R.string.bar_full))
        Text(stringResource(R.string.bar_preview), Modifier.padding(top = 28.dp), size = 14.sp, color = muted)
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, Modifier.padding(top = 8.dp), size = 14.sp, color = LocalColors.current.muted)
}

/** A drag in progress: which tab, where it started and how far the finger has gone since. */
private data class Drag(val tab: Destination, val startIndex: Int, val distance: Float = 0f)

@Composable
private fun CurrentTabs(bar: BottomBar, update: ((BottomBar) -> BottomBar) -> Unit) {
    var drag by remember { mutableStateOf<Drag?>(null) }
    var rowHeight by remember { mutableIntStateOf(1) }
    Column {
        bar.tabs.forEachIndexed { index, tab ->
            key(tab) {
                val own = drag?.takeIf { it.tab == tab }
                Column(
                    Modifier
                        .zIndex(if (own != null) 1f else 0f)
                        // Solid, so the rows it passes over do not show through.
                        .background(LocalColors.current.background)
                        .onSizeChanged { rowHeight = maxOf(1, it.height) }
                        .graphicsLayer {
                            // Stay under the finger, whatever place the tab has moved to so far.
                            translationY = own?.let { it.distance - (index - it.startIndex) * rowHeight } ?: 0f
                            alpha = if (own != null) 0.85f else 1f
                        },
                ) {
                    if (index > 0) Divider()
                    ListRow(tab.icon, stringResource(tab.label)) {
                        if (tab == BottomBar.PINNED) AlwaysShown() else RemoveButton(tab, bar.canRemove(tab), update)
                        DragHandle(
                            tab = tab,
                            index = index,
                            lastIndex = bar.tabs.lastIndex,
                            rowHeight = { rowHeight },
                            onDrag = { drag = it },
                            onMove = { steps -> update { it.move(tab, steps) } },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AlwaysShown() {
    val muted = LocalColors.current.muted
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(
            R.drawable.ic_lock_simple_fill,
            size = 16.dp,
            color = muted,
            description = if (hasLargeText()) stringResource(R.string.bar_always_shown) else null,
        )
        if (!hasLargeText()) Text(stringResource(R.string.bar_always_shown), size = 14.5.sp, color = muted)
    }
}

@Composable
private fun RemoveButton(tab: Destination, enabled: Boolean, update: ((BottomBar) -> BottomBar) -> Unit) {
    val touch = rememberTouch()
    Box(
        Modifier
            .size(44.dp)
            .alpha(if (enabled) 1f else 0.3f)
            .touchable(touch, enabled) { update { it.remove(tab) } }
            .shrinks(touch, by = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            R.drawable.ic_minus_circle,
            description = stringResource(R.string.bar_remove_tab, stringResource(tab.label)),
        )
    }
}

/** Drag to reorder. Screen readers get "move up" and "move down" actions instead. */
@Composable
private fun DragHandle(
    tab: Destination,
    index: Int,
    lastIndex: Int,
    rowHeight: () -> Int,
    onDrag: (Drag?) -> Unit,
    onMove: (Int) -> Unit,
) {
    val haptics = rememberHaptics()
    val currentIndex by rememberUpdatedState(index)
    val last by rememberUpdatedState(lastIndex)
    val description = stringResource(R.string.bar_reorder_tab, stringResource(tab.label))
    val up = stringResource(R.string.bar_move_up)
    val down = stringResource(R.string.bar_move_down)
    Box(
        Modifier
            .size(44.dp)
            .semantics {
                contentDescription = description
                customActions = listOfNotNull(
                    CustomAccessibilityAction(up) { onMove(-1); true }.takeIf { index > 0 },
                    CustomAccessibilityAction(down) { onMove(1); true }.takeIf { index < lastIndex },
                )
            }
            .pointerInput(tab) {
                var drag = Drag(tab, 0)
                // Counted here because the new order only reaches this row with the next frame.
                var position = 0
                detectVerticalDragGestures(
                    onDragStart = {
                        drag = Drag(tab, currentIndex)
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
                        onMove(target - position)
                        position = target
                    }
                    onDrag(drag)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(R.drawable.ic_dots_six_vertical)
    }
}
