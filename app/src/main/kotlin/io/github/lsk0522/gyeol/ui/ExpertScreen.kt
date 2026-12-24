package io.github.lsk0522.gyeol.ui

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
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
import androidx.compose.ui.res.pluralStringResource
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
import io.github.lsk0522.gyeol.video.VideoDraft
import io.github.lsk0522.gyeol.video.VideoDrafts
import io.github.lsk0522.gyeol.library.uri
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first

/** The expert tab with the page of presets behind it. */
@Composable
internal fun ExpertPages(
    tools: EditorTools, videos: VideoDrafts, library: LibraryStore, onEdit: (Edited) -> Unit, onEditVideo: (EditedVideo) -> Unit,
) = WithPresets(tools, library, R.string.tab_expert) { onPresets ->
    ExpertScreen(tools.drafts, videos, onEdit, onEditVideo, onPresets)
}

/** A page of a tab that leads to the user's presets, called [name]. */
@Composable
internal fun WithPresets(tools: EditorTools, library: LibraryStore, @StringRes name: Int, page: @Composable (onPresets: () -> Unit) -> Unit) {
    var showsPresets by rememberSaveable { mutableStateOf(false) }
    AnimatedContent(
        showsPresets,
        transitionSpec = {
            val side = if (targetState) 1 else -1
            slideInHorizontally(tween(220)) { side * it / 8 } + fadeIn(tween(180)) togetherWith
                slideOutHorizontally(tween(220)) { -side * it / 8 } + fadeOut(tween(140))
        },
        label = "presets",
    ) { presets ->
        if (presets) {
            PresetsScreen(tools, { tools.newestPhoto(library) }, name) { showsPresets = false }
        } else {
            page { showsPresets = true }
        }
    }
}

/** The photo that was edited last, or else the last one that was taken. */
private suspend fun EditorTools.newestPhoto(library: LibraryStore): Uri? =
    drafts.drafts.filterNotNull().first().firstOrNull()?.uri
        ?: library.library(MediaKind.PHOTO).filterNotNull().first().items.firstOrNull()?.uri

/** Where editing starts: with a new photo or video, or with one that is not finished. */
@Composable
private fun ExpertScreen(
    drafts: DraftStore, videos: VideoDrafts, onEdit: (Edited) -> Unit, onEditVideo: (EditedVideo) -> Unit, onPresets: () -> Unit,
) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onEdit(Edited(uri))
    }
    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onEditVideo(EditedVideo(uri))
    }
    val unfinished = allDrafts(drafts, videos).orEmpty().filter { !it.isSaved }
    Screen(stringResource(R.string.tab_expert)) {
        Group {
            FeatureRow(
                R.drawable.ic_image, stringResource(R.string.expert_pick), stringResource(R.string.expert_pick_detail),
            ) { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
            Divider(start = 78.dp)
            FeatureRow(
                R.drawable.ic_film_strip, stringResource(R.string.video_pick), stringResource(R.string.video_pick_detail),
            ) { videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) }
        }
        if (unfinished.isNotEmpty()) {
            GroupTitle(stringResource(R.string.expert_continue))
            Drafts(unfinished, drafts, videos, onEdit, onEditVideo)
            GroupNote(stringResource(R.string.expert_continue_note))
        }
        Group(Modifier.padding(top = 20.dp)) { LinkRow(stringResource(R.string.panel_presets), onClick = onPresets) }
    }
}
