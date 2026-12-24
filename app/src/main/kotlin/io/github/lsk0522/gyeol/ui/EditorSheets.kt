package io.github.lsk0522.gyeol.ui

import android.graphics.Bitmap
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.edit.Adjustment
import io.github.lsk0522.gyeol.core.edit.Edits
import io.github.lsk0522.gyeol.core.edit.Part
import io.github.lsk0522.gyeol.core.edit.Preset
import io.github.lsk0522.gyeol.core.edit.Presets
import io.github.lsk0522.gyeol.core.edit.Version
import io.github.lsk0522.gyeol.core.edit.changedParts
import io.github.lsk0522.gyeol.core.edit.oneLine
import io.github.lsk0522.gyeol.core.edit.forVideo
import io.github.lsk0522.gyeol.edit.EditorSession
import io.github.lsk0522.gyeol.edit.PhotoSession
import kotlinx.coroutines.launch

/** Everything that slides up over the editor. */
@Composable
internal fun EditorSheets(session: EditorSession, state: EditorState) {
    // Stays the same while it slides away.
    val kind = rememberLast(state.sheet)
    val close = { state.open(null) }
    val toVersions = { state.open(SheetKind.VERSIONS) }
    val onClose = when (kind) {
        SheetKind.MORE, SheetKind.NAME_VERSION, SheetKind.DELETE_VERSION -> toVersions
        else -> close
    }
    Sheet(state.sheet != null, onClose) {
        when (kind) {
            null -> Unit
            SheetKind.HISTORY, SheetKind.VERSIONS -> if (session is PhotoSession) HistoryPage(kind, session, state, close)
            SheetKind.MORE, SheetKind.NAME_VERSION, SheetKind.DELETE_VERSION -> if (session is PhotoSession)
                rememberLast(session.versions.getOrNull(state.target))?.let { VersionPages(kind, it, session, state, toVersions) }
            SheetKind.NEW_PRESET -> NewPresetPage(session, state, close)
            SheetKind.PASTE -> PartsPage(
                R.string.preset_paste_title, R.string.preset_paste, R.string.preset_paste_parts,
                R.string.preset_paste_note, session.tools.copied?.let { if (session.isVideo) it.forVideo() else it } ?: Edits(), close,
            ) { parts ->
                session.tools.copied?.let { session.take(it, parts) }
                close()
            }
            SheetKind.NAME_PRESET, SheetKind.REPLACE_PRESET, SheetKind.DELETE_PRESET -> {
                val presets by session.tools.presets.presets.collectAsStateWithLifecycle()
                rememberLast(presets?.all?.getOrNull(state.target).takeIf { state.sheet != null })?.let { preset ->
                    if (kind == SheetKind.REPLACE_PRESET) ReplacePage(preset, session, state, close)
                    else PresetPages(kind, preset, state.target, close, session.tools.presets::update) { state.preset = -1 }
                }
            }
            SheetKind.DELETE_FILE -> DeleteFilePage(session, close)
            SheetKind.LENSES -> if (session is PhotoSession) LensesPage(session, close)
            SheetKind.PEOPLE -> PeoplePage(session, state, close)
            SheetKind.LANDSCAPE -> LandscapePage(session, state, close)
            SheetKind.MASK -> MaskPage(session, state, close)
            SheetKind.NAME_MASK -> NameMaskPage(session, state, close)
            SheetKind.ASK_AI -> AskAiPage(state, close)
            SheetKind.EXPLAIN -> Adjustment.entries.getOrNull(state.target)?.let { ExplainPage(it, session, close) }
        }
    }
}

@Composable
private fun VersionPages(kind: SheetKind, version: Version, session: PhotoSession, state: EditorState, onClose: () -> Unit) =
    when (kind) {
        SheetKind.NAME_VERSION -> NamePage(version.name, version.name, onClose) { name ->
            if (name.isNotEmpty()) session.rename(version, name)
            onClose()
        }
        SheetKind.DELETE_VERSION -> AskPage(
            stringResource(R.string.version_delete_ask, version.name), stringResource(R.string.version_delete_note),
            stringResource(R.string.edit_delete),
            {
                session.remove(version)
                onClose()
            },
            onClose,
        )
        else -> MorePage(
            version.name,
            onRename = { state.open(SheetKind.NAME_VERSION, state.target) },
            onDelete = { state.open(SheetKind.DELETE_VERSION, state.target) },
        )
    }

/** What else can be done with something that has a name. */
@Composable
internal fun MorePage(name: String, onRename: () -> Unit, onDelete: () -> Unit) = SheetPage(name) {
    Group {
        ActionRow(stringResource(R.string.edit_rename), onRename)
        Divider(start = RowSpace)
        ActionRow(stringResource(R.string.edit_delete), onDelete)
    }
}

@Composable
private fun ActionRow(title: String, onClick: () -> Unit) {
    val touch = rememberTouch()
    ListRow(title, Modifier.touchable(touch, onClick = onClick).pressedRow(touch), color = LocalColors.current.tint)
}

@Composable
private fun NewPresetPage(session: EditorSession, state: EditorState, onClose: () -> Unit) {
    val store = session.tools.presets
    val place = store.presets.collectAsStateWithLifecycle().value?.all?.size ?: 0
    val name = rememberTextFieldState()
    val edits = session.settled
    PartsPage(
        R.string.preset_new, R.string.edit_save, R.string.preset_parts, R.string.preset_parts_note, edits, onClose,
        name, stringResource(R.string.preset_numbered, place + 1),
    ) { parts ->
        store.update { it.plus(Preset.of(name.text.toString(), edits, parts)) }
        state.preset = place
        onClose()
    }
}

@Composable
private fun ReplacePage(preset: Preset, session: EditorSession, state: EditorState, onClose: () -> Unit) = AskPage(
    stringResource(R.string.preset_replace_ask, preset.shownName(state.target)),
    stringResource(R.string.preset_replace_note), stringResource(R.string.preset_replace),
    {
        val edits = session.settled
        // The frame is taken along only where it was before.
        val parts = edits.changedParts.let { all -> if (Part.FRAME in preset.parts) all else all - Part.FRAME }
        if (parts.isNotEmpty()) {
            session.tools.presets.update { it.with(state.target, Preset.of(preset.name, edits, parts)) }
        }
        onClose()
    },
    onClose,
)

@Composable
private fun DeleteFilePage(session: EditorSession, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    val file = rememberLast(LocalColorFiles.current.find { it.id == session.edits.profile?.id }) ?: return
    AskPage(
        stringResource(R.string.lut_remove_ask, file.name), stringResource(R.string.lut_remove_note),
        stringResource(R.string.edit_delete),
        {
            session.apply(session.edits.withProfile(null))
            scope.launch { session.tools.colorFiles.remove(file.id) }
            onClose()
        },
        onClose,
    )
}

/** Renames or deletes one of the presets, in the editor and on the page of all presets. */
@Composable
internal fun PresetPages(
    kind: SheetKind, preset: Preset, place: Int, onClose: () -> Unit,
    update: ((Presets) -> Presets) -> Unit, onDeleted: () -> Unit = {},
) = if (kind == SheetKind.NAME_PRESET) {
    NamePage(preset.name, stringResource(R.string.preset_numbered, place + 1), onClose) { name ->
        update { it.with(place, preset.copy(name = name)) }
        onClose()
    }
} else {
    AskPage(
        stringResource(R.string.preset_delete_ask, preset.shownName(place)),
        stringResource(R.string.preset_delete_note), stringResource(R.string.edit_delete),
        {
            update { it.without(place) }
            onDeleted()
            onClose()
        },
        onClose,
    )
}

@Composable
internal fun NamePage(name: String, hint: String, onClose: () -> Unit, onSave: (String) -> Unit) {
    val text = rememberTextFieldState(name)
    SheetPage(
        stringResource(R.string.edit_rename),
        bar = {
            SheetBar(
                it, { TextKey(stringResource(R.string.edit_cancel), onClose) },
                { TextKey(stringResource(R.string.edit_save), { onSave(text.text.toString().oneLine()) }) },
            )
        },
    ) { NameField(text, hint, Modifier.padding(top = 4.dp, bottom = 8.dp)) }
}

/** Lets the user say which parts of [edits] to take, and give a [name] if there is one to give. */
@Composable
private fun PartsPage(
    @StringRes title: Int, @StringRes action: Int, @StringRes about: Int, @StringRes note: Int,
    edits: Edits, onClose: () -> Unit, name: TextFieldState? = null, hint: String = "", onDone: (Set<Part>) -> Unit,
) {
    val offered = edits.changedParts
    var chosen by remember(edits) { mutableStateOf(offered intersect Part.Usual) }
    SheetPage(
        stringResource(title),
        bar = {
            SheetBar(
                it, { TextKey(stringResource(R.string.edit_cancel), onClose) },
                { TextKey(stringResource(action), { onDone(chosen) }, enabled = chosen.isNotEmpty()) },
            )
        },
    ) {
        if (name != null) NameField(name, hint, Modifier.padding(top = 4.dp))
        GroupTitle(stringResource(about), first = name == null)
        Group {
            offered.sorted().forEachIndexed { index, part ->
                if (index > 0) Divider(start = RowSpace)
                val on = part in chosen
                val touch = rememberTouch()
                ListRow(
                    stringResource(part.label),
                    Modifier
                        .toggleable(on, touch.interaction, null, role = Role.Checkbox) {
                            chosen = if (it) chosen + part else chosen - part
                        }
                        .pressedRow(touch),
                ) {
                    Text(
                        part.detail(edits), Modifier.widthIn(max = 190.dp),
                        size = 15.sp, color = LocalColors.current.muted, maxLines = 1,
                    )
                    CheckMark(on)
                }
            }
        }
        GroupNote(stringResource(note))
    }
}

/** Whether something is among those that were chosen. */
@Composable
internal fun CheckMark(on: Boolean) {
    val colors = LocalColors.current
    if (on) {
        Box(Modifier.size(24.dp).background(colors.tint, CircleShape), Alignment.Center) {
            Icon(R.drawable.ic_check, size = 16.dp, color = colors.onTint)
        }
    } else {
        Box(Modifier.size(24.dp).drawBehind { drawCircle(colors.faint, size.width / 2 - 1.dp.toPx(), style = Stroke(1.5.dp.toPx())) })
    }
}

@Composable
private fun HistoryPage(kind: SheetKind, session: PhotoSession, state: EditorState, onClose: () -> Unit) = SheetPage(
    stringResource(R.string.edit_history),
    bar = { title ->
        SheetBar(title, end = { TextKey(stringResource(R.string.edit_done), onClose) }) {
            Segments(
                listOf(SheetKind.HISTORY, SheetKind.VERSIONS), kind,
                { stringResource(if (it == SheetKind.HISTORY) R.string.history_steps else R.string.history_versions) },
            ) { state.open(it) }
        }
    },
) { if (kind == SheetKind.HISTORY) Steps(session) else Versions(session, state) }

@Composable
private fun Steps(session: PhotoSession) {
    val colors = LocalColors.current
    val history = session.history
    val steps = history.steps
    Group(Modifier.padding(top = 4.dp)) {
        for (step in steps.indices.reversed()) key(step) {
            if (step < steps.lastIndex) Divider(start = RowSpace)
            val on = step == history.position
            val touch = rememberTouch()
            val (name, value) = when {
                step > 0 -> describeStep(steps[step - 1], steps[step])
                history.hasForgotten -> stringResource(R.string.history_oldest) to ""
                else -> stringResource(R.string.history_first) to ""
            }
            ListRow(
                name,
                Modifier
                    .selectable(on, touch.interaction, null, role = Role.RadioButton) { session.goTo(step) }
                    .pressedRow(touch)
                    // Undone, but not gone until something else is changed.
                    .alpha(if (step > history.position) 0.42f else 1f),
            ) {
                Text(value, size = 16.sp, color = colors.muted, align = TextAlign.End, maxLines = 1)
                Box(Modifier.size(22.dp)) { if (on) Icon(R.drawable.ic_check, size = 22.dp, color = colors.tint) }
            }
        }
    }
    GroupNote(stringResource(R.string.history_note))
}

@Composable
private fun Versions(session: PhotoSession, state: EditorState) {
    val versions = session.versions
    val name = stringResource(R.string.version_numbered, freeNumber(versions))
    Group(Modifier.padding(top = 4.dp)) {
        val touch = rememberTouch()
        ListRow(
            stringResource(R.string.version_add),
            Modifier.touchable(touch) { session.keepVersion(name) }.pressedRow(touch),
            icon = R.drawable.ic_plus, color = LocalColors.current.tint,
        )
    }
    if (versions.isEmpty()) return
    GroupTitle(stringResource(R.string.version_all))
    Group {
        versions.forEachIndexed { index, version ->
            if (index > 0) Divider(start = RowSpace)
            val picture by produceState<Bitmap?>(null, version.edits, session.photo) { value = session.picture(version.edits) }
            PictureRow(
                version.name, whenEdited(version.madeAt), picture, { session.apply(version.edits) },
            ) { state.open(SheetKind.MORE, index) }
        }
    }
    GroupNote(stringResource(R.string.version_note))
}

/** The number for the next version. Names that people gave do not count. */
@Composable
private fun freeNumber(versions: List<Version>): Int {
    val names = versions.map { it.name }.toSet()
    var number = 1
    while (stringResource(R.string.version_numbered, number) in names) number++
    return number
}

/** A row with a small picture, and a key for what else can be done. */
@Composable
internal fun PictureRow(
    title: String, detail: String, picture: Bitmap?, onClick: (() -> Unit)?, onMore: () -> Unit,
) {
    val colors = LocalColors.current
    val touch = rememberTouch()
    val pressed = if (onClick == null) Modifier else Modifier.touchable(touch, onClick = onClick).pressedRow(touch)
    Row(
        Modifier.fillMaxWidth().then(pressed).heightIn(min = 64.dp).padding(start = RowSpace, end = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Thumb(picture, Modifier.size(48.dp).clip(RoundedCornerShape(6.dp)))
        Column(Modifier.weight(1f)) {
            Text(title, maxLines = 1)
            Text(detail, size = 14.sp, color = colors.muted, maxLines = 1)
        }
        BareKey(onMore) {
            Icon(R.drawable.ic_dots_three, color = colors.muted, description = stringResource(R.string.edit_more, title))
        }
    }
}
