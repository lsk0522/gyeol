package io.github.lsk0522.gyeol.ui

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.os.Build
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.edit.Adjustment
import io.github.lsk0522.gyeol.core.edit.SaveFormat
import io.github.lsk0522.gyeol.core.edit.SaveOptions
import io.github.lsk0522.gyeol.core.edit.Watermark
import io.github.lsk0522.gyeol.edit.EditorSession
import io.github.lsk0522.gyeol.edit.drawOn

/** What else can be chosen about a saved photo: whether it is HDR, and what is written on it. */
@Composable
internal fun SaveExtras(session: EditorSession, options: SaveOptions, enabled: Boolean, onChoose: (SaveOptions) -> Unit) {
    when (options.format) {
        SaveFormat.TIFF -> GroupNote(stringResource(R.string.save_tiff_note))
        SaveFormat.DNG -> GroupNote(stringResource(R.string.save_dng_note))
        else -> Unit
    }
    Spacer(Modifier.height(20.dp))
    if (options.format == SaveFormat.JPG && session.canBeHdr) {
        Group {
            SwitchRow(stringResource(R.string.save_hdr), options.keepsHdr, enabled = enabled) { onChoose(options.copy(keepsHdr = it)) }
        }
        GroupNote(stringResource(R.string.save_hdr_note))
        Spacer(Modifier.height(20.dp))
    }
    WatermarkChoices(options.watermark, enabled) { onChoose(options.copy(watermark = it)) }
    Spacer(Modifier.height(20.dp))
}

/** Whether there is anything to tell an HDR screen. */
private val EditorSession.canBeHdr: Boolean
    get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
        (edits[Adjustment.HDR] == 1 || photo?.bitmap?.hasGainmap() == true)

@Composable
private fun WatermarkChoices(mark: Watermark, enabled: Boolean, onChange: (Watermark) -> Unit) {
    val latest by rememberUpdatedState(mark)
    val change by rememberUpdatedState(onChange)
    Group {
        SwitchRow(stringResource(R.string.watermark), mark.isOn, enabled = enabled) { onChange(mark.copy(isOn = it)) }
        if (!mark.isOn) return@Group
        val text = rememberTextFieldState(mark.text)
        LaunchedEffect(text) {
            snapshotFlow { text.text.toString().take(Watermark.LONGEST) }.collect { if (it != latest.text) change(latest.copy(text = it)) }
        }
        Divider(start = RowSpace)
        NameField(text, stringResource(R.string.watermark_hint))
        Divider(start = RowSpace)
        ListRow(stringResource(R.string.watermark_place), Modifier.padding(vertical = 6.dp)) {
            Places(mark.place, enabled) { onChange(mark.copy(place = it)) }
        }
        Column(Modifier.padding(horizontal = RowSpace, vertical = 6.dp)) {
            ValueSlider(
                stringResource(R.string.watermark_size), mark.size, 0..100, Watermark().size, "${mark.size}",
                { change(latest.copy(size = it)) }, {},
            )
            ValueSlider(
                stringResource(R.string.watermark_strength), mark.strength, 0..100, Watermark().strength, "${mark.strength}",
                { change(latest.copy(strength = it)) }, {},
            )
        }
    }
}

/** Nine places of a photo, to choose one. */
@Composable
private fun Places(chosen: Int, enabled: Boolean, onChoose: (Int) -> Unit) {
    val colors = LocalColors.current
    val names = stringArrayResource(R.array.watermark_places)
    Column(
        Modifier.border(1.dp, colors.line, RoundedCornerShape(6.dp)).padding(4.dp).selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        for (row in 0..2) Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            for (column in 0..2) {
                val place = row * 3 + column
                val touch = rememberTouch()
                Box(
                    Modifier
                        .size(48.dp, 40.dp)
                        .selectable(place == chosen, touch.interaction, null, enabled, Role.RadioButton) { onChoose(place) }
                        .fades(touch)
                        .semantics { contentDescription = names[place] },
                    Alignment.Center,
                ) {
                    val on = place == chosen
                    Spacer(
                        Modifier.size(if (on) 26.dp else 18.dp, if (on) 12.dp else 8.dp)
                            .background(if (on) colors.tint else colors.faint, RoundedCornerShape(3.dp)),
                    )
                }
            }
        }
    }
}

/** [picture] as it will be saved, with the watermark and with or without HDR. */
internal fun SaveOptions.shownOn(picture: Bitmap, context: Context): Bitmap {
    val hasMap = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && picture.hasGainmap()
    val dropsMap = hasMap && (!keepsHdr || format != SaveFormat.JPG)
    if (!watermark.shows && !dropsMap) return picture
    val copy = picture.copy(Bitmap.Config.ARGB_8888, true) ?: return picture
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) copy.gainmap = if (dropsMap) null else picture.gainmap
    watermark.drawOn(copy, context)
    return copy
}

/** Lets the screen go brighter than white while [picture] wants that. */
@Composable
internal fun ShowsHdr(picture: Bitmap?) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
    val activity: Activity = LocalActivity.current ?: return
    val isHdr = picture?.hasGainmap() == true
    DisposableEffect(activity, isHdr) {
        val before = activity.window.colorMode
        if (isHdr) activity.window.colorMode = ActivityInfo.COLOR_MODE_HDR
        onDispose { activity.window.colorMode = before }
    }
}
