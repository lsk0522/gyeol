package io.github.lsk0522.gyeol.ui

import android.net.Uri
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
import io.github.lsk0522.gyeol.core.edit.Edits
import io.github.lsk0522.gyeol.core.edit.SaveOptions
import io.github.lsk0522.gyeol.core.edit.ToolList
import io.github.lsk0522.gyeol.edit.PhotoSession
import io.github.lsk0522.gyeol.edit.EditorTools

/**
 * A photo to open in the editor.
 *
 * @property takenAt null for a file that was picked
 * @property start edits to begin with. Without them, those that were kept for the photo come back.
 * @property tool what the user came for, if it was one of the tools in the menu
 */
internal data class Edited(
    val uri: Uri, val takenAt: Long? = null, val start: Edits? = null, val tool: ToolStart? = null,
) {
    companion object {
        val Saver: Saver<Edited?, Any> = listSaver(
            save = { edited -> edited?.let { listOf(it.uri.toString(), it.takenAt, it.start?.encode(), it.tool?.save()) }.orEmpty() },
            restore = { (uri, takenAt, start, tool) ->
                Edited(
                    (uri as String).toUri(), takenAt as Long?, (start as String?)?.let(Edits::decode),
                    (tool as List<*>?)?.let(ToolStart::restore),
                )
            },
        )
    }
}

/** What the editor consists of. The last one saves what the others made. */
internal enum class EditorPage { EDIT, GUIDES, TOOLS, FIND, MARGINS, EYES, MOTION, SAVE }

/** One photo from opening to saving it. */
@Composable
internal fun EditorPages(
    edited: Edited,
    tools: EditorTools,
    options: SaveOptions,
    myTools: ToolList,
    @StringRes backTo: Int,
    onBack: () -> Unit,
    onFinish: () -> Unit,
    onOther: (Uri) -> Unit,
    onOptions: (SaveOptions) -> Unit,
    onTools: ((ToolList) -> ToolList) -> Unit,
) {
    val maxEdge = LocalContext.current.sharpEdge
    // Once Android has closed and reopened the app, the edits that were kept are newer than the first ones.
    var started by rememberSaveable { mutableStateOf(false) }
    val session = retain(edited) {
        PhotoSession(tools, edited.uri, edited.takenAt, edited.start.takeIf { !started }, maxEdge)
    }
    LaunchedEffect(Unit) { started = true }
    val state = rememberEditorState(ToolGroup.LIGHT, edited.tool)
    var page by rememberSaveable(edited) { mutableStateOf(EditorPage.EDIT) }
    val saved = rememberSaveableStateHolder()
    MaskStart(session, state, edited.tool?.shape)

    AnimatedContent(
        page,
        Modifier.fillMaxSize().background(LocalColors.current.background),
        transitionSpec = {
            val side = if (targetState > initialState) 1 else -1
            slideInHorizontally(tween(220)) { side * it / 8 } + fadeIn(tween(180)) togetherWith
                slideOutHorizontally(tween(220)) { -side * it / 8 } + fadeOut(tween(140))
        },
        label = "editor",
    ) { shown ->
        saved.SaveableStateProvider(shown) {
            val toEditor = { page = EditorPage.EDIT }
            when (shown) {
                EditorPage.EDIT -> EditorScreen(session, state, myTools, backTo, onBack) {
                    session.commit()
                    page = it
                }
                EditorPage.GUIDES -> GuideScreen(session, toEditor)
                EditorPage.TOOLS -> ToolPickerScreen(myTools, toEditor, onTools)
                EditorPage.FIND -> FinderScreen(session, state, myTools, toEditor, onTools)
                EditorPage.MARGINS -> MarginScreen(session, toEditor, onOther)
                EditorPage.EYES -> EyesScreen(session, toEditor, onOther)
                EditorPage.MOTION -> MotionScreen(session, toEditor)
                EditorPage.SAVE -> SaveScreen(
                    session, options, onOptions, onFinish,
                    onBack = {
                        session.clearSaveState()
                        toEditor()
                    },
                )
            }
        }
    }
}
