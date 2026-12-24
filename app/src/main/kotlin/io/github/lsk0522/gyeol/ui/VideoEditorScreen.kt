package io.github.lsk0522.gyeol.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.edit.ToolList
import io.github.lsk0522.gyeol.core.video.VideoEdits
import io.github.lsk0522.gyeol.video.VideoPlayer
import io.github.lsk0522.gyeol.video.VideoSession

/** The tools that change colours, which can be handed on to the other clips. */
private val ColorGroups =
    setOf(ToolGroup.COLLECTION, ToolGroup.LIGHT, ToolGroup.COLOR, ToolGroup.EFFECT, ToolGroup.DETAIL)

/** One video with everything that can be changed about it. */
@Composable
internal fun VideoEditorScreen(
    session: VideoSession,
    state: EditorState,
    tools: ToolList,
    @StringRes backTo: Int,
    onBack: () -> Unit,
    onOpen: (EditorPage) -> Unit,
    onAdd: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val video = session.video
    val photo = session.photo
    val player = session.player
    LaunchedEffect(player) { player?.wake() }
    if (player != null) WatchPlayer(player)

    val preview = @Composable { modifier: Modifier ->
        if (player?.hasFailed == true) {
            Box(modifier, Alignment.Center) {
                Text(stringResource(R.string.video_unplayable), Modifier.padding(24.dp), color = LocalColors.current.muted)
            }
        } else {
            EditorPreview(
                session, state,
                onForget = {
                    session.forget()
                    onBack()
                },
                modifier,
            )
        }
    }
    val controls = @Composable { panelModifier: Modifier ->
        if (video != null && player != null) {
            Transport(session, video, player)
            Timeline(session, trims = state.panel == Panel.TRIM, Modifier.padding(bottom = 6.dp))
        }
        PanelTabs(session, state, reset = { VideoReset(session, state) }) { onOpen(EditorPage.TOOLS) }
        Column(panelModifier) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                // Each panel starts at its top.
                key(state.panel) {
                    if (video != null) VideoPanelContent(session, video, state.panel, onAdd)
                    if (photo != null) CompositionLocalProvider(LocalExplain provides state::explain) {
                        PanelContent(session, photo, state, tools, onOpen)
                    }
                    if (video != null && state.group in ColorGroups && video.clips.size > 1) EverywhereKey(session, video)
                }
            }
            when (state.panel) {
                Panel.MIX -> RubRow(state)
                Panel.WARP -> FillRow(session)
                else -> Unit
            }
        }
        GroupBar(state.group, state::open, ToolGroup.OfVideos)
    }
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .background(LocalColors.current.background)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
        ) {
            TopBar(
                start = {
                    BoxWithConstraints { BackKey(onBack, backTo, hasRoom = maxWidth > 100.dp) }
                },
                end = { TextKey(stringResource(R.string.edit_save), { onOpen(EditorPage.SAVE) }, enabled = video != null) },
            ) {
                StepKey(R.drawable.ic_arrow_u_up_left, R.string.edit_undo, session.steps?.canUndo == true, session::undo)
                StepKey(R.drawable.ic_arrow_u_up_right, R.string.edit_redo, session.steps?.canRedo == true, session::redo)
                StepKey(R.drawable.ic_magnifying_glass, R.string.find_tool, photo != null) { onOpen(EditorPage.FIND) }
            }
            BoxWithConstraints(Modifier.weight(1f)) {
                if (maxWidth > maxHeight) {
                    Row(Modifier.fillMaxSize()) {
                        preview(Modifier.weight(1f).fillMaxHeight())
                        Column(Modifier.width(380.dp).fillMaxHeight()) { controls(Modifier.weight(1f)) }
                    }
                } else {
                    // The keys and the timeline always need the same room. On a small phone the video needs what is left most.
                    val height = minOf(state.panel.height, ((maxHeight - 400.dp) * 0.6f).coerceIn(128.dp, 232.dp))
                    Column(Modifier.fillMaxSize()) {
                        preview(Modifier.weight(1f).fillMaxWidth())
                        controls(Modifier.height(height))
                    }
                }
            }
        }
        if (photo != null) EditorSheets(session, state)
    }
}

/** Stops when nobody can see it, and keeps the screen on while it plays. */
@Composable
internal fun WatchPlayer(player: VideoPlayer) {
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { player.pause() }
    val view = LocalView.current
    DisposableEffect(view, player.isPlaying) {
        view.keepScreenOn = player.isPlaying
        onDispose { view.keepScreenOn = false }
    }
}

@Composable
internal fun PlayKey(player: VideoPlayer) = BareKey({ if (player.isPlaying) player.pause() else player.play() }) {
    Icon(
        if (player.isPlaying) R.drawable.ic_pause_fill else R.drawable.ic_play_fill, color = LocalColors.current.tint,
        description = stringResource(if (player.isPlaying) R.string.viewer_pause else R.string.viewer_play),
    )
}

/** Such as "0:31 / 1:18". */
@Composable
internal fun Clocks(position: Long, length: Long) = Row {
    Text(clock((position / 1000).toInt()), size = 14.5.sp, weight = FontWeight.SemiBold, maxLines = 1)
    Text(" / ${clock((length / 1000).toInt())}", size = 14.5.sp, color = LocalColors.current.muted, maxLines = 1)
}

/** Playing, and what is done at the place that is seen. It stays the same in every group of tools. */
@Composable
private fun Transport(session: VideoSession, video: VideoEdits, player: VideoPlayer) = BarTextScale {
    Row(Modifier.fillMaxWidth().height(48.dp).padding(start = 6.dp, end = SideSpace), verticalAlignment = Alignment.CenterVertically) {
        PlayKey(player)
        Clocks(session.position, video.length)
        Box(Modifier.weight(1f))
        val hasKey = video.hasKeyAt(session.position)
        TextKey(
            stringResource(if (hasKey) R.string.video_key_remove else R.string.video_key),
            {
                player.pause()
                session.apply(video.toggleKey(session.position))
            },
            Modifier.padding(end = 14.dp), icon = if (hasKey) R.drawable.ic_diamond_fill else R.drawable.ic_diamond,
        )
        TextKey(
            stringResource(R.string.video_split), { session.apply(video.split(session.position)) },
            icon = R.drawable.ic_scissors, enabled = video.canSplit(session.position),
        )
    }
}

@Composable
private fun VideoReset(session: VideoSession, state: EditorState) {
    val video = session.video ?: return
    if (state.panel == Panel.ORDER) return
    if (state.group == ToolGroup.TIME || state.group == ToolGroup.SOUND) {
        val reset = video.reset(state.panel, session.clip)
        val moment = video.at(session.position)
        TextKey(
            stringResource(R.string.edit_reset), { reset?.let { session.apply(it, it.timeOf(moment)) } },
            Modifier.padding(start = 8.dp), enabled = reset != null,
        )
    } else {
        val edits = session.edits
        val reset = state.panel.reset(edits)
        TextKey(
            stringResource(R.string.edit_reset), { session.apply(reset) },
            Modifier.padding(start = 8.dp), enabled = session.photo != null && reset != edits,
        )
    }
}

@Composable
private fun EverywhereKey(session: VideoSession, video: VideoEdits) {
    val next = video.withLookEverywhere(session.position)
    Box(Modifier.fillMaxWidth().padding(horizontal = SideSpace, vertical = 4.dp)) {
        TextKey(
            stringResource(if (next == video) R.string.video_look_done else R.string.video_look_everywhere),
            { session.apply(next) }, icon = R.drawable.ic_copy, enabled = next != video,
        )
    }
}
