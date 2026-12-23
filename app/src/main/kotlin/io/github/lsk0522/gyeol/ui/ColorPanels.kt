package io.github.lsk0522.gyeol.ui

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.edit.Adjustment
import io.github.lsk0522.gyeol.core.edit.GradedZone
import io.github.lsk0522.gyeol.core.edit.HueBand
import io.github.lsk0522.gyeol.core.edit.LookChoice
import io.github.lsk0522.gyeol.core.edit.PickedColor
import io.github.lsk0522.gyeol.core.edit.Profile
import io.github.lsk0522.gyeol.edit.EditTarget
import io.github.lsk0522.gyeol.edit.EditorSession
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The eight colours, and what becomes of the chosen one. */
@Composable
internal fun MixPanel(session: EditTarget, state: EditorState) = Padded {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 2.dp).selectableGroup(), horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        HueBand.entries.forEach { band ->
            Swatch(band.color, stringResource(band.label), band == state.band) { state.band = band }
        }
    }
    MixValue.entries.forEach { EditSlider(session, it.of(state.band)) }
}

/** Lets the finger on the photo choose the colour and change it. */
@Composable
internal fun RubRow(state: EditorState) = Column {
    val fits = !hasLargeText()
    val values = @Composable {
        Segments(MixValue.entries, state.rubbed, { stringResource(it.label) }, isSmall = true) { state.rubbed = it }
    }
    if (state.rubs && !fits) Box(Modifier.padding(start = SideSpace)) { BarTextScale(values) }
    SwitchLine(stringResource(R.string.mix_rub), state.rubs, { state.rubs = it }, icon = R.drawable.ic_hand_tap) {
        if (state.rubs && fits) values()
    }
}

@Composable
internal fun Swatch(color: Color, name: String, on: Boolean, onClick: () -> Unit) {
    val touch = rememberTouch()
    val tint = LocalColors.current.tint
    Box(
        Modifier
            .selectable(on, touch.interaction, null, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = name }
            .fades(touch)
            .shrinks(touch, by = 3.dp)
            .size(40.dp, 44.dp),
        contentAlignment = Alignment.Center,
    ) {
        Spacer(
            Modifier
                .size(38.dp)
                .then(if (on) Modifier.border(2.dp, tint, CircleShape) else Modifier)
                .drawBehind { drawCircle(color, 14.dp.toPx()) },
        )
    }
}

/** Colours taken from the photo, and what becomes of everything that looks like the chosen one. */
@Composable
internal fun PickPanel(session: EditorSession, state: EditorState) = Padded {
    val all = session.edits.pickedColors
    val place = state.pickedColor.coerceIn(0, maxOf(0, all.lastIndex))
    val picked = all.getOrNull(place)
    val isPicking = state.picks == Picks.COLOR
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).scrollsSideways().selectableGroup(), verticalAlignment = Alignment.CenterVertically) {
            all.forEachIndexed { index, color ->
                Swatch(
                    Color(0xFF000000 or color.color.toLong()), stringResource(R.string.pick_picked, index + 1),
                    index == place && !isPicking,
                ) {
                    state.pickedColor = index
                    state.picks = null
                }
            }
            if (all.size < PickedColor.LIMIT) {
                BareKey({ state.picks = if (isPicking) null else Picks.COLOR }) {
                    val tint = LocalColors.current.tint
                    Icon(
                        R.drawable.ic_eyedropper,
                        if (isPicking) Modifier.border(2.dp, tint, CircleShape).padding(6.dp) else Modifier,
                        size = if (isPicking) 38.dp else 26.dp,
                        color = tint, description = stringResource(R.string.pick_color),
                    )
                }
            }
        }
        if (picked != null) {
            TextKey(stringResource(R.string.pick_remove), { session.apply(session.edits.with(all - picked)) })
        }
    }
    if (picked == null) {
        Text(
            stringResource(if (isPicking) R.string.pick_hint else R.string.pick_empty),
            Modifier.padding(vertical = 10.dp), size = 15.sp, color = LocalColors.current.muted,
        )
        return@Padded
    }

    @Composable
    fun Slide(name: Int, value: Int, range: IntRange, default: Int, change: (Int) -> PickedColor) = ValueSlider(
        stringResource(name), value, range, default, if (range.first < 0 && value > 0) "+$value" else "$value",
        { to -> session.change(session.edits.with(all.mapIndexed { index, color -> if (index == place) change(to) else color })) },
        session::commit,
    )
    Slide(R.string.adjust_hue, picked.hue, Both, 0) { picked.copy(hue = it) }
    Slide(R.string.adjust_saturation, picked.saturation, Both, 0) { picked.copy(saturation = it) }
    Slide(R.string.adjust_brightness, picked.brightness, Both, 0) { picked.copy(brightness = it) }
    Slide(R.string.pick_range, picked.range, 0..100, 50) { picked.copy(range = it) }
    Slide(R.string.pick_spread, picked.spread, Both, 0) { picked.copy(spread = it) }
}

private val Both = -100..100

/** Wheels that tint dark, middle and bright places, or everything. */
@Composable
internal fun GradePanel(session: EditTarget, state: EditorState) = Padded {
    val isWhole = state.zone == GradedZone.ALL
    BarTextScale {
        Segments(
            listOf(false, true), isWhole, { stringResource(if (it) R.string.zone_all else R.string.grade_zones) },
        ) { state.zone = if (it) GradedZone.ALL else GradedZone.SHADOWS }
    }
    val zones = if (isWhole) listOf(GradedZone.ALL) else GradedZone.entries - GradedZone.ALL
    Row(
        Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 4.dp),
        horizontalArrangement = if (isWhole) Arrangement.Center else Arrangement.spacedBy(12.dp),
    ) {
        zones.forEach { zone ->
            ColorWheel(
                stringResource(zone.label), session.edits[zone.hue], session.edits[zone.strength],
                on = zone == state.zone && !isWhole,
                if (isWhole) Modifier.size(132.dp) else Modifier.weight(1f),
                onSelect = { state.zone = zone },
                onDone = session::commit,
            ) { hue, strength -> session.change(session.edits.with(zone.hue to hue, zone.strength to strength)) }
        }
    }
    EditSlider(session, state.zone.brightness)
    if (!isWhole) {
        EditSlider(session, Adjustment.GRADE_BLENDING)
        EditSlider(session, Adjustment.GRADE_BALANCE)
    }
}

/** Black and white, with how bright each colour turns out in it. */
@Composable
internal fun MonoPanel(session: EditorSession) = Padded {
    val isOn = session.edits[Adjustment.MONO] == 1
    BarTextScale {
        Segments(
            listOf(false, true), isOn, { stringResource(if (it) R.string.panel_mono else R.string.mono_color) },
        ) { on -> session.apply(session.edits.with(Adjustment.MONO, if (on) 1 else 0)) }
    }
    if (isOn) HueBand.entries.forEach { EditSlider(session, it.mono) }
}

/** What the colours start from: one of the app's own looks, or a file that was opened. */
@Composable
internal fun ProfilePanel(session: EditorSession, state: EditorState) {
    val chosen = session.edits.profile
    val plain = session.history.settled
    val files = LocalColorFiles.current
    val scope = rememberCoroutineScope()
    val resolver = LocalContext.current.contentResolver
    var hasFailed by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val file = resolver.readText(uri)?.let { session.tools.colorFiles.open(resolver.nameOf(uri), it) }
            hasFailed = file == null
            if (file != null) session.apply(session.edits.withProfile(LookChoice(file.id)))
        }
    }

    @Composable
    fun Choice(name: String, id: String?) {
        val choice = id?.let { LookChoice(it) }
        Look(session, name, plain.withProfile(choice), chosen?.id == id) {
            if (chosen?.id != id) session.apply(session.edits.withProfile(choice))
        }
    }
    LookStrip {
        item { Choice(stringResource(R.string.profile_none), null) }
        items(Profile.entries) { Choice(stringResource(it.label), it.id) }
        items(files, key = { it.id }) { Choice(it.name, it.id) }
    }
    Padded {
        // Colour files have no type of their own that every phone knows.
        TextKey(
            stringResource(R.string.lut_open), { picker.launch(arrayOf("*/*")) }, icon = R.drawable.ic_file_arrow_down,
        )
        if (hasFailed) {
            Text(
                stringResource(R.string.lut_failed), Modifier.padding(bottom = 8.dp),
                size = 15.sp, color = LocalColors.current.muted,
            )
        }
    }
    if (chosen != null) Strength(chosen, session::commit) { session.change(session.edits.withProfile(it)) }
    Padded {
        if (files.any { it.id == chosen?.id }) {
            TextKey(stringResource(R.string.lut_remove), { state.open(SheetKind.DELETE_FILE) })
        }
        PanelTitle(stringResource(R.string.primaries))
        Panel.PROFILE.adjustments.forEach { EditSlider(session, it) }
    }
}

/** A name for some of the sliders in a panel. */
@Composable
internal fun PanelTitle(text: String) = Text(
    text, Modifier.heightIn(min = 26.dp).padding(top = 6.dp).semantics { heading() },
    size = 14.sp, color = LocalColors.current.muted,
)

/** The largest colour files are a few million letters long. Anything far beyond that is something else. */
private const val MOST_LETTERS = 24_000_000

/** Null when the file cannot be read or is much too long. */
internal suspend fun ContentResolver.readText(uri: Uri): String? = withContext(Dispatchers.IO) {
    try {
        openInputStream(uri)?.bufferedReader()?.use { reader ->
            val text = StringBuilder()
            val part = CharArray(64 * 1024)
            while (text.length <= MOST_LETTERS) {
                val count = reader.read(part)
                if (count < 0) return@use text.toString()
                text.append(part, 0, count)
            }
            null
        }
    } catch (e: IOException) {
        Log.w("Gyeol", "Could not read a file", e)
        null
    } catch (e: SecurityException) {
        Log.w("Gyeol", "Not allowed to read a file", e)
        null
    }
}

/** The name of a picked file without its ending. */
private suspend fun ContentResolver.nameOf(uri: Uri): String = withContext(Dispatchers.IO) {
    val name = query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) it.getString(0) else null
    }
    (name ?: uri.lastPathSegment.orEmpty()).substringBeforeLast('.').ifBlank { "LUT" }
}
