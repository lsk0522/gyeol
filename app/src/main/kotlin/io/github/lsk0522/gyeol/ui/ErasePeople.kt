package io.github.lsk0522.gyeol.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.edit.Adjustment
import io.github.lsk0522.gyeol.edit.EditorSession

/** Paints over the spots that dust on the sensor leaves in the sky. */
@Composable
internal fun DustPanel(session: EditorSession, state: EditorState) {
    val strength = session.history.settled[Adjustment.DUST]
    val count by produceState<Int?>(null, session.photo, strength) {
        value = null
        if (strength > 0) value = session.places.countDust()
    }
    Padded { EditSlider(session, Adjustment.DUST) }
    SwitchLine(stringResource(R.string.dust_show), state.places.showsDust, { state.places.showsDust = it })
    val found = count
    when {
        strength == 0 -> StateCard(stringResource(R.string.dust_hint), stringResource(R.string.dust_hint_note))
        found == null -> StateCard(stringResource(R.string.erase_working))
        found == 0 -> StateCard(stringResource(R.string.dust_none), stringResource(R.string.dust_none_note))
        else -> StateCard(pluralStringResource(R.plurals.dust_spots, found, found), stringResource(R.string.dust_spots_note))
    }
}

/** Takes people out of the photo who only happened to be there. */
@Composable
internal fun PeoplePanel(session: EditorSession, state: EditorState) {
    val places = session.places
    val everyone = places.everyone
    val gone = places.gone()
    val left = everyone.orEmpty().indices.filter { it !in gone }
    if (left.isNotEmpty()) {
        Row(
            Modifier.fillMaxWidth().scrollsSideways().padding(horizontal = SideSpace, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            left.forEach { number ->
                val picture by produceState<Bitmap?>(null, everyone, number) { value = places.picture(everyone!![number]) }
                LookFrame(stringResource(R.string.mask_person_number, number + 1), number in places.leaving, {
                    places.leaving = if (number in places.leaving) places.leaving - number else places.leaving + number
                }) { Thumb(picture, Modifier.fillMaxSize()) }
            }
        }
    }
    when {
        places.isBusy && everyone == null -> StateCard(stringResource(R.string.mask_looking))
        everyone == null -> StateCard(stringResource(R.string.people_hint), stringResource(R.string.people_hint_note))
        everyone.isEmpty() -> StateCard(stringResource(R.string.mask_no_people), stringResource(R.string.people_none_note))
        left.isNotEmpty() -> StateCard(stringResource(R.string.people_choose), stringResource(R.string.people_choose_note))
        else -> StateCard(stringResource(R.string.people_all_gone))
    }
}

@Composable
internal fun PeopleKeys(session: EditorSession, state: EditorState) {
    val ai = LocalAi.current
    val places = session.places
    KeyRow {
        TextKey(
            stringResource(R.string.people_find), { state.withAi(ai) { places.findBystanders() } },
            icon = R.drawable.ic_magic_wand, enabled = !places.isBusy,
        )
        TextKey(
            stringResource(R.string.erase_go), { state.withAi(ai) { places.eraseLeaving() } },
            icon = R.drawable.ic_eraser, enabled = places.leaving.isNotEmpty() && !places.isBusy,
        )
    }
}
