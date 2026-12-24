package io.github.lsk0522.gyeol.ui

import android.graphics.Bitmap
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
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.edit.Draft
import io.github.lsk0522.gyeol.edit.DraftStore
import io.github.lsk0522.gyeol.video.VideoDraft
import io.github.lsk0522.gyeol.video.VideoDrafts

/**
 * Every photo and video with edits, so a saved one can be opened again and changed further.
 *
 * @param onBack null when this is a tab of its own
 */
@Composable
internal fun RecentScreen(
    drafts: DraftStore, videos: VideoDrafts, onBack: (() -> Unit)?, onEdit: (Edited) -> Unit, onEditVideo: (EditedVideo) -> Unit,
) {
    val all = allDrafts(drafts, videos)
    val (saved, unfinished) = all.orEmpty().partition { it.isSaved }
    Screen(stringResource(R.string.tab_recent), onBack, R.string.tab_menu, hasLargeTitle = true) {
        if (unfinished.isNotEmpty()) {
            GroupTitle(stringResource(R.string.expert_continue), first = true)
            Drafts(unfinished, drafts, videos, onEdit, onEditVideo)
        }
        if (saved.isNotEmpty()) {
            GroupTitle(stringResource(R.string.recent_saved), first = unfinished.isEmpty())
            Drafts(saved, drafts, videos, onEdit, onEditVideo)
            GroupNote(stringResource(R.string.recent_saved_note))
        }
        if (all?.isEmpty() == true) {
            Column(
                Modifier.fillMaxWidth().padding(vertical = 120.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val muted = LocalColors.current.muted
                Icon(R.drawable.ic_clock_counter_clockwise, size = 48.dp, color = muted)
                Text(stringResource(R.string.recent_empty), weight = FontWeight.SemiBold, align = TextAlign.Center)
                Text(stringResource(R.string.recent_empty_detail), size = 15.sp, color = muted, align = TextAlign.Center)
            }
        }
    }
}

/** A photo or a video with edits. */
internal sealed interface Work {
    val editedAt: Long
    val isSaved: Boolean

    data class Photo(val draft: Draft) : Work {
        override val editedAt get() = draft.editedAt
        override val isSaved get() = draft.isSaved
    }

    data class Video(val draft: VideoDraft) : Work {
        override val editedAt get() = draft.editedAt
        override val isSaved get() = draft.isSaved
    }
}

/** Photos and videos together, newest first. Null until both have been read. */
@Composable
internal fun allDrafts(drafts: DraftStore, videos: VideoDrafts): List<Work>? {
    val photos by drafts.drafts.collectAsStateWithLifecycle()
    val films by videos.drafts.collectAsStateWithLifecycle()
    return (photos ?: return null).map(Work::Photo).plus<Work>((films ?: return null).map(Work::Video)).sortedByDescending { it.editedAt }
}

@Composable
internal fun Drafts(
    shown: List<Work>, drafts: DraftStore, videos: VideoDrafts, onEdit: (Edited) -> Unit, onEditVideo: (EditedVideo) -> Unit,
) = Group {
    shown.forEachIndexed { index, work ->
        if (index > 0) Divider(start = RowSpace)
        when (work) {
            is Work.Photo -> {
                val draft = work.draft
                val made by drafts.picturesMade.collectAsStateWithLifecycle()
                val picture by produceState<Bitmap?>(null, draft, made) { value = drafts.picture(draft.uri) }
                DraftRow(picture, draft.editedAt, changedNames(draft.edits)) { onEdit(Edited(draft.uri, draft.takenAt)) }
            }
            is Work.Video -> {
                val draft = work.draft
                val picture by produceState<Bitmap?>(null, draft) { value = videos.picture(draft.uri) }
                val count = draft.edits.clips.size
                DraftRow(picture, draft.editedAt, pluralStringResource(R.plurals.video_pieces, count, count)) {
                    onEditVideo(EditedVideo(draft.uri, draft.takenAt))
                }
            }
        }
    }
}

/** Something with edits in a [Group]: how it looks now, when that was and what was changed. */
@Composable
private fun DraftRow(picture: Bitmap?, editedAt: Long, detail: String, onClick: () -> Unit) {
    val colors = LocalColors.current
    val touch = rememberTouch()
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
            Text(whenEdited(editedAt), maxLines = 1)
            Text(detail, size = 14.sp, color = colors.muted, maxLines = 1)
        }
        LinkArrow()
    }
}
