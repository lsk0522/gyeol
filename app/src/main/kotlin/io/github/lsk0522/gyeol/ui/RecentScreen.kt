package io.github.lsk0522.gyeol.ui

import android.graphics.Bitmap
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.edit.Draft
import io.github.lsk0522.gyeol.edit.DraftStore
import io.github.lsk0522.gyeol.edit.EditorTools
import io.github.lsk0522.gyeol.video.VideoDraft
import io.github.lsk0522.gyeol.video.VideoDrafts

/**
 * Every photo and video with edits, so a saved one can be opened again and changed further.
 *
 * @param onBack null when this is a tab of its own
 */
@Composable
internal fun RecentScreen(
    tools: EditorTools, videos: VideoDrafts, onBack: (() -> Unit)?, onEdit: (Edited) -> Unit, onEditVideo: (EditedVideo) -> Unit,
) = WithForgetting(tools, videos) { onForget ->
    val all = allDrafts(tools.drafts, videos)
    val (saved, unfinished) = all.orEmpty().partition { it.isSaved }
    Screen(stringResource(R.string.tab_recent), onBack, R.string.tab_menu, hasLargeTitle = true) {
        if (unfinished.isNotEmpty()) {
            Drafts(stringResource(R.string.expert_continue), unfinished, tools.drafts, videos, onEdit, onEditVideo, onForget, first = true)
        }
        if (saved.isNotEmpty()) {
            Drafts(
                stringResource(R.string.recent_saved), saved, tools.drafts, videos, onEdit, onEditVideo, onForget,
                first = unfinished.isEmpty(),
            )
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

/** A [page] with [Drafts] that can be forgotten. Asks first, because their edits cannot be brought back. */
@Composable
internal fun WithForgetting(tools: EditorTools, videos: VideoDrafts, page: @Composable (onForget: (List<Work>) -> Unit) -> Unit) {
    var asked by remember { mutableStateOf<List<Work>?>(null) }
    val close = { asked = null }
    Box(Modifier.fillMaxSize()) {
        page { asked = it }
        val works = rememberLast(asked)
        Sheet(asked != null, close) {
            if (works != null) AskPage(
                if (works.size == 1) stringResource(R.string.recent_delete_ask)
                else pluralStringResource(R.plurals.recent_delete_all_ask, works.size, works.size),
                stringResource(R.string.recent_delete_note), stringResource(R.string.recent_delete),
                {
                    works.forEach { work ->
                        when (work) {
                            is Work.Photo -> tools.forget(work.draft.uri)
                            is Work.Video -> videos.remove(work.draft.uri)
                        }
                    }
                    close()
                },
                close,
            )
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

/** The list of [shown] under its [title], where each one can be opened or forgotten. */
@Composable
internal fun Drafts(
    title: String, shown: List<Work>, drafts: DraftStore, videos: VideoDrafts, onEdit: (Edited) -> Unit,
    onEditVideo: (EditedVideo) -> Unit, onForget: (List<Work>) -> Unit, first: Boolean = false,
) {
    val deleteAll: @Composable () -> Unit = { TextKey(stringResource(R.string.recent_delete_all), { onForget(shown) }, size = 15.sp) }
    GroupTitle(title, first = first, action = deleteAll.takeIf { shown.size > 1 })
    Group {
        shown.forEachIndexed { index, work ->
            if (index > 0) Divider(start = RowSpace)
            val onForgetThis = { onForget(listOf(work)) }
            when (work) {
                is Work.Photo -> {
                    val draft = work.draft
                    val made by drafts.picturesMade.collectAsStateWithLifecycle()
                    val picture by produceState<Bitmap?>(null, draft, made) { value = drafts.picture(draft.uri) }
                    DraftRow(picture, draft.editedAt, changedNames(draft.edits), onForgetThis) { onEdit(Edited(draft.uri, draft.takenAt)) }
                }
                is Work.Video -> {
                    val draft = work.draft
                    val picture by produceState<Bitmap?>(null, draft) { value = videos.picture(draft.uri) }
                    val count = draft.edits.clips.size
                    DraftRow(picture, draft.editedAt, pluralStringResource(R.plurals.video_pieces, count, count), onForgetThis) {
                        onEditVideo(EditedVideo(draft.uri, draft.takenAt))
                    }
                }
            }
        }
    }
}

/** Something with edits in a [Group]: how it looks now, when that was and what was changed. */
@Composable
private fun DraftRow(picture: Bitmap?, editedAt: Long, detail: String, onForget: () -> Unit, onClick: () -> Unit) {
    val colors = LocalColors.current
    val touch = rememberTouch()
    val time = whenEdited(editedAt)
    Row(
        Modifier
            .fillMaxWidth()
            .touchable(touch, onClick = onClick)
            .pressedRow(touch)
            .heightIn(min = 72.dp)
            // The key brings its own space.
            .padding(start = RowSpace, end = 4.dp, top = 10.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Thumb(picture, Modifier.size(52.dp).clip(RoundedCornerShape(6.dp)))
        Column(Modifier.weight(1f)) {
            Text(time, maxLines = 2)
            Text(detail, size = 14.sp, color = colors.muted, maxLines = 1)
        }
        val name = stringResource(R.string.recent_delete_named, time)
        BareKey(onForget, Modifier.semantics { contentDescription = name }) {
            Icon(R.drawable.ic_trash, size = 23.dp, color = colors.muted)
        }
    }
}
