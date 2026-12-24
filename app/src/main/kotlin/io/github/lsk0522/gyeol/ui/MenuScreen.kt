package io.github.lsk0522.gyeol.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.auto.BatchSession
import io.github.lsk0522.gyeol.core.BottomBar
import io.github.lsk0522.gyeol.core.Destination
import io.github.lsk0522.gyeol.core.edit.Wish
import io.github.lsk0522.gyeol.edit.PhotoMerger

/** Everything that the app can do, to be found by looking or by name. */
@Composable
internal fun MenuScreen(
    bar: BottomBar,
    onOpen: (Destination) -> Unit,
    onPresets: () -> Unit,
    onEdit: (Edited) -> Unit,
    onEditVideo: (EditedVideo) -> Unit,
    onCorrect: (Corrected) -> Unit,
    onCorrectMany: (Batch) -> Unit,
    onMerge: (Merged) -> Unit,
) {
    val search = rememberTextFieldState()
    val query = search.text.trim().toString()
    var showsVideos by rememberSaveable { mutableStateOf(false) }
    val pick = rememberToolPicker(onEdit, onEditVideo, onCorrect, onCorrectMany, onMerge)
    Screen(stringResource(R.string.tab_menu)) {
        SearchField(search, stringResource(R.string.menu_search))
        if (query.isNotEmpty()) return@Screen Results(query, onOpen, onPresets, pick)
        Group(Modifier.padding(top = 18.dp)) {
            FeatureRow(
                R.drawable.ic_magic_wand, stringResource(R.string.tab_auto), stringResource(R.string.menu_auto_detail),
            ) { onOpen(Destination.AUTO) }
        }
        // Tabs already in the bar are one touch away, so they only show up when searched for.
        val screens = bar.available - Destination.AUTO
        Group(Modifier.padding(top = 20.dp)) {
            if (Destination.FILTER in screens) {
                LinkRow(stringResource(Destination.FILTER.label), Destination.FILTER.icon) { onOpen(Destination.FILTER) }
                Divider()
            }
            LinkRow(stringResource(R.string.panel_presets), R.drawable.ic_bookmark_simple, onClick = onPresets)
            (screens - Destination.FILTER).forEach { screen ->
                Divider()
                LinkRow(stringResource(screen.label), screen.icon) { onOpen(screen) }
            }
        }
        BarTextScale {
            Box(Modifier.padding(top = 22.dp)) {
                Segments(
                    listOf(false, true), showsVideos,
                    { stringResource(if (it) R.string.menu_video_tools else R.string.menu_photo_tools) }, fills = true,
                ) { showsVideos = it }
            }
        }
        if (showsVideos) VideoTools(pick) else PhotoTools(pick)
    }
}

@Composable
private fun PhotoTools(pick: ToolPicker) {
    PhotoMenu.forEach { menu ->
        GroupTitle(stringResource(menu.group.menuName))
        Group {
            if (menu.group == ToolGroup.MASK) {
                ToolGrid(MenuShapes.map { shape ->
                    ToolKey(shape.icon, shape.kindName()) { pick.photo(ToolStart(Panel.MASK_AREA, shape = shape)) }
                })
            } else {
                ToolGrid(menu.panels.map { ToolKey(it.icon, stringResource(it.menuName)) { pick.photo(ToolStart(it)) } })
            }
        }
    }
    GroupTitle(stringResource(R.string.menu_many))
    Group { ToolGrid(ManyTool.entries.map { ToolKey(it.icon, stringResource(it.label)) { pick.many(it) } }) }
    if (pick.neededMore) GroupNote(stringResource(R.string.menu_pick_two))
}

@Composable
private fun VideoTools(pick: ToolPicker) {
    VideoMenu.forEach { menu ->
        GroupTitle(stringResource(menu.group.menuName))
        Group { ToolGrid(menu.panels.map { ToolKey(it.icon, stringResource(it.menuName)) { pick.video(ToolStart(it)) } }) }
    }
    GroupTitle(stringResource(R.string.menu_soon))
    Group { ToolGrid(listOf(ToolKey(R.drawable.ic_vibrate, stringResource(R.string.tool_stabilize), onClick = null))) }
}

/** Lets the user pick what a tool is for, and opens it with that. */
private class ToolPicker(
    /** Whether only one photo was picked for something that takes several. */
    val neededMore: Boolean,
    val photo: (ToolStart) -> Unit,
    val video: (ToolStart) -> Unit,
    val many: (ManyTool) -> Unit,
)

@Composable
private fun rememberToolPicker(
    onEdit: (Edited) -> Unit, onEditVideo: (EditedVideo) -> Unit, onCorrect: (Corrected) -> Unit, onCorrectMany: (Batch) -> Unit,
    onMerge: (Merged) -> Unit,
): ToolPicker {
    // Android may close the app while its picker is open.
    var tool by rememberSaveable(stateSaver = ToolStart.Saver) { mutableStateOf<ToolStart?>(null) }
    var many by rememberSaveable { mutableStateOf(ManyTool.CORRECT) }
    var neededMore by rememberSaveable { mutableStateOf(false) }
    val photo = rememberLauncherForActivityResult(PickVisualMedia()) { uri -> if (uri != null) onEdit(Edited(uri, tool = tool)) }
    val video = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null) onEditVideo(EditedVideo(uri, tool = tool))
    }
    fun picked(uris: List<Uri>) {
        val kind = many.kind
        when {
            uris.isEmpty() -> Unit
            kind != null && uris.size == 1 -> neededMore = true
            // Older phones let any number be picked.
            kind != null -> onMerge(Merged(uris.take(PhotoMerger.MOST), kind))
            uris.size == 1 -> onCorrect(Corrected(uris.single()))
            else -> onCorrectMany(Batch(uris.take(BatchSession.MOST), hasPlaces = false))
        }
    }
    val toCorrect = rememberLauncherForActivityResult(PickMultipleVisualMedia(MOST_PICKED), ::picked)
    val toMerge = rememberLauncherForActivityResult(PickMultipleVisualMedia(PhotoMerger.MOST), ::picked)
    val photos = PickVisualMediaRequest(PickVisualMedia.ImageOnly)
    return ToolPicker(
        neededMore,
        photo = {
            tool = it
            photo.launch(photos)
        },
        video = {
            tool = it
            video.launch(PickVisualMediaRequest(PickVisualMedia.VideoOnly))
        },
        many = {
            many = it
            neededMore = false
            (if (it.kind == null) toCorrect else toMerge).launch(photos)
        },
    )
}

/** Something that was found by its name, and where it is. */
private class Result(@DrawableRes val icon: Int, val name: String, val place: String, val onClick: () -> Unit)

/** The tabs, the tools for photos and those for videos that fit to [query]. */
@Composable
private fun Results(query: String, onOpen: (Destination) -> Unit, onPresets: () -> Unit, pick: ToolPicker) {
    val screens = (Destination.entries - Destination.MENU).filter { matches(it.label, query) }
    val hasPresets = matches(R.string.panel_presets, query)
    val photos = photoResults(query, pick)
    val videos = toolResults(query, VideoMenu, isVideo = true, pick.video)
    val soon = matches(R.string.tool_stabilize, query)

    if (screens.isNotEmpty() || hasPresets) {
        Group(Modifier.padding(top = 18.dp)) {
            screens.forEachIndexed { index, screen ->
                if (index > 0) Divider()
                LinkRow(stringResource(screen.label), screen.icon) { onOpen(screen) }
            }
            if (hasPresets) {
                if (screens.isNotEmpty()) Divider()
                LinkRow(stringResource(R.string.panel_presets), R.drawable.ic_bookmark_simple, onClick = onPresets)
            }
        }
    }
    ResultRows(R.string.menu_photo_tools, photos)
    if (pick.neededMore && photos.isNotEmpty()) GroupNote(stringResource(R.string.menu_pick_two))
    ResultRows(R.string.menu_video_tools, videos)
    if (soon) {
        GroupTitle(stringResource(R.string.menu_soon))
        Group { ListRow(stringResource(R.string.tool_stabilize), icon = R.drawable.ic_vibrate, enabled = false) }
    }
    if (screens.isEmpty() && !hasPresets && photos.isEmpty() && videos.isEmpty() && !soon) {
        Text(
            stringResource(R.string.menu_no_results),
            Modifier.fillMaxWidth().padding(top = 40.dp),
            color = LocalColors.current.muted,
            align = TextAlign.Center,
        )
    }
    // The last rows can be scrolled above the keyboard.
    Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.ime))
}

@Composable
private fun photoResults(query: String, pick: ToolPicker): List<Result> {
    val masks = MaskShapes.filter { it.kindName().contains(query, ignoreCase = true) }.map { shape ->
        Result(shape.icon, shape.kindName(), stringResource(R.string.menu_masks)) {
            pick.photo(ToolStart(Panel.MASK_AREA, shape = shape))
        }
    }
    val many = ManyTool.entries.filter { matches(it.label, query) }.map {
        Result(it.icon, stringResource(it.label), stringResource(R.string.menu_many)) { pick.many(it) }
    }
    return (many + toolResults(query, PhotoMenu, isVideo = false, pick.photo) + masks).byName(query)
}

/** Those that are called just like that come first. */
private fun List<Result>.byName(query: String) = sortedBy { !it.name.equals(query, ignoreCase = true) }

@Composable
private fun toolResults(query: String, menu: List<MenuGroup>, isVideo: Boolean, onPick: (ToolStart) -> Unit): List<Result> {
    val panels = menu.flatMap { it.panels.asList() }
    val all = find(query, Wish.find(query), menu.map { it.group }, isVideo, Panel::menuName).filter { it.panel in panels }
    val places = all.filterIsInstance<Found.Place>().map { it.panel }
    return all.mapNotNull { found ->
        when (found) {
            // Some tools are named after their main value, and one row is enough for both.
            is Found.Value -> if (found.panel in places && found.adjustment.fullName() == stringResource(found.panel.menuName)) null else Result(
                found.panel.icon, found.adjustment.fullName(),
                stringResource(R.string.tools_place, stringResource(found.group.menuName), stringResource(found.panel.menuName)),
            ) { onPick(ToolStart(found.panel, found.adjustment)) }
            is Found.Place -> Result(found.panel.icon, stringResource(found.panel.menuName), stringResource(found.group.menuName)) {
                onPick(ToolStart(found.panel))
            }
        }
    }.byName(query)
}

@Composable
private fun ResultRows(@StringRes title: Int, results: List<Result>) {
    if (results.isEmpty()) return
    val colors = LocalColors.current
    GroupTitle(stringResource(title))
    Group {
        results.forEachIndexed { index, result ->
            if (index > 0) Divider()
            val touch = rememberTouch()
            Row(
                Modifier
                    .fillMaxWidth()
                    .touchable(touch, onClick = result.onClick)
                    .pressedRow(touch)
                    .heightIn(min = 58.dp)
                    .padding(horizontal = RowSpace, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(RowIconGap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(result.icon, size = RowIconSize, color = colors.tint)
                Column(Modifier.weight(1f)) {
                    Text(result.name, maxLines = 2)
                    Text(result.place, size = 14.sp, color = colors.muted, maxLines = 1)
                }
                LinkArrow()
            }
        }
    }
}

@Composable
private fun matches(@StringRes label: Int, query: String) = stringResource(label).contains(query, ignoreCase = true)

@Composable
internal fun SearchField(state: TextFieldState, hint: String) {
    val colors = LocalColors.current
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

/** @property onClick null while there is no such tool yet */
private class ToolKey(@DrawableRes val icon: Int, val name: String, val onClick: (() -> Unit)?)

@Composable
private fun ToolGrid(tools: List<ToolKey>) {
    val colors = LocalColors.current
    val columns = if (hasLargeText()) 3 else 4
    Column(Modifier.padding(horizontal = 4.dp, vertical = 6.dp)) {
        tools.chunked(columns).forEach { row ->
            Row {
                row.forEach { tool ->
                    val touch = rememberTouch()
                    Column(
                        Modifier
                            .weight(1f)
                            .then(
                                if (tool.onClick == null) Modifier
                                else Modifier.touchable(touch, onClick = tool.onClick).fades(touch).shrinks(touch, by = 3.dp),
                            )
                            .heightIn(min = 70.dp)
                            .padding(horizontal = 2.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(tool.icon, size = 28.dp, color = if (tool.onClick == null) colors.muted else colors.tint)
                        Text(
                            tool.name, size = 13.5.sp, color = if (tool.onClick == null) colors.muted else colors.ink,
                            align = TextAlign.Center, maxLines = 2,
                        )
                    }
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}
