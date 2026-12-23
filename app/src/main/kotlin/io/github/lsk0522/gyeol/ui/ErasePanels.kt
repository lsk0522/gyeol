package io.github.lsk0522.gyeol.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.edit.Adjustment
import io.github.lsk0522.gyeol.core.edit.Repair
import io.github.lsk0522.gyeol.edit.EditorSession

/** The chosen repair, while it is still among the edits. */
private fun EditorState.repairIn(session: EditorSession): Repair? =
    places.repair?.takeIf { it in session.edits.repairs && it in panel }

private fun EditorState.remove(repair: Repair, session: EditorSession) {
    places.repair = null
    session.apply(session.edits.withRepairs(session.edits.repairs - repair))
}

/** Which of the places that were erased is chosen, with the way back. */
@Composable
private fun RepairCard(session: EditorSession, state: EditorState, repair: Repair) {
    val number = session.edits.repairs.filter { it in state.panel }.indexOf(repair) + 1
    Column(Modifier.fillMaxWidth().padding(horizontal = SideSpace, vertical = 8.dp)) {
        Text(repair.shownName(number), weight = FontWeight.SemiBold)
        Text(stringResource(R.string.erase_dot_hint), size = 14.5.sp, color = LocalColors.current.muted)
        TextKey(stringResource(R.string.erase_put_back), { state.remove(repair, session) }, icon = R.drawable.ic_arrow_u_up_left)
    }
}

/** Takes away what is painted or touched. */
@Composable
internal fun ObjectPanel(session: EditorSession, state: EditorState) {
    val places = state.places
    val ai = LocalAi.current
    Padded {
        BarTextScale {
            Segments(
                listOf(false, true), places.erasesTouched, { stringResource(if (it) R.string.erase_touch else R.string.erase_paint) },
            ) { touches ->
                if (touches) state.withAi(ai) { places.erasesTouched = true } else places.erasesTouched = false
            }
        }
        if (!places.erasesTouched) PlainSlider(R.string.erase_size, places.eraseSize, 1..100, 30) { places.eraseSize = it }
    }
    state.repairIn(session)?.let { RepairCard(session, state, it) }
}

@Composable
internal fun ObjectKeys(session: EditorSession, state: EditorState) {
    val ai = LocalAi.current
    val hasMarks = session.places.hasMarks
    KeyRow {
        TextKey(
            stringResource(R.string.erase_cancel_paint), session.places::forgetMarks,
            icon = R.drawable.ic_arrow_u_up_left, enabled = hasMarks,
        )
        TextKey(
            stringResource(R.string.erase_go),
            { state.withAi(ai) { state.places.repair = session.places.erase() } },
            icon = R.drawable.ic_eraser, enabled = hasMarks,
        )
    }
}

@Composable
internal fun KeyRow(content: @Composable () -> Unit) = BarTextScale {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = SideSpace).scrollsSideways(),
        horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically,
    ) { content() }
}

/** Covers a place with another one. The sliders are about the chosen place, and the next ones. */
@Composable
internal fun PatchPanel(session: EditorSession, state: EditorState) = Padded {
    val places = state.places
    val chosen = state.repairIn(session) as? Repair.Patch
    fun change(next: (Repair.Patch) -> Repair.Patch) {
        val now = state.repairIn(session) as? Repair.Patch ?: return
        val new = next(now)
        session.change(session.edits.withRepairs(session.edits.repairs.map { if (it == now) new else it }))
        places.repair = new
    }
    PlainSlider(R.string.erase_size, chosen?.let { brushSize(it.stroke.radius) } ?: places.patchSize, 1..100, 18, session::commit) { to ->
        places.patchSize = to
        change { it.copy(stroke = it.stroke.copy(radius = brushRadius(to))) }
    }
    PlainSlider(R.string.erase_feather, chosen?.stroke?.feather ?: places.patchFeather, 0..100, 50, session::commit) { to ->
        places.patchFeather = to
        change { it.copy(stroke = it.stroke.copy(feather = to)) }
    }
    PlainSlider(R.string.erase_opacity, chosen?.opacity ?: places.patchOpacity, 1..100, 100, session::commit) { to ->
        places.patchOpacity = to
        change { it.copy(opacity = to) }
    }
}

@Composable
internal fun PatchKeys(session: EditorSession, state: EditorState) {
    val chosen = state.repairIn(session) as? Repair.Patch
    KeyRow {
        TextKey(
            stringResource(R.string.erase_other_place),
            { if (chosen != null) session.places.coverFromElsewhere(chosen) { state.places.repair = it } },
            icon = R.drawable.ic_arrows_clockwise, enabled = chosen != null && !session.places.isBusy,
        )
        TextKey(
            stringResource(R.string.erase_remove), { if (chosen != null) state.remove(chosen, session) },
            icon = R.drawable.ic_trash, enabled = chosen != null,
        )
    }
}

/** A slider that asks for the AI before it leaves its start. */
@Composable
internal fun AiSlider(session: EditorSession, state: EditorState, adjustment: Adjustment, onStart: () -> Unit = {}) {
    val ai = LocalAi.current
    val explain = LocalExplain.current
    AdjustSlider(
        stringResource(adjustment.label), adjustment, session.edits[adjustment],
        { to ->
            if (session.edits[adjustment] > 0 || ai.isOn) {
                if (session.edits[adjustment] == 0 && to > 0) onStart()
                session.change(session.edits.with(adjustment, to))
            } else if (state.sheet == null) {
                state.withAi(ai) {
                    onStart()
                    session.apply(session.edits.with(adjustment, FIRST_VALUE))
                }
            }
        },
        session::commit, onExplain = { explain(adjustment) },
    )
}

/** What a slider is set to when the AI had to be turned on for it. */
private const val FIRST_VALUE = 50

/** Clears up faces without changing their shape. */
@Composable
internal fun BlemishPanel(session: EditorSession, state: EditorState) = Padded {
    Panel.BLEMISH.adjustments.forEach { AiSlider(session, state, it) }
}

/** What was found on the faces. */
@Composable
internal fun SpotCount(session: EditorSession) {
    val strength = session.history.settled[Adjustment.BLEMISHES]
    val count by produceState<Pair<Int, Int>?>(null, session.photo, strength) {
        value = if (strength == 0) null else session.places.countSpots()
    }
    val line = LocalColors.current.line
    Column(
        Modifier.fillMaxWidth().padding(horizontal = SideSpace)
            .drawBehind { drawRect(line, Offset.Zero, Size(size.width, hairline())) }
            .heightIn(min = 52.dp).padding(vertical = 7.dp),
    ) {
        val (faces, spots) = count ?: (null to 0)
        if (faces != null && faces > 0) {
            Text(
                "${pluralStringResource(R.plurals.blemish_faces, faces, faces)}, ${pluralStringResource(R.plurals.blemish_spots, spots, spots)}",
                size = 15.5.sp, weight = FontWeight.SemiBold,
            )
        }
        val hint = if (faces == 0) R.string.blemish_no_face else R.string.blemish_hint
        Text(stringResource(hint), size = 14.sp, color = LocalColors.current.muted)
    }
}

/** Darkens eyes that a flash made shine red. */
@Composable
internal fun RedEyePanel(session: EditorSession, state: EditorState) = Padded {
    val ai = LocalAi.current
    val places = state.places
    val chosen = state.repairIn(session)
    BarTextScale {
        Row(Modifier.fillMaxWidth().scrollsSideways(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            TextKey(
                stringResource(R.string.red_eye_find),
                {
                    state.withAi(ai) {
                        places.foundNoEyes = false
                        session.places.findRedEyes { places.foundNoEyes = true }
                    }
                },
                icon = R.drawable.ic_magic_wand, enabled = !session.places.isBusy,
            )
            if (chosen != null) {
                TextKey(stringResource(R.string.erase_remove), { state.remove(chosen, session) }, icon = R.drawable.ic_trash)
            }
        }
    }
    Panel.RED_EYE.adjustments.forEach { EditSlider(session, it) }
    if (places.foundNoEyes) {
        Text(stringResource(R.string.red_eye_none), Modifier.padding(vertical = 8.dp), size = 15.sp, color = LocalColors.current.muted)
    }
}
