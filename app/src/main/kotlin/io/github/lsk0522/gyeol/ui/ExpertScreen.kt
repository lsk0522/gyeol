package io.github.lsk0522.gyeol.ui

import android.graphics.Bitmap
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.edit.Crop
import io.github.lsk0522.gyeol.core.edit.Edits
import io.github.lsk0522.gyeol.edit.Draft
import io.github.lsk0522.gyeol.edit.DraftStore
import java.text.SimpleDateFormat
import java.util.Date

/** Where editing starts: with a new photo, or with one that is not finished. */
@Composable
fun ExpertScreen(drafts: DraftStore, onEdit: (Edited) -> Unit) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onEdit(Edited(uri))
    }
    val all by drafts.drafts.collectAsStateWithLifecycle()
    val unfinished = all.orEmpty().filter { !it.isSaved }
    Screen(stringResource(R.string.tab_expert)) {
        Group {
            FeatureRow(
                R.drawable.ic_image, stringResource(R.string.expert_pick), stringResource(R.string.expert_pick_detail),
            ) { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
        }
        if (unfinished.isNotEmpty()) {
            GroupTitle(stringResource(R.string.expert_continue))
            Group {
                unfinished.forEachIndexed { index, draft ->
                    if (index > 0) Divider(start = RowSpace)
                    DraftRow(draft, drafts) { onEdit(Edited(draft.uri, draft.takenAt)) }
                }
            }
            GroupNote(stringResource(R.string.expert_continue_note))
        }
        GroupTitle(stringResource(R.string.coming_soon))
        Group {
            ListRow(stringResource(R.string.expert_video), enabled = false)
            Divider(start = RowSpace)
            ListRow(stringResource(R.string.expert_presets), enabled = false)
        }
    }
}

@Composable
private fun DraftRow(draft: Draft, drafts: DraftStore, onClick: () -> Unit) {
    val colors = LocalColors.current
    val touch = rememberTouch()
    val made by drafts.picturesMade.collectAsStateWithLifecycle()
    val picture by produceState<Bitmap?>(null, draft, made) { value = drafts.picture(draft.uri) }
    Row(
        Modifier
            .fillMaxWidth()
            .touchable(touch, onClick = onClick)
            .pressedRow(touch)
            .heightIn(min = 72.dp)
            .padding(horizontal = RowSpace, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(52.dp).clip(RoundedCornerShape(6.dp)).background(colors.field)) {
            picture?.let {
                Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(whenEdited(draft.editedAt), maxLines = 1)
            Text(summary(draft.edits), size = 14.sp, color = colors.muted, maxLines = 1)
        }
        LinkArrow()
    }
}

/** Such as "오늘 오전 9:41", or only the day when it was longer ago. */
@Composable
private fun whenEdited(millis: Long): String {
    val today = epochDay(System.currentTimeMillis())
    val day = epochDay(millis)
    val name = dayName(day, today)
    if (day < today - 1) return name
    val locale = LocalConfiguration.current.language
    val hours = if (DateFormat.is24HourFormat(LocalContext.current)) "Hm" else "hm"
    val time = SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, hours), locale).format(Date(millis))
    return "$name $time"
}

/** The names of what was changed. */
@Composable
private fun summary(edits: Edits): String {
    val names = buildList {
        edits.changed.forEach { add(stringResource(it.label)) }
        if (!edits.curves.isStraight) add(stringResource(R.string.panel_curve))
        if (edits.crop != Crop()) add(stringResource(R.string.tool_crop))
    }
    return names.joinToString()
}
