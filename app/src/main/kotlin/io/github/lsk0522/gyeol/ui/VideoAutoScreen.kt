package io.github.lsk0522.gyeol.ui

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.retain.retain
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.auto.AutoTools
import io.github.lsk0522.gyeol.core.AppSettings
import io.github.lsk0522.gyeol.core.auto.Style
import io.github.lsk0522.gyeol.core.auto.Taste
import io.github.lsk0522.gyeol.core.edit.Edits
import io.github.lsk0522.gyeol.core.edit.placement
import io.github.lsk0522.gyeol.core.video.SECOND
import io.github.lsk0522.gyeol.core.video.Scene
import io.github.lsk0522.gyeol.core.video.Source
import io.github.lsk0522.gyeol.edit.Look
import io.github.lsk0522.gyeol.video.VideoAutoMemory
import io.github.lsk0522.gyeol.video.VideoAutoSession
import io.github.lsk0522.gyeol.video.VideoPlayer
import io.github.lsk0522.gyeol.video.VideoSaving
import io.github.lsk0522.gyeol.video.VideoTools
import kotlin.math.roundToInt

private val MemorySaver = listSaver<VideoAutoMemory, String>({ it.encode() }, { VideoAutoMemory.decode(it) })

/** One video with its automatic correction, scene by scene, and the ways to change it. */
@Composable
internal fun VideoAutoScreen(
    corrected: Corrected,
    tools: AutoTools,
    videos: VideoTools,
    settings: AppSettings,
    @StringRes backTo: Int,
    onBack: () -> Unit,
    onEdit: (EditedVideo) -> Unit,
    update: ((AppSettings) -> AppSettings) -> Unit,
) {
    val context = LocalContext.current
    var memory by rememberSaveable(corrected, stateSaver = MemorySaver) { mutableStateOf(VideoAutoMemory()) }
    val session = retain(corrected) {
        VideoAutoSession(context.applicationContext, tools, videos, corrected.uri, settings.auto, memory)
    }
    LaunchedEffect(session) { snapshotFlow { session.memory }.collect { memory = it } }
    var explains by rememberSaveable { mutableStateOf(false) }
    BackHandler(onBack = onBack)
    val player = session.player
    LaunchedEffect(player) { player?.wake() }
    if (player != null) WatchPlayer(player)

    val plan = session.plans?.get(session.scene)
    val end = @Composable {
        End(session, corrected, videos, settings, update) {
            player?.rest()
            onEdit(EditedVideo(corrected.uri, corrected.takenAt, start = session.edits))
        }
    }
    SceneTint(plan?.reading?.scene, settings.sceneColors) {
        Box(Modifier.fillMaxSize().background(LocalColors.current.background)) {
            Column(
                Modifier.fillMaxSize().windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                ),
            ) {
                TopBar(
                    stringResource(R.string.tab_auto),
                    start = { BackKey(onBack, backTo) },
                    end = { TextKey(stringResource(R.string.auto_reset), session::reset, enabled = session.memory.choice != null) },
                )
                BoxWithConstraints(Modifier.weight(1f)) {
                    val controls = @Composable { modifier: Modifier ->
                        Column(
                            modifier
                                .verticalScroll(rememberScrollState())
                                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
                                .padding(bottom = 6.dp),
                        ) { Controls(session, videos, settings, { explains = true }, end) }
                    }
                    if (maxWidth > maxHeight) {
                        Row(Modifier.fillMaxSize()) {
                            Film(session, Modifier.weight(1f).fillMaxHeight())
                            controls(Modifier.width(380.dp).fillMaxHeight())
                        }
                    } else {
                        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                            Film(session, Modifier.weight(1f).fillMaxWidth())
                            controls(Modifier.widthIn(max = 600.dp).heightIn(max = this@BoxWithConstraints.maxHeight * 0.66f))
                        }
                    }
                }
            }
            val choice = session.choice?.scenes?.get(session.scene)
            if (choice != null) {
                Reasons(explains && plan != null, plan, choice, settings.sceneColors, session::choose, isVideo = true) { explains = false }
            }
        }
    }
}

/** The video itself, with the original on the left of a line that can be moved. */
@Composable
private fun Film(session: VideoAutoSession, modifier: Modifier) {
    val colors = LocalColors.current
    val surroundings = if (colors.isDark) colors.bar else colors.page
    val source = session.source
    val player = session.player
    val failed = player?.preview?.hasFailed?.collectAsState()?.value == true
    Box(modifier.background(surroundings), contentAlignment = Alignment.Center) {
        val problem = when {
            session.isUnreadable -> R.string.viewer_failed
            player?.hasFailed == true -> R.string.video_unplayable
            failed -> R.string.edit_failed
            else -> null
        }
        if (problem != null) {
            Text(stringResource(problem), Modifier.padding(24.dp), color = colors.muted, align = TextAlign.Center)
        } else if (source != null && player != null) {
            val shape = IntSize(source.width, source.height)
            // There is nothing to compare until the scenes are known.
            if (session.plans == null) {
                Surface(session, source, player, Modifier.fillMaxSize())
            } else {
                var split by rememberSaveable { mutableFloatStateOf(0.5f) }
                SideEffect { player.preview.splitAt(split) }
                SplitView(shape, split, { split = it }, Modifier.fillMaxSize()) {
                    Surface(session, source, player, Modifier.fillMaxSize())
                }
            }
        }
    }
}

@Composable
private fun Surface(session: VideoAutoSession, source: Source, player: VideoPlayer, modifier: Modifier) {
    val colors = LocalColors.current
    var view by remember { mutableStateOf(IntSize.Zero) }
    if (view != IntSize.Zero) {
        val look = Look(
            Edits(), Edits().placement(source.width, source.height), source.width, source.height, view.toSize().toRect(),
            background = (if (colors.isDark) colors.bar else colors.page).parts,
        )
        SideEffect { player.preview.show(look) }
    }
    Box(modifier.onSizeChanged { view = it }) {
        PreviewSurface(player.preview) {
            session.first?.let {
                Image(
                    remember(it) { it.asImageBitmap() }, stringResource(R.string.edit_photo), Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit,
                )
            }
        }
    }
}

@Composable
private fun Controls(
    session: VideoAutoSession, videos: VideoTools, settings: AppSettings, onExplain: () -> Unit, end: @Composable () -> Unit,
) {
    val source = session.source
    val player = session.player
    if (session.isUnreadable || source == null || player == null) return
    val scenes = session.scenes
    val plans = session.plans
    val plan = plans?.get(session.scene)
    val choice = session.choice?.scenes?.get(session.scene)

    BarTextScale {
        Row(Modifier.fillMaxWidth().height(48.dp).padding(start = 6.dp, end = SideSpace), verticalAlignment = Alignment.CenterVertically) {
            PlayKey(player)
            Clocks(player.position, source.length)
            Box(Modifier.weight(1f))
            if (source.hasSound) {
                val isSilent = session.memory.isSilent
                TextKey(
                    stringResource(if (isSilent) R.string.video_sound_off else R.string.video_sound_on),
                    { session.setSilent(!isSilent) },
                    icon = if (isSilent) R.drawable.ic_speaker_slash else R.drawable.ic_speaker_high,
                )
            }
        }
    }
    SceneStrip(session, source, videos, player)
    if (scenes == null || plan == null || choice == null) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = SideSpace, vertical = 14.dp)
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        ) {
            Text(stringResource(R.string.video_reading), weight = FontWeight.SemiBold)
            Text(
                stringResource(R.string.video_reading_detail, (session.progress * 100).roundToInt()),
                size = 14.sp, color = LocalColors.current.muted,
            )
            Bar(session.progress)
        }
        return
    }
    if (scenes.size > 1) SceneKeys(session, scenes, settings)
    if (settings.auto.usesAi) {
        Findings(plan, onExplain)
    } else {
        Text(
            stringResource(R.string.auto_ask),
            Modifier.padding(start = SideSpace, end = SideSpace, top = 12.dp).semantics { heading() }, weight = FontWeight.SemiBold,
        )
        Row(
            Modifier.horizontalScroll(rememberScrollState()).selectableGroup().padding(horizontal = SideSpace, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Subjects(choice.subject, settings.sceneColors) {
                // Pressing it again takes the answer back.
                session.choose(choice.copy(subject = it.takeIf { it != choice.subject }))
            }
        }
    }
    Line()
    Row(
        Modifier.fillMaxWidth().selectableGroup().padding(start = SideSpace, end = SideSpace, top = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Style.entries.forEach { style ->
            Sample(session.samples[style], style, style == plan.style, enabled = true, Modifier.weight(1f)) {
                session.choose(choice.copy(style = style))
            }
        }
    }
    Column(Modifier.padding(horizontal = SideSpace)) {
        ValueSlider(
            stringResource(R.string.auto_strength), plan.strength, 0..100, Taste.DEFAULT_STRENGTH, "${plan.strength}",
            { session.choose(choice.copy(strength = it)) }, {}, origin = 0,
        )
    }
    if (scenes.size > 1) {
        SwitchLine(stringResource(R.string.video_same), session.choice!!.isSameEverywhere, session::sameEverywhere)
    }
    Column(
        Modifier.fillMaxWidth().padding(start = SideSpace, end = SideSpace, top = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) { end() }
}

/** The scenes by name. The one that is seen is chosen, and pressing another one goes there. */
@Composable
private fun SceneKeys(session: VideoAutoSession, scenes: List<Scene>, settings: AppSettings) {
    val colors = LocalColors.current
    Row(
        Modifier.scrollsSideways().selectableGroup().padding(start = SideSpace, end = SideSpace, top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        scenes.indices.forEach { index ->
            val on = index == session.scene
            val scene = session.plans!![index].reading.scene
            val touch = rememberTouch()
            Row(
                Modifier
                    .selectable(on, touch.interaction, null, role = Role.Tab) { session.goTo(index) }
                    .shrinks(touch)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (on) colors.tint else colors.field)
                    .pressShade(touch)
                    .heightIn(min = 36.dp)
                    .padding(horizontal = 12.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (scene != null) {
                    SceneDot(if (on) colors.onTint else settings.sceneColors.accent(scene, colors.isDark).fill.toColor(), 9.dp)
                }
                Text(
                    if (scene == null) stringResource(R.string.video_scene_plain, index + 1)
                    else stringResource(R.string.video_scene, index + 1, stringResource(scene.label)),
                    size = 14.5.sp, weight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (on) colors.onTint else colors.ink, maxLines = 1,
                )
            }
        }
    }
}

/** All of the video in one row, with its scenes. A finger on it moves through the video. */
@Composable
private fun SceneStrip(session: VideoAutoSession, source: Source, videos: VideoTools, player: VideoPlayer) {
    val colors = LocalColors.current
    val haptics = rememberHaptics()
    val name = stringResource(R.string.video_timeline)
    val scenes = session.scenes
    val scene = session.scene
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = SideSpace)
            .height(StripHeight + 8.dp)
            .clearAndSetSemantics {
                contentDescription = name
                progressBarRangeInfo = ProgressBarRangeInfo(player.position / 1e6f, 0f..source.length / 1e6f)
                setProgress {
                    player.seek((it * SECOND).toLong())
                    true
                }
            }
            .pointerInput(source, player) {
                fun to(x: Float) = player.scrub((x / size.width * source.length).toLong().coerceIn(0, source.length))
                awaitEachGesture {
                    val down = awaitFirstDown()
                    haptics.grab()
                    to(down.position.x)
                    horizontalDrag(down.id) {
                        it.consume()
                        to(it.position.x)
                    }
                    player.endScrub()
                    haptics.drop()
                }
            },
        Alignment.Center,
    ) {
        val each = StripHeight * (source.width.toFloat() / source.height).coerceIn(0.5f, 2f)
        val count = (maxWidth / each).roundToInt().coerceIn(1, 24)
        Row(Modifier.fillMaxWidth().height(StripHeight).clip(RoundedCornerShape(6.dp)).background(colors.field)) {
            repeat(count) { index ->
                // While the scenes are looked for, the decoder is busy with that.
                val picture by produceState<Bitmap?>(null, source, count, scenes != null) {
                    if (scenes != null || value == null) value = videos.strips.frame(source, source.length * (2 * index + 1) / (2 * count))
                }
                Thumb(picture, Modifier.weight(1f).fillMaxHeight())
            }
        }
        Canvas(Modifier.fillMaxWidth().height(StripHeight + 8.dp)) {
            fun x(time: Long) = size.width * time / source.length
            val top = 4.dp.toPx()
            val height = size.height - 2 * top
            if (scenes != null && scenes.size > 1) {
                scenes.drop(1).forEach {
                    drawRect(colors.background, Offset(x(it.from) - 1.dp.toPx(), top), Size(2.dp.toPx(), height))
                }
                val line = 2.5.dp.toPx()
                val from = x(scenes[scene].from)
                drawRoundRect(
                    colors.tint, Offset(from + line / 2, top + line / 2),
                    Size((x(scenes[scene].to) - from - line).coerceAtLeast(1f), height - line), CornerRadius(5.dp.toPx()), Stroke(line),
                )
            }
            val now = x(player.position).coerceIn(2.dp.toPx(), size.width - 2.dp.toPx())
            // Dark around it, to be seen on bright frames as well.
            drawRoundRect(Color(0x99000000), Offset(now - 2.5.dp.toPx(), 0f), Size(5.dp.toPx(), size.height), CornerRadius(2.5.dp.toPx()))
            drawRoundRect(Color.White, Offset(now - 1.5.dp.toPx(), 1.dp.toPx()), Size(3.dp.toPx(), size.height - 2.dp.toPx()), CornerRadius(1.5.dp.toPx()))
        }
    }
}

private val StripHeight = 40.dp

/** Saving, or going on by hand. */
@Composable
private fun End(
    session: VideoAutoSession, corrected: Corrected, videos: VideoTools, settings: AppSettings,
    update: ((AppSettings) -> AppSettings) -> Unit, onEdit: () -> Unit,
) {
    val context = LocalContext.current
    val saving by videos.saver.now.collectAsState()
    val isBusy = saving is VideoSaving.Working
    val options = settings.exportOptions
    // What the app chose by itself is saved once, and only without being asked to.
    val appliesNow = settings.auto.appliesAtOnce && !session.memory.wasApplied
    val request = rememberSaveRequest(corrected.takenAt != null && options.keepLocation, notifies = true) {
        session.save(options, isAutomatic = appliesNow) { plan ->
            // That says nothing about the user.
            if (!appliesNow) update { it.copy(auto = it.auto.learned(plan.reading.subject, plan.style, plan.strength)) }
        }
    }
    if (appliesNow && !isBusy) LaunchedEffect(session) { if (!request.isDenied) request.start() }
    if (isBusy) {
        Message(stringResource(R.string.video_busy))
        MainKey(stringResource(R.string.video_busy_show), videos.saver::show)
    } else {
        if (request.isDenied) Message(stringResource(R.string.save_failed_permission))
        MainKey(stringResource(R.string.auto_save), request.start)
    }
    if (request.isDenied) TextKey(stringResource(R.string.library_settings), context::openAppSettings)
    else TextKey(stringResource(R.string.auto_edit), onEdit)
}
