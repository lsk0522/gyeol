package io.github.lsk0522.gyeol.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.retain.retain
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.edit.MergeException
import io.github.lsk0522.gyeol.edit.MergePlan
import io.github.lsk0522.gyeol.edit.MergeSession
import io.github.lsk0522.gyeol.edit.PhotoMerger
import io.github.lsk0522.gyeol.edit.SaveException
import io.github.lsk0522.gyeol.raw.PhotoMerge

/**
 * Photos that are to become one.
 *
 * @property kind what the user asked for in the menu
 */
internal data class Merged(val photos: List<Uri>, val kind: MergeKind? = null) {
    companion object {
        val Saver: Saver<Merged?, Any> = listSaver(
            save = { merged -> merged?.let { listOf(it.kind?.name.orEmpty()) + it.photos.map(Uri::toString) }.orEmpty() },
            restore = { all -> Merged(all.drop(1).map { it.toUri() }, MergeKind.entries.find { it.name == all[0] }) },
        )
    }
}

internal enum class MergeKind(@StringRes val label: Int) {
    LIGHT(R.string.merge_hdr), VIEWS(R.string.merge_panorama);

    fun plan(): MergePlan = if (this == LIGHT) MergePlan.Light() else MergePlan.Views()
}

private val PhotoMerge.Shape.label: Int
    get() = when (this) {
        PhotoMerge.Shape.ROUND -> R.string.merge_round
        PhotoMerge.Shape.CYLINDER -> R.string.merge_cylinder
        PhotoMerge.Shape.FLAT -> R.string.merge_flat
    }

private val Cleaning = listOf(R.string.merge_clean_none, R.string.merge_clean_little, R.string.merge_clean_usual, R.string.merge_clean_much)

/** Makes one photo out of several, and goes on to edit it. */
@Composable
internal fun MergeScreen(merged: Merged, merger: PhotoMerger, onBack: () -> Unit, onEdit: (Uri) -> Unit) {
    val session = retain(merged) { MergeSession(merger, merged.photos, merged.kind?.plan()) }
    BackHandler { if (session.isSaving) session.stop() else onBack() }
    val request = rememberSaveRequest(keepsLocation = true) { session.finish(onEdit) }
    Screen(stringResource(R.string.merge_title), onBack, backTo = if (merged.kind == null) R.string.tab_photo else R.string.tab_menu) {
        Preview(session)
        val plan = session.plan
        if (plan != null) MergeChoices(session, plan)
        Column(
            Modifier.fillMaxWidth().padding(top = 24.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp), horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val progress = session.progress
            if (session.isSaving && progress != null) {
                Progress(progress, R.string.merge_working)
                TextKey(stringResource(R.string.save_cancel), session::stop)
            } else {
                if (request.isDenied) Message(stringResource(R.string.save_failed_permission))
                MainKey(stringResource(R.string.merge_edit), request.start, enabled = session.picture != null && progress == null && session.problem == null)
                Text(
                    stringResource(R.string.merge_note), Modifier.padding(top = 6.dp),
                    size = 13.5.sp, color = LocalColors.current.muted, align = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun Preview(session: MergeSession) {
    val problem = session.problem
    val progress = session.progress
    Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().height(260.dp), Alignment.Center) {
            val picture = session.picture
            if (problem == null && picture != null) {
                Image(
                    picture.asImageBitmap(), stringResource(R.string.merge_picture),
                    Modifier.fillMaxSize().alpha(if (progress != null && !session.isSaving) 0.4f else 1f), contentScale = ContentScale.Fit,
                )
            }
            when {
                problem is MergeException -> Message(stringResource(R.string.merge_no_match))
                problem is SaveException -> Message(stringResource(problem.problem.message))
                progress != null && !session.isSaving -> Progress(progress, R.string.merge_working)
            }
        }
        val count = session.photos.size
        Text(
            if (session.used in 1 until count && problem == null) stringResource(R.string.merge_left_out, count, session.used)
            else pluralStringResource(R.plurals.merge_count, count, count),
            Modifier.padding(top = 8.dp), size = 14.sp, color = LocalColors.current.muted, align = TextAlign.Center,
        )
    }
}

@Composable
private fun MergeChoices(session: MergeSession, plan: MergePlan) {
    val enabled = !session.isSaving
    val together = session.taken?.together ?: 1
    Group {
        Choice(
            R.string.merge_kind, MergeKind.entries, if (plan is MergePlan.Light) MergeKind.LIGHT else MergeKind.VIEWS,
            { stringResource(it.label) }, enabled,
        ) { session.choose(it.plan()) }
    }
    if (plan is MergePlan.Views && together > 1) GroupNote(stringResource(R.string.merge_rows, together))
    Spacer(Modifier.height(20.dp))
    Group {
        when (plan) {
            is MergePlan.Light -> {
                SwitchRow(stringResource(R.string.merge_align), plan.aligns, enabled = enabled) { session.choose(plan.copy(aligns = it)) }
                Divider(start = RowSpace)
                Choice(R.string.merge_clean, Cleaning.indices.toList(), plan.cleans, { stringResource(Cleaning[it]) }, enabled) {
                    session.choose(plan.copy(cleans = it))
                }
            }
            is MergePlan.Views -> {
                Choice(R.string.merge_shape, PhotoMerge.Shape.entries, plan.shape, { stringResource(it.label) }, enabled) {
                    session.choose(plan.copy(shape = it))
                }
                Divider(start = RowSpace)
                SwitchRow(stringResource(R.string.merge_crop), plan.crops, enabled = enabled) { session.choose(plan.copy(crops = it)) }
            }
        }
    }
    GroupNote(stringResource(if (plan is MergePlan.Light) R.string.merge_hdr_note else R.string.merge_panorama_note))
}
