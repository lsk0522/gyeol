package io.github.lsk0522.gyeol.ui

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.MediaKind
import io.github.lsk0522.gyeol.edit.Draft
import io.github.lsk0522.gyeol.edit.DraftStore
import io.github.lsk0522.gyeol.edit.EditorTools
import io.github.lsk0522.gyeol.library.LibraryStore
import io.github.lsk0522.gyeol.library.uri
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first

/** The expert tab with the page of presets behind it. */
@Composable
internal fun ExpertPages(tools: EditorTools, library: LibraryStore, onEdit: (Edited) -> Unit) {
    var showsPresets by rememberSaveable { mutableStateOf(false) }
    AnimatedContent(
        showsPresets,
        transitionSpec = {
            val side = if (targetState) 1 else -1
            slideInHorizontally(tween(220)) { side * it / 8 } + fadeIn(tween(180)) togetherWith
                slideOutHorizontally(tween(220)) { -side * it / 8 } + fadeOut(tween(140))
        },
        label = "expert",
    ) { presets ->
        if (presets) {
            PresetsScreen(tools, { tools.newestPhoto(library) }) { showsPresets = false }
        } else {
            ExpertScreen(tools.drafts, onEdit) { showsPresets = true }
        }
    }
}

/** The photo that was edited last, or else the last one that was taken. */
private suspend fun EditorTools.newestPhoto(library: LibraryStore): Uri? =
    drafts.drafts.filterNotNull().first().firstOrNull()?.uri
        ?: library.library(MediaKind.PHOTO).filterNotNull().first().items.firstOrNull()?.uri

/** Where editing starts: with a new photo, or with one that is not finished. */
@Composable
private fun ExpertScreen(drafts: DraftStore, onEdit: (Edited) -> Unit, onPresets: () -> Unit) {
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
        Group(Modifier.padding(top = 20.dp)) { LinkRow(stringResource(R.string.panel_presets), onClick = onPresets) }
        GroupTitle(stringResource(R.string.coming_soon))
        Group {
            ListRow(stringResource(R.string.expert_video), enabled = false)
        }
    }
}

/** A photo with edits in a [Group]: how it looks now, when that was and what was changed. */
@Composable
internal fun DraftRow(draft: Draft, drafts: DraftStore, onClick: () -> Unit) {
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
        Thumb(picture, Modifier.size(52.dp).clip(RoundedCornerShape(6.dp)))
        Column(Modifier.weight(1f)) {
            Text(whenEdited(draft.editedAt), maxLines = 1)
            Text(changedNames(draft.edits), size = 14.sp, color = colors.muted, maxLines = 1)
        }
        LinkArrow()
    }
}
