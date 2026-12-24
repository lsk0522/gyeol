package io.github.lsk0522.gyeol.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.edit.Filter
import io.github.lsk0522.gyeol.core.edit.LookChoice
import io.github.lsk0522.gyeol.core.edit.Preset
import io.github.lsk0522.gyeol.core.edit.OnlyForPhotos
import io.github.lsk0522.gyeol.core.edit.Presets
import io.github.lsk0522.gyeol.core.edit.ToolList
import io.github.lsk0522.gyeol.edit.EditorSession
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class FilterKind(@StringRes val label: Int, val first: Filter) {
    BASIC(R.string.filters_basic, Filter.CLEAR),
    FILM(R.string.filters_film, Filter.SOFT_FILM),
    SCENE(R.string.filters_scene, Filter.PORTRAIT),
    MONO(R.string.filters_mono, Filter.SOFT_MONO),
    ;

    companion object {
        fun of(filter: Filter) = entries.last { it.first <= filter }
    }
}

@Composable
internal fun FilterPanel(session: EditorSession) {
    val edits = session.edits
    val chosen = edits.filter
    val list = rememberLazyListState(chosen?.let { Filter.find(it.id) }?.let { maxOf(0, it.ordinal - 1) } ?: 0)
    val scope = rememberCoroutineScope()
    val shown by remember(list, chosen) {
        derivedStateOf {
            when {
                !list.canScrollForward && !list.canScrollBackward -> chosen?.let { Filter.find(it.id) }?.let(FilterKind::of)
                !list.canScrollForward -> FilterKind.entries.last()
                else -> FilterKind.of(Filter.entries[list.firstVisibleItemIndex])
            }
        }
    }
    WordRow {
        FilterKind.entries.forEach { kind ->
            WordKey(stringResource(kind.label), kind == shown) {
                scope.launch { list.animateScrollToItem(kind.first.ordinal) }
            }
        }
    }
    val plain = session.settled.withFilter(null)
    LookStrip(list) {
        itemsIndexed(Filter.entries, key = { _, filter -> filter.id }) { _, filter ->
            val on = chosen?.id == filter.id
            Look(session, stringResource(filter.label), plain.withFilter(LookChoice(filter.id)), on) {
                session.apply(session.edits.withFilter(if (on) null else LookChoice(filter.id)))
            }
        }
    }
    if (chosen == null) {
        PanelNote(stringResource(R.string.filters_hint))
    } else {
        Strength(chosen, session::commit) { session.change(session.edits.withFilter(it)) }
    }
}

/** How much of a filter or profile is laid over the photo. */
@Composable
internal fun Strength(choice: LookChoice, onDone: () -> Unit, onChange: (LookChoice) -> Unit) = Padded {
    ValueSlider(
        stringResource(R.string.adjust_strength), choice.strength, 0..100, 100, "${choice.strength}",
        { onChange(choice.copy(strength = it)) }, onDone, origin = 0,
    )
}

@Composable
internal fun PresetPanel(session: EditorSession, state: EditorState) {
    val edits = session.edits
    val presets = session.tools.presets.presets.collectAsStateWithLifecycle().value ?: Presets()
    val hasChanges = !edits.isUnchanged
    LookStrip {
        itemsIndexed(presets.all) { index, preset ->
            Look(session, preset.shownName(index), preset.applyTo(session.settled), index == state.preset) {
                state.preset = index
                session.take(preset.edits, preset.parts)
            }
        }
        if (!presets.isFull && hasChanges) {
            item { LookKey(stringResource(R.string.preset_new), R.drawable.ic_plus) { state.open(SheetKind.NEW_PRESET) } }
        }
    }
    val chosen = presets.all.getOrNull(state.preset)
    when {
        chosen != null -> ChosenPreset(chosen, state, hasChanges)
        presets.all.isEmpty() || !hasChanges ->
            PanelNote(stringResource(if (hasChanges) R.string.preset_empty else R.string.preset_unchanged))
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = SideSpace), horizontalArrangement = Arrangement.SpaceAround) {
        var hasCopied by remember { mutableStateOf(false) }
        LaunchedEffect(hasCopied) {
            delay(COPIED_MILLIS)
            hasCopied = false
        }
        TextKey(
            stringResource(if (hasCopied) R.string.preset_copied else R.string.preset_copy),
            {
                session.tools.copied = edits
                hasCopied = true
            },
            icon = R.drawable.ic_copy, enabled = hasChanges,
        )
        TextKey(
            stringResource(R.string.preset_paste), { state.open(SheetKind.PASTE) },
            icon = R.drawable.ic_clipboard_text, enabled = session.tools.copied != null,
        )
    }
}

private const val COPIED_MILLIS = 1600L

@Composable
private fun ChosenPreset(preset: Preset, state: EditorState, canReplace: Boolean) {
    val line = LocalColors.current.line
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = SideSpace, end = SideSpace, top = 6.dp)
            .drawBehind { drawRect(line, size = Size(size.width, hairline())) }
            .padding(top = 9.dp),
    ) {
        Text(preset.shownName(state.preset), weight = FontWeight.SemiBold, maxLines = 1)
        Text(summary(preset.edits), size = 14.sp, color = LocalColors.current.muted, maxLines = 2)
        Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
            TextKey(stringResource(R.string.edit_rename), { state.open(SheetKind.NAME_PRESET, state.preset) })
            TextKey(
                stringResource(R.string.preset_replace), { state.open(SheetKind.REPLACE_PRESET, state.preset) },
                enabled = canReplace,
            )
            TextKey(stringResource(R.string.edit_delete), { state.open(SheetKind.DELETE_PRESET, state.preset) })
        }
    }
}

/** The sliders that the user has gathered. */
@Composable
internal fun MyToolsPanel(session: EditorSession, tools: ToolList) {
    val usable = if (session.isVideo) tools.all - OnlyForPhotos else tools.all
    if (usable.isEmpty()) return PanelNote(stringResource(R.string.tools_none))
    Padded { usable.forEach { EditSlider(session, it, it.fullName()) } }
}

/** Short words side by side that can be scrolled, one of them chosen. */
@Composable
internal fun WordRow(content: @Composable () -> Unit) = BarTextScale {
    Row(
        Modifier.fillMaxWidth().scrollsSideways().padding(horizontal = 6.dp).selectableGroup(),
    ) { content() }
}

/** A line that says what can be done here. */
@Composable
internal fun PanelNote(text: String) = Text(
    text,
    Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(horizontal = SideSpace, vertical = 10.dp),
    size = 15.sp, color = LocalColors.current.muted,
)
