package io.github.lsk0522.gyeol.ui

import android.content.res.Resources
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import android.view.Surface
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.annotation.StringRes
import androidx.compose.foundation.AndroidEmbeddedExternalSurface
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.retain.retain
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.auto.Face
import io.github.lsk0522.gyeol.core.edit.Cover
import io.github.lsk0522.gyeol.core.edit.MarginShape
import io.github.lsk0522.gyeol.core.edit.Margins
import io.github.lsk0522.gyeol.core.edit.Motion
import io.github.lsk0522.gyeol.core.edit.MotionKind
import io.github.lsk0522.gyeol.edit.EditorSession
import io.github.lsk0522.gyeol.edit.EyesSession
import io.github.lsk0522.gyeol.edit.GlContext
import io.github.lsk0522.gyeol.edit.GlException
import io.github.lsk0522.gyeol.edit.MarginSession
import io.github.lsk0522.gyeol.edit.MotionDrawer
import io.github.lsk0522.gyeol.edit.MotionSession
import io.github.lsk0522.gyeol.edit.RemakeSession
import java.util.concurrent.Executors
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/** What a panel shows whose tool has a page of its own, because it makes a new file. */
@Composable
internal fun OpenPage(@StringRes open: Int, @StringRes about: Int, onOpen: () -> Unit) = Padded {
    Text(stringResource(about), Modifier.padding(vertical = 8.dp), size = 15.sp, color = LocalColors.current.muted)
    TextKey(stringResource(open), onOpen, icon = R.drawable.ic_caret_right)
}

/** The parts that all of these pages have: the picture, what [session] is doing, and the key that saves. */
@Composable
private fun RemakePage(
    session: RemakeSession, @StringRes title: Int, @StringRes save: Int, @StringRes note: Int, canSave: Boolean, onBack: () -> Unit,
    onSave: () -> Unit, picture: @Composable () -> Unit = { Shown(session) }, done: @Composable () -> Unit = {},
    choices: @Composable () -> Unit,
) {
    BackHandler { if (session.saving != null) session.stop() else onBack() }
    val request = rememberSaveRequest(keepsLocation = true, save = onSave)
    Screen(stringResource(title), onBack, backTo = R.string.edit_short) {
        Box(Modifier.fillMaxWidth().padding(top = 8.dp).height(300.dp), Alignment.Center) {
            picture()
            val problem = session.problem
            if (problem != null && session.photo == null) Message(stringResource(problem.message))
        }
        Text(
            stringResource(if (session.isWorking && session.saving == null) R.string.remake_working else R.string.remake_as_edited),
            Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 14.dp),
            size = 14.sp, color = LocalColors.current.muted, align = TextAlign.Center,
        )
        choices()
        Column(
            Modifier.fillMaxWidth().padding(top = 24.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp), horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val part = session.saving
            if (part != null) {
                Progress(part)
                TextKey(stringResource(R.string.save_cancel), session::stop)
            } else {
                if (request.isDenied) Message(stringResource(R.string.save_failed_permission))
                session.problem?.takeIf { session.photo != null }?.let { Message(stringResource(it.message)) }
                done()
                MainKey(stringResource(save), request.start, enabled = canSave && session.photo != null)
                Text(
                    stringResource(note), Modifier.padding(top = 6.dp), size = 13.5.sp, color = LocalColors.current.muted,
                    align = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun Shown(session: RemakeSession) {
    session.picture?.let {
        Image(
            it.asImageBitmap(), stringResource(R.string.edit_photo),
            Modifier.fillMaxSize().alpha(if (session.isWorking) 0.5f else 1f), contentScale = ContentScale.Fit,
        )
    }
}

/** More room around the photo, filled with what could be there. */
@Composable
internal fun MarginScreen(editor: EditorSession, onBack: () -> Unit, onMade: (Uri) -> Unit) {
    val remaker = editor.tools.remaker ?: return
    val session = retain(editor, editor.edits) { MarginSession(remaker, editor.uri, editor.edits) }
    RemakePage(
        session, R.string.panel_margins, R.string.remake_save, R.string.margins_note,
        canSave = !session.isWorking && session.isPossible(session.shape), onBack, { session.save(onMade) },
    ) {
        val enabled = session.saving == null
        Group {
            for (shapes in MarginShape.entries.partition { it.hasAmount }.toList()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = RowSpace, vertical = 8.dp).scrollsSideways(), Arrangement.Center) {
                    val possible = shapes.filter { it.hasAmount || session.isPossible(it) }
                    if (possible.isNotEmpty()) {
                        Segments(possible, session.shape.takeIf { it in possible }, { stringResource(it.label) }) {
                            if (enabled && it != session.shape) session.choose(it)
                        }
                    }
                }
            }
            if (session.shape.hasAmount) {
                Divider(start = RowSpace)
                Box(Modifier.padding(horizontal = RowSpace)) {
                    PlainSlider(R.string.margins_amount, session.amount, 1..Margins.MOST, 10) { if (enabled) session.choose(it) }
                }
            }
        }
    }
}

private val MarginShape.label: Int
    get() = when (this) {
        MarginShape.AROUND -> R.string.margins_around
        MarginShape.SIDES -> R.string.margins_sides
        MarginShape.ENDS -> R.string.margins_ends
        MarginShape.SQUARE -> R.string.margins_square
        MarginShape.PORTRAIT -> R.string.margins_portrait
        MarginShape.WIDE -> R.string.margins_wide
    }

/** Opens closed eyes with those from another photo of the same moment. */
@Composable
internal fun EyesScreen(editor: EditorSession, onBack: () -> Unit, onMade: (Uri) -> Unit) {
    val remaker = editor.tools.remaker ?: return
    val session = retain(editor, editor.edits) { EyesSession(remaker, editor.uri, editor.edits, editor.takenAt) }
    val picker = rememberLauncherForActivityResult(PickMultipleVisualMedia(maxItems = 8)) { if (it.isNotEmpty()) session.add(it) }
    RemakePage(
        session, R.string.eyes_title, R.string.remake_save, R.string.eyes_note,
        canSave = session.choices.isNotEmpty() && !session.isWorking, onBack, { session.save(onMade) },
    ) {
        val faces = session.faces ?: return@RemakePage
        if (faces.isEmpty()) return@RemakePage GroupNote(stringResource(R.string.blemish_no_face))
        if (faces.size > 1) {
            GroupTitle(stringResource(R.string.eyes_who))
            Strip {
                faces.forEachIndexed { number, face ->
                    LookFrame(stringResource(R.string.mask_person_number, number + 1), number == session.face, { session.face = number }) {
                        FaceThumb(session.picture, face)
                    }
                }
            }
        }
        GroupTitle(stringResource(R.string.eyes_from))
        val offers = session.offers()
        if (offers.isNotEmpty()) {
            Strip {
                val chosen = session.choices[session.face]
                LookFrame(stringResource(R.string.eyes_own), chosen == null, { session.choose(null) }) {
                    FaceThumb(session.photo?.bitmap, faces[session.face])
                }
                offers.forEachIndexed { number, offer ->
                    LookFrame(stringResource(R.string.eyes_photo, number + 1), chosen == offer, { session.choose(offer) }) {
                        FaceThumb(offer.donor.photo.bitmap, offer.theirs)
                    }
                }
            }
        } else if (!session.isWorking) {
            GroupNote(stringResource(if (session.foundNobody) R.string.eyes_nobody else R.string.eyes_none))
        }
        TextKey(
            stringResource(R.string.eyes_pick), { picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) },
            Modifier.padding(horizontal = SideSpace), icon = R.drawable.ic_images, enabled = session.saving == null && !session.isWorking,
        )
    }
}

@Composable
private fun Strip(content: @Composable () -> Unit) = Row(
    Modifier.fillMaxWidth().scrollsSideways().padding(horizontal = SideSpace, vertical = 6.dp), Arrangement.spacedBy(8.dp),
) { content() }

/** The part of [photo] around a face. */
@Composable
private fun FaceThumb(photo: Bitmap?, face: Face) {
    val part by produceState<Bitmap?>(null, photo, face) {
        value = photo?.let {
            withContext(Dispatchers.Default) {
                val edge = (maxOf((face.right - face.left) * it.width, (face.bottom - face.top) * it.height) * 1.2f)
                    .roundToInt().coerceIn(1, minOf(it.width, it.height))
                val left = ((face.left + face.right) / 2 * it.width - edge / 2).roundToInt().coerceIn(0, it.width - edge)
                val top = ((face.top + face.bottom) / 2 * it.height - edge / 2).roundToInt().coerceIn(0, it.height - edge)
                Bitmap.createBitmap(it, left, top, edge, edge)
            }
        }
    }
    Thumb(part, Modifier.fillMaxSize())
}

/** Makes a short video that moves over the photo. */
@Composable
internal fun MotionScreen(editor: EditorSession, onBack: () -> Unit) {
    val remaker = editor.tools.remaker ?: return
    val session = retain(editor, editor.edits) { MotionSession(remaker, editor.uri, editor.edits) }
    val ai = LocalAi.current
    val motion = session.motion
    RemakePage(
        session, R.string.motion_title, R.string.motion_save, R.string.motion_note,
        canSave = !session.isWorking && !(motion.kind == MotionKind.DEEP && session.depth == null), onBack, session::save,
        picture = { MotionPicture(session) },
        done = { if (session.isSaved) Message(stringResource(R.string.motion_saved), isGood = true) },
    ) {
        val enabled = session.saving == null
        val kinds = MotionKind.entries.filter { it != MotionKind.DEEP || ai.isOn }
        Group {
            Row(Modifier.fillMaxWidth().padding(horizontal = RowSpace, vertical = 8.dp).scrollsSideways(), Arrangement.Center) {
                Segments(kinds, motion.kind, { stringResource(it.label) }, isSmall = true) {
                    if (enabled && it != motion.kind) session.choose(motion.copy(kind = it))
                }
            }
            Divider(start = RowSpace)
            Column(Modifier.padding(horizontal = RowSpace)) {
                PlainSlider(R.string.motion_strength, motion.strength, 0..100, 50) { if (enabled) session.choose(motion.copy(strength = it)) }
                PlainSlider(R.string.motion_seconds, motion.seconds, Motion.Seconds, 5) { if (enabled) session.choose(motion.copy(seconds = it)) }
            }
        }
        if (!ai.isOn) GroupNote(stringResource(R.string.motion_needs_ai))
        if (motion.kind == MotionKind.DEEP) {
            GroupNote(stringResource(if (session.hasNoDepth) R.string.motion_no_depth else R.string.motion_deep_note))
        }
    }
}

private val MotionKind.label: Int
    get() = when (this) {
        MotionKind.CLOSER -> R.string.motion_closer
        MotionKind.AWAY -> R.string.motion_away
        MotionKind.LEFT -> R.string.motion_left
        MotionKind.RIGHT -> R.string.motion_right
        MotionKind.DEEP -> R.string.motion_deep
    }

/** The motion over and over, as it will be in the video. */
@Composable
private fun MotionPicture(session: MotionSession) {
    val photo = session.photo?.bitmap ?: return
    val motion = rememberUpdatedState(session.motion)
    val depth = session.depth
    val resources = LocalResources.current
    // The graphics chip wants to be spoken to from one thread only.
    val thread = remember { Executors.newSingleThreadExecutor().asCoroutineDispatcher() }
    DisposableEffect(thread) { onDispose { thread.close() } }
    val name = stringResource(R.string.motion_title)
    androidx.compose.runtime.key(depth) {
        AndroidEmbeddedExternalSurface(
            Modifier.aspectRatio(photo.width.toFloat() / photo.height, matchHeightConstraintsFirst = photo.height > photo.width)
                .semantics { contentDescription = name },
        ) {
            onSurface { surface, width, height ->
                var size = width to height
                surface.onChanged { newWidth, newHeight -> size = newWidth to newHeight }
                withContext(thread) { play(resources, surface, photo, depth, { size }) { motion.value } }
            }
        }
    }
}

private suspend fun CoroutineScope.play(
    resources: Resources, surface: Surface, photo: Bitmap, depth: Cover?, size: () -> Pair<Int, Int>, motion: () -> Motion,
) {
    try {
        GlContext().use { context ->
            val window = context.windowFor(surface)
            context.use(window)
            val drawer = MotionDrawer(resources, photo, depth)
            val start = System.nanoTime()
            while (isActive) {
                val now = motion()
                val (width, height) = size()
                val seconds = (System.nanoTime() - start) / 1e9f
                // Without the depth there is nothing to see of that motion yet.
                val shown = if (now.kind == MotionKind.DEEP && depth == null) Motion.View(0.5f, 0.5f, 1f) else now.at(seconds / now.seconds % 1f)
                drawer.draw(shown, width, height)
                if (!context.present(window)) break
                delay(FRAME)
            }
        }
    } catch (e: GlException) {
        // The surface can go away between two pictures.
        Log.w("Gyeol", "The motion cannot be shown", e)
    }
}

private const val FRAME = 16L
