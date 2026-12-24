package io.github.lsk0522.gyeol.ui

import android.os.Build
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.edit.Adjustment
import io.github.lsk0522.gyeol.core.edit.LensData
import io.github.lsk0522.gyeol.core.edit.SaveOptions
import io.github.lsk0522.gyeol.core.edit.restoresPhoto
import io.github.lsk0522.gyeol.edit.EditorSession
import io.github.lsk0522.gyeol.edit.PhotoSession
import io.github.lsk0522.gyeol.library.EditablePhoto
import kotlin.math.roundToInt

/** A line of [title] that says how things stand, and a smaller [note]. */
@Composable
internal fun StateCard(title: String, note: String? = null) {
    val colors = LocalColors.current
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = SideSpace)
            .drawBehind { drawLine(colors.line, Offset.Zero, Offset(size.width, 0f), hairline()) }
            .padding(vertical = 10.dp)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
    ) {
        Text(title, weight = FontWeight.SemiBold)
        if (note != null) Text(note, Modifier.padding(top = 2.dp), size = 14.sp, color = colors.muted)
    }
}

/** What image models do to all of the photo. */
@Composable
internal fun RestorePanel(session: EditorSession, state: EditorState, photo: EditablePhoto) {
    val edits = session.edits
    Padded {
        AiSlider(session, state, Adjustment.AI_NOISE)
        AiSlider(session, state, Adjustment.AI_SHARPEN)
    }
    val (width, height) = edits.crop.resultSize(photo.width, photo.height)
    val canEnlarge = 4L * width * height <= SaveOptions.MOST_PIXELS
    val enlarges = edits[Adjustment.ENLARGE] == 1
    val ai = LocalAi.current
    SwitchLine(
        stringResource(R.string.adjust_enlarge), enlarges && canEnlarge,
        { on ->
            if (on) state.withAi(ai) { session.apply(session.edits.with(Adjustment.ENLARGE, 1)) }
            else session.apply(edits.with(Adjustment.ENLARGE, 0))
        },
        enabled = canEnlarge,
    )
    val restorer = session.tools.preparer.restorer
    val progress = restorer?.progress?.collectAsState()?.value
    val isBroken = restorer == null || restorer.isBroken.collectAsState().value
    when {
        isBroken -> StateCard(stringResource(R.string.restore_broken), stringResource(R.string.restore_broken_note))
        progress != null -> StateCard(
            stringResource(R.string.restore_working, (progress * 100).roundToInt()), stringResource(R.string.restore_working_note),
        )
        !canEnlarge -> StateCard(stringResource(R.string.enlarge_too_large), stringResource(R.string.enlarge_too_large_note))
        enlarges -> StateCard(
            stringResource(R.string.enlarge_result, width * 2, height * 2), stringResource(R.string.enlarge_result_note),
        )
        edits.restoresPhoto -> StateCard(stringResource(R.string.restore_done), stringResource(R.string.restore_done_note))
        else -> StateCard(stringResource(R.string.restore_hint), stringResource(R.string.restore_hint_note))
    }
}

/** Bright places that go on above white, for screens that can show it. */
@Composable
internal fun HdrPanel(session: EditorSession) {
    val edits = session.edits
    val canSave = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
    val isOn = edits[Adjustment.HDR] == 1
    SwitchLine(
        stringResource(R.string.adjust_hdr), isOn && canSave,
        { session.apply(edits.with(Adjustment.HDR, if (it) 1 else 0)) }, enabled = canSave,
    )
    when {
        !canSave -> StateCard(stringResource(R.string.hdr_too_old), stringResource(R.string.hdr_too_old_note))
        isOn -> {
            Padded { Panel.HDR.adjustments.forEach { if (it != Adjustment.HDR) EditSlider(session, it) } }
            StateCard(stringResource(R.string.hdr_seen), stringResource(R.string.hdr_seen_note))
        }
        else -> StateCard(stringResource(R.string.hdr_hint), stringResource(R.string.hdr_hint_note))
    }
}

/** Bent lines and dark corners, as they were measured for this lens. */
@Composable
internal fun LensProfile(session: PhotoSession, state: EditorState) {
    val edits = session.edits
    LaunchedEffect(session, edits[Adjustment.LENS]) { session.findLens() }
    val lens = session.lens
    val isOn = edits[Adjustment.LENS_PROFILE] == 1
    SwitchLine(
        stringResource(R.string.adjust_lens_profile), isOn, { session.correctLens(if (it) lens else null) },
        enabled = lens != null || isOn,
    )
    Padded {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                lens?.fullName ?: stringResource(if (session.shot == null) R.string.lens_looking else R.string.lens_unknown),
                Modifier.weight(1f), size = 15.sp, color = LocalColors.current.muted,
            )
            TextKey(stringResource(R.string.lens_pick), { state.open(SheetKind.LENSES) }, Modifier.padding(start = 10.dp))
        }
        if (isOn) {
            EditSlider(session, Adjustment.LENS_DISTORTION)
            EditSlider(session, Adjustment.LENS_VIGNETTE)
        }
    }
}

/** All lenses that the app knows, to find the right one by its name. */
@Composable
internal fun LensesPage(session: PhotoSession, onClose: () -> Unit) {
    val lenses by produceState(emptyList<LensData>()) { value = session.tools.lenses?.all().orEmpty() }
    val wanted = rememberTextFieldState()
    SheetPage(stringResource(R.string.lens_pick_title)) {
        NameField(wanted, stringResource(R.string.lens_search), Modifier.padding(bottom = 12.dp))
        val words = wanted.text.toString().lowercase().split(' ').filter { it.isNotEmpty() }
        val found = remember(lenses, words) {
            lenses.asSequence().filter { lens -> lens.fullName.lowercase().let { name -> words.all { it in name } } }
                .distinctBy { it.fullName }.take(MOST_LENSES).toList()
        }
        if (found.isEmpty() && lenses.isNotEmpty()) {
            Text(stringResource(R.string.lens_none), Modifier.padding(vertical = 10.dp), color = LocalColors.current.muted)
        }
        Group {
            found.forEachIndexed { index, lens ->
                if (index > 0) Divider(start = RowSpace)
                val touch = rememberTouch()
                val pick = {
                    session.correctLens(lens)
                    onClose()
                }
                ListRow(lens.fullName, Modifier.touchable(touch, onClick = pick).pressedRow(touch)) {
                    if (lens == session.lens) Icon(R.drawable.ic_check, size = 20.dp, color = LocalColors.current.tint)
                }
            }
        }
        if (found.size == MOST_LENSES) GroupNote(stringResource(R.string.lens_more))
    }
}

private const val MOST_LENSES = 40
