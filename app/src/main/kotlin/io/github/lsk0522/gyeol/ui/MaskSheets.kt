package io.github.lsk0522.gyeol.ui

import android.graphics.Bitmap
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.edit.BodyPart
import io.github.lsk0522.gyeol.core.edit.Mask
import io.github.lsk0522.gyeol.core.edit.Person
import io.github.lsk0522.gyeol.core.edit.Shape
import io.github.lsk0522.gyeol.core.edit.Thing
import io.github.lsk0522.gyeol.edit.EditorSession

/** Lets the user say which person is meant, and what of them. */
@Composable
internal fun PeoplePage(session: EditorSession, state: EditorState, onClose: () -> Unit) {
    val people by produceState<List<Person>?>(null, session.photo) { value = session.places.people() }
    val before = state.places.partIn(session.edits)?.shape as? Shape.Person
    var number by remember { mutableStateOf(before?.number) }
    var parts by remember { mutableStateOf(before?.parts.orEmpty()) }
    val found = people.orEmpty()
    // Someone is chosen from the start, which with one person is all there is to say.
    val chosen = number?.takeIf { it < found.size } ?: if (found.size > 1) Shape.Person.EVERYONE else 0
    SheetPage(
        stringResource(R.string.mask_choose_people),
        bar = {
            SheetBar(
                it, { TextKey(stringResource(R.string.edit_cancel), onClose) },
                {
                    TextKey(stringResource(R.string.mask_choose), {
                        state.places.put(session, Shape.Person(chosen, parts))
                        session.commit()
                        onClose()
                    }, enabled = found.isNotEmpty())
                },
            )
        },
    ) {
        if (found.isEmpty()) {
            return@SheetPage GroupNote(stringResource(if (people == null) R.string.mask_looking else R.string.mask_no_people))
        }
        Row(
            Modifier.fillMaxWidth().scrollsSideways().padding(top = 4.dp).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val places = if (found.size > 1) listOf(Shape.Person.EVERYONE) + found.indices else found.indices.toList()
            places.forEach { place ->
                val name = if (place == Shape.Person.EVERYONE) stringResource(R.string.mask_everyone)
                else stringResource(R.string.mask_person_number, place + 1)
                val picture by produceState<Bitmap?>(null, found, place) {
                    value = if (place == Shape.Person.EVERYONE) session.places.picture(Mask(Shape.Person(place)), AreaColor.toArgb())?.bitmap
                    else session.places.picture(found[place])
                }
                LookFrame(name, place == chosen, { number = place }) { Thumb(picture, Modifier.fillMaxSize()) }
            }
        }
        GroupTitle(stringResource(R.string.mask_body_parts))
        Group {
            CheckRow(stringResource(R.string.mask_whole_person), parts.isEmpty()) { parts = emptySet() }
            BodyPart.entries.forEach { part ->
                Divider(start = RowSpace)
                CheckRow(stringResource(part.label), part in parts) { parts = if (it) parts + part else parts - part }
            }
        }
    }
}

@Composable
private fun CheckRow(title: String, on: Boolean, onChange: (Boolean) -> Unit) {
    val touch = rememberTouch()
    ListRow(title, Modifier.toggleable(on, touch.interaction, null, role = Role.Checkbox, onValueChange = onChange).pressedRow(touch)) {
        CheckMark(on)
    }
}

/** What there is of a landscape in the photo. */
@Composable
internal fun LandscapePage(session: EditorSession, state: EditorState, onClose: () -> Unit) = SheetPage(
    stringResource(R.string.mask_choose_landscape),
    bar = { SheetBar(it, { TextKey(stringResource(R.string.edit_cancel), onClose) }) },
) {
    val found by produceState<List<Thing>?>(null, session.photo) { value = session.places.things() }
    val things = found.orEmpty()
    if (things.isEmpty()) {
        return@SheetPage GroupNote(stringResource(if (found == null) R.string.mask_looking else R.string.mask_no_landscape))
    }
    val before = (state.places.partIn(session.edits)?.shape as? Shape.Found)?.thing
    Group(Modifier.padding(top = 4.dp)) {
        things.forEachIndexed { index, thing ->
            if (index > 0) Divider(start = RowSpace)
            CheckRow(stringResource(thing.label), thing == before) {
                state.places.put(session, Shape.Found(thing))
                session.commit()
                onClose()
            }
        }
    }
}

/** What can be done with a whole mask. */
@Composable
internal fun MaskPage(session: EditorSession, state: EditorState, onClose: () -> Unit) {
    val places = state.places
    val mask = rememberLast(places.maskIn(session.edits)) ?: return
    SheetPage(mask.shownName(), { SheetBar(it, end = { TextKey(stringResource(R.string.edit_done), onClose) }) }) {
        @Composable
        fun Action(name: Int, @DrawableRes icon: Int, isLast: Boolean = false, action: () -> Unit) {
            val touch = rememberTouch()
            ListRow(stringResource(name), Modifier.touchable(touch, onClick = action).pressedRow(touch), icon)
            if (!isLast) Divider()
        }

        fun change(next: (List<Mask>, Int) -> List<Mask>) {
            onClose()
            session.apply(session.edits.withMasks(next(session.edits.masks, places.placeOf(session.edits))))
        }

        fun duplicate(copy: Mask) {
            if (session.edits.masks.size >= Mask.LIMIT) return
            val place = places.placeOf(session.edits)
            change { all, _ -> all.take(place + 1) + copy + all.drop(place + 1) }
            places.select(place + 1)
        }
        Group(Modifier.padding(top = 4.dp)) {
            Action(R.string.edit_rename, R.drawable.ic_pencil_simple) { state.open(SheetKind.NAME_MASK) }
            if (session.edits.masks.size < Mask.LIMIT) {
                Action(R.string.mask_duplicate, R.drawable.ic_copy) { duplicate(mask) }
                Action(R.string.mask_duplicate_inverted, R.drawable.ic_selection_inverse) {
                    // The opposite is for something else to be done to it.
                    duplicate(mask.area.copy(inverted = !mask.inverted))
                }
            }
            Action(if (mask.isOn) R.string.mask_turn_off else R.string.mask_turn_on, if (mask.isOn) R.drawable.ic_eye_slash else R.drawable.ic_eye) {
                change { all, place -> all.mapIndexed { index, one -> if (index == place) one.copy(isOn = !one.isOn) else one } }
            }
            Action(R.string.edit_delete, R.drawable.ic_trash, isLast = true) {
                change { all, place -> all.filterIndexed { index, _ -> index != place } }
                places.select(0)
            }
        }
        if (session.edits.masks.size >= Mask.LIMIT) GroupNote(stringResource(R.string.mask_full, Mask.LIMIT))
    }
}

@Composable
internal fun NameMaskPage(session: EditorSession, state: EditorState, onClose: () -> Unit) {
    val mask = rememberLast(state.places.maskIn(session.edits)) ?: return
    NamePage(mask.name, mask.copy(name = "").shownName(), onClose) { name ->
        session.apply(session.edits.with(state.places.placeOf(session.edits)) { it.copy(name = name) })
        onClose()
    }
}

/** Asks to turn the AI on, for something that cannot be done without. */
@Composable
internal fun AskAiPage(state: EditorState, onClose: () -> Unit) {
    val ai = LocalAi.current
    AskPage(
        stringResource(R.string.ai_ask_title), stringResource(R.string.ai_ask_note), stringResource(R.string.ai_ask_yes),
        {
            val action = state.asked
            onClose()
            ai.turnOn()
            action?.invoke()
        },
        onClose,
    )
}
