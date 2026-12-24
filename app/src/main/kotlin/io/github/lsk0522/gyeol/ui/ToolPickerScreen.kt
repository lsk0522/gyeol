package io.github.lsk0522.gyeol.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.edit.Adjustment
import io.github.lsk0522.gyeol.core.edit.ToolList

/** Where the user puts together their own panel of sliders. */
@Composable
internal fun ToolPickerScreen(tools: ToolList, onBack: () -> Unit, update: ((ToolList) -> ToolList) -> Unit) {
    BackHandler(onBack = onBack)
    val search = rememberTextFieldState()
    val query = search.text.trim()
    Screen(stringResource(R.string.tools_pick), onBack, R.string.edit_short) {
        SearchField(search, stringResource(R.string.tools_search))
        if (query.isEmpty()) {
            GroupTitle(stringResource(R.string.tools_mine, tools.all.size))
            if (tools.all.isEmpty()) {
                GroupNote(stringResource(R.string.tools_none))
            } else {
                Group {
                    ReorderRows(
                        tools.all, { it.fullName() },
                        { tool, steps -> update { it.moved(it.all.indexOf(tool), it.all.indexOf(tool) + steps) } },
                    ) { tool, handle ->
                        if (tool != tools.all.first()) Divider(start = RowSpace)
                        ListRow(tool.fullName()) { handle() }
                    }
                }
            }
        }
        var found = false
        ToolGroup.OfPhotos.forEach { group ->
            val rows = group.panels.flatMap { panel -> panel.adjustments.filter { it in Choices }.map { panel to it } }
                .filter { (panel, tool) ->
                    query.isEmpty() || tool.fullName().contains(query, ignoreCase = true) ||
                        stringResource(panel.label).contains(query, ignoreCase = true)
                }
            if (rows.isEmpty()) return@forEach
            found = true
            GroupTitle(stringResource(group.label))
            Group {
                rows.forEachIndexed { index, (panel, tool) ->
                    if (index > 0) Divider(start = RowSpace)
                    ToolRow(
                        tool, stringResource(R.string.tools_place, stringResource(group.label), stringResource(panel.label)),
                        on = tool in tools.all,
                    ) { update { it.toggled(tool) } }
                }
            }
        }
        if (!found) {
            Text(
                stringResource(R.string.menu_no_results), Modifier.fillMaxWidth().padding(top = 40.dp),
                color = LocalColors.current.muted, align = TextAlign.Center,
            )
        }
    }
}

private val Choices = ToolList.Choices.toSet()

@Composable
private fun ToolRow(tool: Adjustment, place: String, on: Boolean, onChange: () -> Unit) {
    val touch = rememberTouch()
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(on, touch.interaction, null, role = Role.Checkbox) { onChange() }
            .pressedRow(touch)
            .heightIn(min = 56.dp)
            .padding(horizontal = RowSpace, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(tool.fullName(), maxLines = 2)
            Text(place, size = 14.sp, color = LocalColors.current.muted, maxLines = 1)
        }
        CheckMark(on)
    }
}
