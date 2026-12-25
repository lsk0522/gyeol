package io.github.lsk0522.gyeol.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.retain.retainRetainedValuesStoreRegistry
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lsk0522.gyeol.Arrival
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.auto.AutoTools
import io.github.lsk0522.gyeol.auto.BatchSession
import io.github.lsk0522.gyeol.core.AppSettings
import io.github.lsk0522.gyeol.core.BottomBar
import io.github.lsk0522.gyeol.core.Destination
import io.github.lsk0522.gyeol.core.MediaKind
import io.github.lsk0522.gyeol.edit.EditorTools
import io.github.lsk0522.gyeol.library.LibraryStore
import io.github.lsk0522.gyeol.video.VideoDrafts
import io.github.lsk0522.gyeol.video.VideoTools
import io.github.lsk0522.gyeol.library.Thumbnails
import io.github.lsk0522.gyeol.library.uri

/** The pages inside the settings tab. */
enum class SettingsPage {
    HOME, AUTO, SAVING, BAR, THEME, SCENE_COLORS, ICON, ABOUT, LICENSES;

    /** Where back leads. */
    val parent get() = if (this == LICENSES) ABOUT else HOME
}

private data class Place(val destination: Destination, val page: SettingsPage)

/** Tabs fade. Pages inside settings also slide a little: in from the right, back out to it. */
private fun AnimatedContentTransitionScope<Place>.pageChange(): ContentTransform {
    val fade = fadeIn(tween(180)) togetherWith fadeOut(tween(140))
    if (initialState.destination != targetState.destination) return fade
    val side = if (targetState.page.ordinal > initialState.page.ordinal) 1 else -1
    return slideInHorizontally(tween(220)) { side * it / 8 } + fadeIn(tween(180)) togetherWith
        slideOutHorizontally(tween(220)) { -side * it / 8 } + fadeOut(tween(140))
}

@Composable
fun GyeolRoot(
    settings: AppSettings,
    library: LibraryStore,
    thumbnails: Thumbnails,
    tools: AutoTools,
    videos: VideoTools,
    arrival: Arrival? = null,
    onArrived: () -> Unit = {},
    update: ((AppSettings) -> AppSettings) -> Unit,
) {
    var viewed by rememberSaveable(stateSaver = Viewed.Saver) { mutableStateOf<Viewed?>(null) }
    var edited by rememberSaveable(stateSaver = Edited.Saver) { mutableStateOf<Edited?>(null) }
    var corrected by rememberSaveable(stateSaver = Corrected.Saver) { mutableStateOf<Corrected?>(null) }
    var batch by rememberSaveable(stateSaver = Batch.Saver) { mutableStateOf<Batch?>(null) }
    var merged by rememberSaveable(stateSaver = Merged.Saver) { mutableStateOf<Merged?>(null) }
    var editedVideo by rememberSaveable(stateSaver = EditedVideo.Saver) { mutableStateOf<EditedVideo?>(null) }
    var correctedVideo by rememberSaveable(stateSaver = Corrected.Saver) { mutableStateOf<Corrected?>(null) }
    // Someone who has seen the introduction can open it again from the settings.
    var showsIntroduction by rememberSaveable { mutableStateOf(false) }
    val selection = rememberGallerySelection()
    val showsVideoSaving by videos.saver.isShown.collectAsState()
    val showsSaving by tools.saver.isShown.collectAsState()
    val saved = rememberSaveableStateHolder()
    // Looking through a video takes a while, so what was found stays while something else is on top of it.
    val retained = retainRetainedValuesStoreRegistry()
    fun closeCorrected() {
        corrected = null
        saved.removeState(AUTO)
    }
    fun closeEditedVideo() {
        editedVideo = null
        saved.removeState(VIDEO)
        retained.clearChild(VIDEO)
    }
    fun closeCorrectedVideo() {
        correctedVideo = null
        saved.removeState(VIDEO_AUTO)
        retained.clearChild(VIDEO_AUTO)
    }
    // What was open is kept as a draft, so what another app sends can take its place.
    LaunchedEffect(arrival) {
        val uris = arrival?.uris ?: return@LaunchedEffect
        showsIntroduction = false
        tools.saver.hide()
        viewed = null
        batch = null
        closeCorrected()
        edited = null
        videos.saver.hide()
        closeEditedVideo()
        closeCorrectedVideo()
        when {
            arrival.byHand -> edited = Edited(uris[0])
            uris.size == 1 -> corrected = Corrected(uris[0])
            else -> batch = Batch(uris.take(BatchSession.MOST), hasPlaces = false)
        }
        onArrived()
    }
    val ai = remember(settings.auto.usesAi, update) {
        Ai(settings.auto.usesAi) { update { it.copy(auto = it.auto.copy(usesAi = true)) } }
    }
    CompositionLocalProvider(
        LocalTouchVibration provides settings.touchVibration,
        LocalThumbnails provides thumbnails,
        LocalAi provides ai,
        LocalColorFiles provides tools.editor.colorFiles.files.collectAsState().value,
    ) {
        val top = when {
            !settings.welcomed || showsIntroduction -> Top.Welcome
            showsSaving -> Top.Saving
            showsVideoSaving -> Top.VideoSaving
            else -> edited?.let(Top::Editor) ?: editedVideo?.let(Top::VideoEditor) ?: corrected?.let(Top::Auto)
                ?: correctedVideo?.let(Top::VideoAuto) ?: batch?.let(Top::Many)
                ?: merged?.let(Top::Merge) ?: viewed?.let(Top::Viewer) ?: Top.Tabs
        }
        AnimatedContent(
            top,
            Modifier.fillMaxSize().background(LocalColors.current.background),
            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
            label = "top",
        ) { shown ->
            when (shown) {
                Top.Welcome -> WelcomeScreen(library, settings.sceneColors, isFirst = !settings.welcomed) {
                    showsIntroduction = false
                    update { it.copy(welcomed = true) }
                }
                is Top.Viewer -> ViewerScreen(
                    shown.viewed, { viewed = null },
                    onAuto = {
                        val chosen = Corrected(shown.viewed.uri, shown.viewed.takenAt)
                        if (shown.viewed.kind == MediaKind.VIDEO) correctedVideo = chosen else corrected = chosen
                    },
                ) {
                    val (uri, kind, takenAt) = shown.viewed
                    if (kind == MediaKind.VIDEO) editedVideo = EditedVideo(uri, takenAt) else edited = Edited(uri, takenAt)
                }
                // Remembers what was decided while the editor is open.
                is Top.Auto -> saved.SaveableStateProvider(AUTO) {
                    AutoPages(
                        shown.corrected, tools, settings,
                        backTo = if (viewed != null) R.string.tab_photo else R.string.back,
                        onBack = ::closeCorrected,
                        onFinish = {
                            closeCorrected()
                            viewed = null
                        },
                        onEdit = { edited = it },
                        update,
                    )
                }
                is Top.VideoAuto -> retained.LocalRetainedValuesStoreProvider(VIDEO_AUTO) {
                    saved.SaveableStateProvider(VIDEO_AUTO) {
                        VideoAutoScreen(
                            shown.corrected, tools, videos, settings,
                            backTo = if (viewed != null) R.string.tab_video else R.string.back,
                            onBack = ::closeCorrectedVideo,
                            onEdit = { editedVideo = it },
                            update,
                        )
                    }
                }
                is Top.VideoEditor -> retained.LocalRetainedValuesStoreProvider(VIDEO) {
                    saved.SaveableStateProvider(VIDEO) {
                        VideoEditorPages(
                            shown.edited, tools.editor, videos, settings,
                            backTo = when {
                                correctedVideo != null -> R.string.tab_auto
                                viewed != null -> R.string.tab_video
                                shown.edited.tool != null -> R.string.tab_menu
                                else -> R.string.tab_expert
                            },
                            onBack = ::closeEditedVideo,
                            onTools = { change -> update { it.copy(tools = change(it.tools)) } },
                            update,
                        )
                    }
                }
                Top.VideoSaving -> VideoSavingScreen(videos.saver) {
                    videos.saver.hide()
                    closeEditedVideo()
                    closeCorrectedVideo()
                    if (viewed?.kind == MediaKind.VIDEO) viewed = null
                }
                is Top.Many -> BatchPages(
                    shown.batch, tools, settings,
                    onBack = { batch = null },
                    onSaving = {
                        batch = null
                        selection.end()
                    },
                    update,
                )
                is Top.Merge -> tools.editor.merger?.let { merger ->
                    MergeScreen(shown.merged, merger, { merged = null }) { made ->
                        merged = null
                        selection.end()
                        edited = Edited(made, System.currentTimeMillis())
                    }
                }
                Top.Saving -> BatchSavingScreen(tools.saver)
                is Top.Editor -> EditorPages(
                    shown.edited, tools.editor, settings.saveOptions, settings.tools,
                    backTo = when {
                        corrected != null -> R.string.tab_auto
                        viewed != null -> R.string.tab_photo
                        shown.edited.tool?.panel == Panel.FILTERS -> R.string.tab_filter
                        shown.edited.tool != null -> R.string.tab_menu
                        else -> R.string.tab_expert
                    },
                    onBack = { edited = null },
                    onFinish = {
                        edited = null
                        closeCorrected()
                        viewed = null
                    },
                    // A new photo was made out of this one, and goes on by itself.
                    onOther = { made -> edited = Edited(made, System.currentTimeMillis()) },
                    onOptions = { options -> update { it.copy(saveOptions = options) } },
                    onTools = { change -> update { it.copy(tools = change(it.tools)) } },
                )
                // Keeps the tab and how far it was scrolled for when the viewer closes.
                Top.Tabs -> saved.SaveableStateProvider("tabs") {
                    Tabs(
                        settings, library, tools.editor, videos.drafts, selection,
                        { viewed = it }, { edited = it }, { editedVideo = it }, { corrected = it }, { correctedVideo = it },
                        { batch = it }, { merged = it }, { showsIntroduction = true }, update,
                    )
                }
            }
        }
    }
}

/** The name under which an automatic correction is remembered. */
private const val AUTO = "auto"
private const val VIDEO_AUTO = "video auto"
private const val VIDEO = "video"

/** What fills the whole screen. */
private sealed interface Top {
    data object Welcome : Top
    data object Tabs : Top
    data class Viewer(val viewed: Viewed) : Top
    data class Editor(val edited: Edited) : Top
    data class Auto(val corrected: Corrected) : Top
    data class Many(val batch: Batch) : Top
    data class Merge(val merged: Merged) : Top
    data object Saving : Top
    data class VideoEditor(val edited: EditedVideo) : Top
    data class VideoAuto(val corrected: Corrected) : Top
    data object VideoSaving : Top
}

@Composable
private fun Tabs(
    settings: AppSettings,
    library: LibraryStore,
    tools: EditorTools,
    videos: VideoDrafts,
    selection: GallerySelection,
    onView: (Viewed) -> Unit,
    onEdit: (Edited) -> Unit,
    onEditVideo: (EditedVideo) -> Unit,
    onCorrect: (Corrected) -> Unit,
    onCorrectVideo: (Corrected) -> Unit,
    onCorrectMany: (Batch) -> Unit,
    onMerge: (Merged) -> Unit,
    onIntroduction: () -> Unit,
    update: ((AppSettings) -> AppSettings) -> Unit,
) {
    val bar = settings.bottomBar
    val start = bar.tabs.first()
    var current by rememberSaveable { mutableStateOf(start) }
    var page by rememberSaveable { mutableStateOf(SettingsPage.HOME) }
    val saved = rememberSaveableStateHolder()

    val open = { destination: Destination ->
        current = destination
        page = SettingsPage.HOME
    }
    // A tab that is not in the bar was reached from the menu, so back returns there.
    val previous = if (current in bar.tabs) start else BottomBar.PINNED
    BackHandler(enabled = current != start || page != SettingsPage.HOME) {
        if (page != SettingsPage.HOME) page = page.parent else open(previous)
    }

    Column(Modifier.fillMaxSize().background(LocalColors.current.page)) {
        Box(Modifier.weight(1f)) {
            // The old page stays for a moment, which also lets a pressed button finish moving.
            AnimatedContent(Place(current, page), transitionSpec = { pageChange() }, label = "page") { place ->
                saved.SaveableStateProvider("$place") {
                    when (place.destination) {
                        Destination.PHOTO -> GalleryScreen(
                            MediaKind.PHOTO, library, onView, selection, { photos -> onMerge(Merged(photos.map { it.uri })) },
                        ) { photos ->
                            if (photos.size == 1) onCorrect(Corrected(photos[0].uri, photos[0].takenAt))
                            else onCorrectMany(Batch(photos.map { it.uri }, hasPlaces = true))
                        }
                        Destination.VIDEO -> GalleryScreen(MediaKind.VIDEO, library, onView)
                        Destination.MENU -> WithPresets(tools, library, R.string.tab_menu) { onPresets ->
                            MenuScreen(bar, open, onPresets, onEdit, onEditVideo, onCorrect, onCorrectMany, onMerge)
                        }
                        Destination.EXPERT -> ExpertPages(tools, videos, library, onEdit, onEditVideo)
                        Destination.FILTER -> FilterStartScreen(
                            onBack = { open(previous) }.takeIf { current !in bar.tabs }, onEdit,
                        )
                        Destination.SETTINGS -> SettingsPages(place.page, { page = it }, settings, onIntroduction, update)
                        Destination.AUTO -> AutoStartScreen(
                            onBack = { open(previous) }.takeIf { current !in bar.tabs }, onCorrect, onCorrectMany, onCorrectVideo,
                        ) {
                            open(Destination.SETTINGS)
                            page = SettingsPage.AUTO
                        }
                        Destination.RECENT -> RecentScreen(
                            tools.drafts, videos, onBack = { open(previous) }.takeIf { current !in bar.tabs }, onEdit, onEditVideo,
                        )
                    }
                }
            }
        }
        // Picking photos has its own bar at the bottom.
        if (current != Destination.PHOTO || !selection.isOn) BottomBarView(bar, selected = if (current in bar.tabs) current else BottomBar.PINNED, open)
    }
}

@Composable
private fun SettingsPages(
    page: SettingsPage,
    onOpen: (SettingsPage) -> Unit,
    settings: AppSettings,
    onIntroduction: () -> Unit,
    update: ((AppSettings) -> AppSettings) -> Unit,
) {
    val back = { onOpen(SettingsPage.HOME) }
    when (page) {
        SettingsPage.HOME -> SettingsScreen(settings, onOpen, update)
        SettingsPage.AUTO -> AutoSettingsScreen(settings.auto, back) { change -> update { it.copy(auto = change(it.auto)) } }
        SettingsPage.SAVING -> SavingSettingsScreen(settings.saveOptions, back) { options ->
            update { it.copy(saveOptions = options) }
        }
        SettingsPage.BAR -> BarEditScreen(settings.bottomBar, back) { change ->
            update { it.copy(bottomBar = change(it.bottomBar)) }
        }
        SettingsPage.THEME -> ThemeScreen(settings, back, { onOpen(SettingsPage.SCENE_COLORS) }) { mode ->
            update { it.copy(themeMode = mode) }
        }
        SettingsPage.SCENE_COLORS -> SceneColorsScreen(settings.sceneColors, back) { change ->
            update { it.copy(sceneColors = change(it.sceneColors)) }
        }
        SettingsPage.ICON -> IconScreen(settings.icon, back) { choice -> update { it.copy(icon = choice) } }
        SettingsPage.ABOUT -> AboutScreen(settings, back, onIntroduction, onOpen)
        SettingsPage.LICENSES -> LicensesScreen { onOpen(page.parent) }
    }
}

@Composable
private fun BottomBarView(bar: BottomBar, selected: Destination, onSelect: (Destination) -> Unit) {
    val colors = LocalColors.current
    BarTextScale {
        Row(
            Modifier
                .fillMaxWidth()
                .background(colors.bar)
                .drawBehind { drawRect(colors.line, size = Size(size.width, hairline())) }
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                .padding(horizontal = 6.dp)
                .selectableGroup(),
        ) {
            bar.tabs.forEach { tab ->
                val on = tab == selected
                val touch = rememberTouch()
                val color = if (on) colors.tint else colors.muted
                Column(
                    Modifier
                        .weight(1f)
                        .selectable(on, touch.interaction, indication = null, role = Role.Tab) { onSelect(tab) }
                        .pressShade(touch)
                        .shrinks(touch, by = 4.dp)
                        .padding(top = 7.dp, bottom = 7.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(if (on) tab.selectedIcon else tab.icon, size = 28.dp, color = color)
                    Text(
                        stringResource(tab.label),
                        Modifier.padding(top = 2.dp),
                        size = 12.sp, color = color, align = TextAlign.Center, maxLines = 1,
                    )
                }
            }
        }
    }
}
