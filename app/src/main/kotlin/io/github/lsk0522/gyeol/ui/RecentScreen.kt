package io.github.lsk0522.gyeol.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.edit.Draft
import io.github.lsk0522.gyeol.edit.DraftStore

/**
 * Every photo with edits, so a saved one can be opened again and changed further.
 *
 * @param onBack null when this is a tab of its own
 */
@Composable
internal fun RecentScreen(drafts: DraftStore, onBack: (() -> Unit)?, onEdit: (Edited) -> Unit) {
    val all by drafts.drafts.collectAsStateWithLifecycle()
    val (saved, unfinished) = all.orEmpty().partition { it.isSaved }
    Screen(stringResource(R.string.tab_recent), onBack, R.string.tab_menu, hasLargeTitle = true) {
        if (unfinished.isNotEmpty()) {
            GroupTitle(stringResource(R.string.expert_continue), first = true)
            Drafts(unfinished, drafts, onEdit)
        }
        if (saved.isNotEmpty()) {
            GroupTitle(stringResource(R.string.recent_saved), first = unfinished.isEmpty())
            Drafts(saved, drafts, onEdit)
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

@Composable
private fun Drafts(shown: List<Draft>, drafts: DraftStore, onEdit: (Edited) -> Unit) = Group {
    shown.forEachIndexed { index, draft ->
        if (index > 0) Divider(start = RowSpace)
        DraftRow(draft, drafts) { onEdit(Edited(draft.uri, draft.takenAt)) }
    }
}
