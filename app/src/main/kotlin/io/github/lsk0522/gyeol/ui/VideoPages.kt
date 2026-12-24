package io.github.lsk0522.gyeol.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.retain.retain
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import io.github.lsk0522.gyeol.core.AppSettings
import io.github.lsk0522.gyeol.core.edit.ToolList
import io.github.lsk0522.gyeol.core.video.VideoEdits
import io.github.lsk0522.gyeol.edit.EditorTools
import io.github.lsk0522.gyeol.video.VideoSession
import io.github.lsk0522.gyeol.video.VideoTools

/**
 * A video to open in the editor.
 *
 * @property takenAt null for a file that was picked
 * @property start edits to begin with. Without them, those that were kept for the video come back.
 * @property tool what the user came for, if it was one of the tools in the menu
 */
internal data class EditedVideo(
    val uri: Uri, val takenAt: Long? = null, val start: VideoEdits? = null, val tool: ToolStart? = null,
) {
    companion object {
        val Saver: Saver<EditedVideo?, Any> = listSaver(
            save = { edited -> edited?.let { listOf(it.uri.toString(), it.takenAt, it.start?.encode(), it.tool?.save()) }.orEmpty() },
            restore = { (uri, takenAt, start, tool) ->
                EditedVideo(
                    (uri as String).toUri(), takenAt as Long?, (start as String?)?.let(VideoEdits::decode),
                    (tool as List<*>?)?.let(ToolStart::restore),
                )
            },
        )
    }
}

/** One video from opening to saving it. */
@Composable
internal fun VideoEditorPages(
    edited: EditedVideo,
    tools: EditorTools,
    videos: VideoTools,
    settings: AppSettings,
    @StringRes backTo: Int,
    onBack: () -> Unit,
    onTools: ((ToolList) -> ToolList) -> Unit,
    update: ((AppSettings) -> AppSettings) -> Unit,
) {
    val context = LocalContext.current
    // Once Android has closed and reopened the app, the edits that were kept are newer than the first ones.
    var started by rememberSaveable { mutableStateOf(false) }
    val session = retain(edited) {
        VideoSession(context.applicationContext, tools, videos, edited.uri, edited.takenAt, edited.start.takeIf { !started })
    }
    LaunchedEffect(Unit) { started = true }
    val state = rememberEditorState(ToolGroup.TIME, edited.tool)
    var page by rememberSaveable { mutableStateOf(EditorPage.EDIT) }
    val saved = rememberSaveableStateHolder()
    val more = rememberLauncherForActivityResult(PickMultipleVisualMedia(MOST_ADDED), session::add)

    AnimatedContent(
        page,
        Modifier.fillMaxSize().background(LocalColors.current.background),
        transitionSpec = {
            val side = if (targetState > initialState) 1 else -1
            slideInHorizontally(tween(220)) { side * it / 8 } + fadeIn(tween(180)) togetherWith
                slideOutHorizontally(tween(220)) { -side * it / 8 } + fadeOut(tween(140))
        },
        label = "video editor",
    ) { shown ->
        saved.SaveableStateProvider(shown) {
            val toEditor = { page = EditorPage.EDIT }
            when (shown) {
                EditorPage.EDIT -> VideoEditorScreen(
                    session, state, settings.tools, backTo, onBack,
                    onOpen = {
                        session.commit()
                        session.player?.pause()
                        page = it
                    },
                    onAdd = {
                        session.player?.pause()
                        more.launch(PickVisualMediaRequest(PickVisualMedia.VideoOnly))
                    },
                )
                EditorPage.GUIDES -> GuideScreen(session, toEditor)
                EditorPage.TOOLS -> ToolPickerScreen(settings.tools, toEditor, onTools)
                EditorPage.FIND -> FinderScreen(session, state, settings.tools, toEditor, onTools, ToolGroup.OfVideos)
                // These make a new photo.
                EditorPage.MARGINS, EditorPage.EYES, EditorPage.MOTION -> Unit
                EditorPage.SAVE -> VideoSaveScreen(session, settings.exportOptions, toEditor) { options ->
                    update { it.copy(exportOptions = options) }
                }
            }
        }
    }
}

private const val MOST_ADDED = 20
