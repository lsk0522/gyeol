package io.github.lsk0522.gyeol.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.BottomBar
import io.github.lsk0522.gyeol.core.Destination

/** A tool that is not built yet. */
private class Tool(@StringRes val label: Int, @DrawableRes val icon: Int)

private val UpcomingTools = listOf(
    Tool(R.string.tool_crop, R.drawable.ic_crop),
    Tool(R.string.tool_erase, R.drawable.ic_eraser),
    Tool(R.string.tool_portrait, R.drawable.ic_user_focus),
    Tool(R.string.tool_blur, R.drawable.ic_aperture),
    Tool(R.string.tool_batch, R.drawable.ic_images),
    Tool(R.string.tool_trim, R.drawable.ic_scissors),
    Tool(R.string.tool_speed, R.drawable.ic_speedometer),
    Tool(R.string.tool_stabilize, R.drawable.ic_vibrate),
)

@Composable
fun MenuScreen(bar: BottomBar, onOpen: (Destination) -> Unit) {
    val search = rememberTextFieldState()
    val query = search.text.trim()
    Screen(stringResource(R.string.tab_menu)) {
        SearchField(search)
        // Tabs already in the bar are one touch away, so they only show up when searched for.
        val screens = if (query.isEmpty()) {
            bar.available - Destination.AUTO
        } else {
            (Destination.entries - Destination.MENU).filter { matches(it.label, query) }
        }
        val tools = UpcomingTools.filter { matches(it.label, query) }

        if (query.isEmpty()) AutoRow { onOpen(Destination.AUTO) }
        if (screens.isNotEmpty()) {
            Group(Modifier.padding(top = 20.dp)) {
                screens.forEachIndexed { index, screen ->
                    if (index > 0) Divider()
                    LinkRow(stringResource(screen.label), screen.icon) { onOpen(screen) }
                }
            }
        }
        if (tools.isNotEmpty()) {
            GroupTitle(stringResource(R.string.menu_soon))
            Group { ToolGrid(tools) }
        }
        if (screens.isEmpty() && tools.isEmpty()) {
            Text(
                stringResource(R.string.menu_no_results),
                Modifier.fillMaxWidth().padding(top = 40.dp),
                color = LocalColors.current.muted,
                align = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun matches(@StringRes label: Int, query: CharSequence) =
    stringResource(label).contains(query, ignoreCase = true)

/** The app's main feature, larger than the other rows. */
@Composable
private fun AutoRow(onClick: () -> Unit) {
    val colors = LocalColors.current
    val touch = rememberTouch()
    Group(Modifier.padding(top = 18.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .touchable(touch, onClick = onClick)
                .pressedRow(touch)
                .heightIn(min = 80.dp)
                .padding(horizontal = RowSpace, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(48.dp).background(colors.tint, RoundedCornerShape(11.dp)), Alignment.Center) {
                Icon(R.drawable.ic_magic_wand, size = 29.dp, color = colors.onTint)
            }
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.tab_auto), weight = FontWeight.SemiBold)
                Text(stringResource(R.string.menu_auto_detail), size = 14.sp, color = colors.muted)
            }
            LinkArrow()
        }
    }
}

@Composable
private fun SearchField(state: TextFieldState) {
    val colors = LocalColors.current
    val hint = stringResource(R.string.menu_search)
    BasicTextField(
        state,
        Modifier.fillMaxWidth().semantics { contentDescription = hint },
        textStyle = TextStyle(colors.ink, 17.sp, fontFamily = Pretendard),
        lineLimits = TextFieldLineLimits.SingleLine,
        cursorBrush = SolidColor(colors.tint),
        decorator = { field ->
            Row(
                Modifier
                    .background(colors.field, RoundedCornerShape(10.dp))
                    .heightIn(min = 44.dp)
                    .padding(horizontal = 11.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(R.drawable.ic_magnifying_glass, size = 21.dp, color = colors.muted)
                Box(Modifier.weight(1f)) {
                    if (state.text.isEmpty()) Text(hint, color = colors.muted, maxLines = 1)
                    field()
                }
            }
        },
    )
}

@Composable
private fun ToolGrid(tools: List<Tool>) {
    val muted = LocalColors.current.muted
    val columns = if (hasLargeText()) 3 else 4
    Spacer(Modifier.height(14.dp))
    tools.chunked(columns).forEach { row ->
        Row(Modifier.padding(start = 4.dp, end = 4.dp, bottom = 14.dp)) {
            row.forEach { tool ->
                Column(
                    Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(tool.icon, size = 28.dp, color = muted)
                    Text(stringResource(tool.label), size = 13.sp, color = muted, align = TextAlign.Center, maxLines = 2)
                }
            }
            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}
