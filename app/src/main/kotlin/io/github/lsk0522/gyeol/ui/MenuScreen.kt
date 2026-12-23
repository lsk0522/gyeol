package io.github.lsk0522.gyeol.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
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
    R.string.tab_photo to listOf(
        Tool(R.string.tool_crop, R.drawable.ic_crop),
        Tool(R.string.tool_erase, R.drawable.ic_eraser),
        Tool(R.string.tool_portrait, R.drawable.ic_user_focus),
        Tool(R.string.tool_blur, R.drawable.ic_aperture),
        Tool(R.string.tool_batch, R.drawable.ic_images),
    ),
    R.string.tab_video to listOf(
        Tool(R.string.tool_trim, R.drawable.ic_scissors),
        Tool(R.string.tool_speed, R.drawable.ic_speedometer),
        Tool(R.string.tool_stabilize, R.drawable.ic_vibrate),
    ),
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
        val tools = UpcomingTools
            .map { (title, tools) -> title to tools.filter { matches(it.label, query) } }
            .filter { (_, tools) -> tools.isNotEmpty() }

        if (query.isEmpty()) AutoBanner { onOpen(Destination.AUTO) }
        ScreenTiles(screens, onOpen)
        if (tools.isNotEmpty()) SectionTitle(stringResource(R.string.menu_soon))
        tools.forEach { (title, group) -> ToolGroup(stringResource(title), group) }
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

/** The app's main feature, on the same silk as its icon. The only picture in the app that is not a photo. */
@Composable
private fun AutoBanner(onClick: () -> Unit) {
    val touch = rememberTouch()
    val shape = RoundedCornerShape(20.dp)
    val focused by touch.interaction.collectIsFocusedAsState()
    Box(
        Modifier
            .padding(top = 14.dp)
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .touchable(touch, onClick = onClick)
            .shrinks(touch, by = 4.dp)
            .clip(shape)
            .border(3.dp, if (focused) LocalColors.current.ink else Color.Transparent, shape),
        contentAlignment = Alignment.BottomStart,
    ) {
        Image(
            painterResource(R.drawable.silk_banner),
            contentDescription = null,
            Modifier.matchParentSize().drawWithContent {
                drawContent()
                drawRect(Brush.verticalGradient(0.3f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.8f)))
                drawRect(Color.Black, alpha = 0.25f * touch.shade)
            },
            contentScale = ContentScale.Crop,
        )
        Column(Modifier.fillMaxWidth().heightIn(min = 150.dp).padding(20.dp), Arrangement.Bottom) {
            Text(
                stringResource(R.string.tab_auto),
                size = 23.sp, weight = FontWeight.ExtraBold, color = Color.White,
            )
            Text(stringResource(R.string.menu_auto_detail), size = 15.sp, color = Color.White)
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
        textStyle = TextStyle(colors.ink, 16.sp, FontWeight.Medium, fontFamily = Pretendard),
        lineLimits = TextFieldLineLimits.SingleLine,
        cursorBrush = SolidColor(colors.ink),
        decorator = { field ->
            Row(
                Modifier.raised(colors.surfaceTone, depth = 0.dp).heightIn(min = 50.dp).padding(horizontal = 15.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(R.drawable.ic_magnifying_glass, color = colors.muted)
                Box(Modifier.weight(1f)) {
                    if (state.text.isEmpty()) Text(hint, color = colors.muted, maxLines = 1)
                    field()
                }
            }
        },
    )
}

@Composable
private fun ScreenTiles(screens: List<Destination>, onOpen: (Destination) -> Unit) {
    screens.chunked(if (hasLargeText()) 1 else 2).forEach { row ->
        Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            row.forEach { screen ->
                Key(
                    { onOpen(screen) },
                    Modifier.weight(1f).heightIn(min = 62.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Row(
                        Modifier.padding(horizontal = 17.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(screen.icon)
                        Text(stringResource(screen.label), size = 16.5.sp, weight = FontWeight.Bold)
                    }
                }
            }
            if (row.size == 1 && !hasLargeText()) Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun ToolGroup(title: String, tools: List<Tool>) {
    val muted = LocalColors.current.muted
    val columns = if (hasLargeText()) 3 else 5
    Text(title, Modifier.padding(top = 4.dp, bottom = 10.dp), size = 16.sp, weight = FontWeight.Bold, color = muted)
    tools.chunked(columns).forEach { row ->
        Row(Modifier.padding(bottom = 14.dp)) {
            row.forEach { tool ->
                Column(
                    Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(tool.icon, size = 25.dp, color = muted)
                    Text(stringResource(tool.label), size = 13.sp, color = muted, align = TextAlign.Center, maxLines = 2)
                }
            }
            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}
