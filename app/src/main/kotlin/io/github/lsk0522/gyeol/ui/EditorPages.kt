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
import io.github.lsk0522.gyeol.edit.EditorSession
import io.github.lsk0522.gyeol.edit.EditorTools

/**
 * A photo to open in the editor.
 *
 * @property takenAt null for a file that was picked
 * @property start edits to begin with. Without them, those that were kept for the photo come back.
 */
data class Edited(val uri: Uri, val takenAt: Long? = null, val start: Edits? = null) {
    companion object {
        val Saver: Saver<Edited?, Any> = listSaver(
            save = { edited -> edited?.let { listOf(it.uri.toString(), it.takenAt, it.start?.encode()) }.orEmpty() },
            restore = { (uri, takenAt, start) ->
                Edited((uri as String).toUri(), takenAt as Long?, (start as String?)?.let(Edits::decode))
            },
        )
    }
}

/** The editor, and the page that saves what it made. */
@Composable
fun EditorPages(
    edited: Edited,
    tools: EditorTools,
    options: SaveOptions,
    @StringRes backTo: Int,
    onBack: () -> Unit,
    onFinish: () -> Unit,
    onOptions: (SaveOptions) -> Unit,
) {
    val maxEdge = LocalContext.current.sharpEdge
    // Once Android has closed and reopened the app, the edits that were kept are newer than the first ones.
    var started by rememberSaveable { mutableStateOf(false) }
    val session = retain(edited) {
        EditorSession(tools, edited.uri, edited.takenAt, edited.start.takeIf { !started }, maxEdge)
    }
    LaunchedEffect(Unit) { started = true }
    var saves by rememberSaveable { mutableStateOf(false) }
    val saved = rememberSaveableStateHolder()

    AnimatedContent(
        saves,
        Modifier.fillMaxSize().background(LocalColors.current.background),
        transitionSpec = {
            val side = if (targetState) 1 else -1
            slideInHorizontally(tween(220)) { side * it / 8 } + fadeIn(tween(180)) togetherWith
                slideOutHorizontally(tween(220)) { -side * it / 8 } + fadeOut(tween(140))
        },
        label = "editor",
    ) { page ->
        saved.SaveableStateProvider(page) {
            if (page) {
                SaveScreen(
                    session, options, onOptions, onFinish,
                    onBack = {
                        session.clearSaveState()
                        saves = false
                    },
                )
            } else {
                EditorScreen(session, backTo, onBack) {
                    session.commit()
                    saves = true
                }
            }
        }
    }
}
