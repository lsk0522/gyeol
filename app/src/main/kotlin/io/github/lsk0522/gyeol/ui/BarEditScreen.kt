package io.github.lsk0522.gyeol.ui

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.BottomBar
import io.github.lsk0522.gyeol.core.Destination

@Composable
fun BarEditScreen(bar: BottomBar, onBack: () -> Unit, update: ((BottomBar) -> BottomBar) -> Unit) {
    Screen(
        stringResource(R.string.settings_bar),
        onBack,
        action = { TextKey(stringResource(R.string.bar_reset), { update { BottomBar.Default } }) },
    ) {
        GroupTitle(
            stringResource(R.string.bar_current),
            stringResource(R.string.bar_limit, BottomBar.MAX_TABS),
            first = true,
        )
        Group { CurrentTabs(bar, update) }
        GroupNote(
            if (bar.tabs.size == BottomBar.MIN_TABS) {
                stringResource(R.string.bar_minimum, BottomBar.MIN_TABS)
            } else {
                stringResource(R.string.bar_preview)
            },
        )

        GroupTitle(stringResource(R.string.bar_available))
        Group {
            bar.available.forEachIndexed { index, tab ->
                if (index > 0) Divider()
                val name = stringResource(tab.label)
                val addTab = stringResource(R.string.bar_add_tab, name)
                ListRow(name, icon = tab.icon) {
                    TextKey(
                        stringResource(R.string.bar_add),
                        { update { it.add(tab) } },
                        Modifier.semantics { contentDescription = addTab },
                        icon = R.drawable.ic_plus,
                        enabled = !bar.isFull,
                    )
                }
            }
        }
        if (bar.isFull) GroupNote(stringResource(R.string.bar_full))
    }
}

@Composable
private fun CurrentTabs(bar: BottomBar, update: ((BottomBar) -> BottomBar) -> Unit) = ReorderRows(
    bar.tabs, { stringResource(it.label) }, { tab, steps -> update { it.move(tab, steps) } },
) { tab, handle ->
    if (tab != bar.tabs.first()) Divider()
    ListRow(stringResource(tab.label), icon = tab.icon) {
        if (tab == BottomBar.PINNED) AlwaysShown() else RemoveButton(tab, bar.canRemove(tab), update)
        handle()
    }
}

@Composable
private fun AlwaysShown() {
    val muted = LocalColors.current.muted
    val words = stringResource(R.string.bar_always_shown)
    // Large text leaves no room for the words next to the tab's name.
    if (hasLargeText()) {
        Icon(R.drawable.ic_lock_simple_fill, size = 18.dp, color = muted, description = words)
    } else {
        Text(words, size = 15.sp, color = muted)
    }
}

@Composable
private fun RemoveButton(tab: Destination, enabled: Boolean, update: ((BottomBar) -> BottomBar) -> Unit) {
    BareKey({ update { it.remove(tab) } }, enabled = enabled) {
        Icon(
            R.drawable.ic_minus_circle,
            color = LocalColors.current.tint,
            description = stringResource(R.string.bar_remove_tab, stringResource(tab.label)),
        )
    }
}
