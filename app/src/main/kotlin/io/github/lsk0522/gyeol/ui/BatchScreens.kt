package io.github.lsk0522.gyeol.ui

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.retain.retain
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.auto.AutoMemory
import io.github.lsk0522.gyeol.auto.AutoTools
import io.github.lsk0522.gyeol.auto.BatchItem
import io.github.lsk0522.gyeol.auto.BatchProgress
import io.github.lsk0522.gyeol.auto.BatchSaver
import io.github.lsk0522.gyeol.auto.BatchSession
import io.github.lsk0522.gyeol.core.AppSettings
import io.github.lsk0522.gyeol.core.auto.Style
import io.github.lsk0522.gyeol.core.edit.Edits
import io.github.lsk0522.gyeol.core.edit.Filter
import io.github.lsk0522.gyeol.core.edit.LookChoice
import io.github.lsk0522.gyeol.core.edit.Part
import io.github.lsk0522.gyeol.core.edit.Preset
import io.github.lsk0522.gyeol.edit.EditorTools
import io.github.lsk0522.gyeol.library.loadPhoto

/** @property hasPlaces whether the photos come from the gallery, where Android asks before telling where they were taken */
data class Batch(val uris: List<Uri>, val hasPlaces: Boolean) {
    companion object {
        val Saver: Saver<Batch?, Any> = listSaver(
            save = { batch -> batch?.let { listOf(it.hasPlaces.toString()) + it.uris.map(Uri::toString) }.orEmpty() },
            restore = { parts -> Batch(parts.drop(1).map { it.toUri() }, parts[0].toBoolean()) },
        )
    }
}

/** Looks through many corrected photos before they are saved together. */
@Composable
internal fun BatchPages(
    batch: Batch,
    tools: AutoTools,
    settings: AppSettings,
    onBack: () -> Unit,
    onSaving: () -> Unit,
    update: ((AppSettings) -> AppSettings) -> Unit,
) {
    val session = retain(batch) { BatchSession(tools, batch.uris, settings.auto) }
    var opened by rememberSaveable { mutableStateOf<Int?>(null) }
    val pages = rememberSaveableStateHolder()
    AnimatedContent(
        opened, Modifier.fillMaxSize().background(LocalColors.current.background),
        transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) }, label = "batch",
    ) { index ->
        if (index == null) {
            pages.SaveableStateProvider("all") {
                Review(
                    session, tools, settings, batch.hasPlaces, onBack, { opened = it },
                ) {
                    // Photos that were set one by one say what the user likes.
                    val decided = if (session.look != null) emptyList()
                    else session.chosen.filter { it.choice.style != null }.mapNotNull(session::plan)
                    update { now ->
                        val auto = decided.fold(now.auto) { auto, plan ->
                            auto.learned(plan.reading.subject, plan.style, plan.strength)
                        }
                        now.copy(auto = auto)
                    }
                    tools.saver.start(session.jobs(), settings.saveOptions)
                    onSaving()
                }
            }
        } else {
            val item = session.items[index]
            val start = item.choice.copy(style = item.choice.style ?: session.style)
            AutoScreen(
                rememberAutoSession(Corrected(item.uri), tools, settings, AutoMemory(start)), settings, R.string.batch_title,
                AutoEnd.Use {
                    // Only what differs from the others is this photo's own.
                    item.choice = if (it.style == session.style) it.copy(style = null) else it
                    opened = null
                },
                onBack = { opened = null },
            )
        }
    }
}

@Composable
private fun Review(
    session: BatchSession, tools: AutoTools, settings: AppSettings, hasPlaces: Boolean,
    onBack: () -> Unit, onOpen: (Int) -> Unit, onSave: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val colors = LocalColors.current
    val grid = rememberLazyGridState()
    val request = rememberSaveRequest(hasPlaces && settings.saveOptions.keepLocation, notifies = true, save = onSave)
    val context = LocalContext.current
    var choosesLook by rememberSaveable { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().windowInsetsPadding(
            WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
        ),
    ) {
        TopBar(
            stringResource(R.string.batch_title), start = { BackKey(onBack, if (hasPlaces) R.string.tab_photo else R.string.back) },
            hasContentUnder = { grid.canScrollBackward },
        )
        LazyVerticalGrid(
            GridCells.Adaptive(150.dp), Modifier.weight(1f).fillMaxWidth(), grid,
            contentPadding = PaddingValues(start = SideSpace, end = SideSpace, top = 6.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                val look = session.look
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    BarTextScale {
                        // The place in the list, because "no style" is one of the choices.
                        val styles = listOf(null) + Style.entries
                        Segments(
                            styles.indices.toList(), if (look == null) styles.indexOf(session.style) else null,
                            { stringResource(styles[it]?.shortLabel ?: R.string.batch_each) }, fills = true,
                            onSelect = { session.choose(styles[it]) },
                        )
                    }
                    TextKey(
                        if (look == null) stringResource(R.string.batch_same) else stringResource(R.string.batch_same_change, look.name),
                        { choosesLook = true },
                    )
                }
            }
            itemsIndexed(session.items, key = { _, item -> item.uri.toString() }) { index, item ->
                Photo(session, item, index + 1, settings) { onOpen(index) }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    stringResource(if (session.look == null) R.string.batch_note else R.string.batch_same_note), Modifier.padding(top = 8.dp),
                    size = 13.5.sp, color = colors.muted, align = TextAlign.Center,
                )
            }
        }
        BottomAction {
            if (request.isDenied) {
                Message(stringResource(R.string.save_failed_permission))
                TextKey(stringResource(R.string.library_settings), context::openAppSettings)
            }
            val total = session.items.size
            val count = session.chosen.size
            MainKey(
                when {
                    session.read < total -> stringResource(R.string.batch_reading, session.read, total)
                    count == 0 -> stringResource(R.string.batch_nothing)
                    else -> pluralStringResource(R.plurals.batch_save, count, count)
                },
                request.start, enabled = session.read == total && count > 0,
            )
        }
    }
    Sheet(choosesLook, { choosesLook = false }) {
        LooksPage(tools.editor, session.look, { choosesLook = false }) {
            session.use(it)
            choosesLook = false
        }
    }
}

/** The user's own edits and the filters, to give all photos the same. */
@Composable
private fun LooksPage(tools: EditorTools, chosen: Preset?, onClose: () -> Unit, onChoose: (Preset) -> Unit) = SheetPage(
    stringResource(R.string.batch_same_title), { SheetBar(it, end = { TextKey(stringResource(R.string.edit_cancel), onClose) }) },
) {
    val presets by tools.presets.presets.collectAsState()
    val copied = tools.copied?.let { Preset.of(stringResource(R.string.batch_copied), it, Part.Usual) }
    val own = listOfNotNull(copied) + presets?.all.orEmpty().mapIndexed { index, preset -> preset.copy(name = preset.shownName(index)) }
    val filters = Filter.entries.map { Preset(stringResource(it.label), Edits().withFilter(LookChoice(it.id)), setOf(Part.FILTER)) }
    GroupTitle(stringResource(R.string.batch_own), first = true)
    if (own.isEmpty()) GroupNote(stringResource(R.string.batch_own_none)) else Looks(own, chosen, onChoose)
    GroupTitle(stringResource(R.string.tab_filter))
    Looks(filters, chosen, onChoose)
}

@Composable
private fun Looks(looks: List<Preset>, chosen: Preset?, onChoose: (Preset) -> Unit) = Group(Modifier.selectableGroup()) {
    looks.forEachIndexed { index, look ->
        if (index > 0) Divider(start = SideSpace)
        val touch = rememberTouch()
        val on = look == chosen
        ListRow(
            look.name,
            Modifier.selectable(on, touch.interaction, null, role = Role.RadioButton) { onChoose(look) }.pressedRow(touch),
        ) { if (on) Icon(R.drawable.ic_check, size = 20.dp, color = LocalColors.current.tint) }
    }
}

/** The place at the bottom of a screen for the main thing to do on it. */
@Composable
internal fun BottomAction(content: @Composable () -> Unit) {
    val colors = LocalColors.current
    Box(
        Modifier
            .fillMaxWidth()
            .background(colors.background)
            .drawBehind { drawRect(colors.line, size = Size(size.width, hairline())) }
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
            .padding(horizontal = SideSpace, vertical = 10.dp),
        Alignment.Center,
    ) {
        Column(Modifier.widthIn(max = 600.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) { content() }
    }
}

@Composable
private fun Photo(session: BatchSession, item: BatchItem, number: Int, settings: AppSettings, onOpen: () -> Unit) {
    val colors = LocalColors.current
    val touch = rememberTouch()
    val plan = session.plan(item)
    val look = session.look
    val edits = session.edits(item)
    val picture by produceState<Bitmap?>(null, item, edits) { edits?.let { value = session.picture(item, it) } }
    val words = when {
        item.isUnreadable -> stringResource(R.string.batch_unreadable)
        item.isLeftOut -> stringResource(R.string.batch_left_out)
        look != null -> look.name
        plan == null -> stringResource(R.string.auto_reading)
        else -> stringResource(plan.style.label)
    }
    val description = stringResource(R.string.batch_photo, number, words)
    Column {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1.1f)
                .touchable(touch, enabled = plan != null && look == null, onClick = onOpen)
                .shrinks(touch, by = 3.dp)
                .alpha(if (item.isLeftOut || item.isUnreadable) 0.35f else 1f)
                .clip(RoundedCornerShape(8.dp))
                .background(colors.field)
                .semantics { contentDescription = description },
        ) {
            picture?.let {
                Image(remember(it) { it.asImageBitmap() }, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
            if (plan != null && look == null) {
                Row(
                    Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f))))
                        .padding(start = 9.dp, end = 9.dp, top = 16.dp, bottom = 7.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // Always on a dark ground, whatever the mode.
                    SceneDot(settings.sceneColors.accent(plan.reading.scene, dark = true).fill.toColor(), 9.dp)
                    Text(stringResource(plan.reading.subject.label), size = 14.sp, color = Color.White, maxLines = 1)
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                words, Modifier.weight(1f), size = 15.sp, maxLines = 1,
                color = if (item.isLeftOut || item.isUnreadable) colors.muted else colors.ink,
            )
            if (!item.isUnreadable) {
                // The cross itself ends where the photo does.
                BareKey({ item.isLeftOut = !item.isLeftOut }, Modifier.offset(x = 13.dp)) {
                    Icon(
                        if (item.isLeftOut) R.drawable.ic_arrow_counter_clockwise else R.drawable.ic_x,
                        size = 21.dp, color = colors.tint,
                        description = stringResource(
                            if (item.isLeftOut) R.string.batch_take_back else R.string.batch_leave_out, number,
                        ),
                    )
                }
            } else {
                Spacer(Modifier.height(48.dp))
            }
        }
    }
}

/** How far saving many photos has come, and later how it ended. */
@Composable
internal fun BatchSavingScreen(saver: BatchSaver) {
    BackHandler(onBack = saver::hide)
    val colors = LocalColors.current
    val now by saver.progress.collectAsState()
    // What was there last stays while the screen fades.
    var last by remember { mutableStateOf<BatchProgress?>(null) }
    val progress = now?.also { last = it } ?: last ?: return
    Column(
        Modifier.fillMaxSize().windowInsetsPadding(
            WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
        ),
    ) {
        TopBar(stringResource(R.string.batch_title), start = { BackKey(saver::hide, R.string.back) })
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Stack(progress)
            val title = when {
                progress.wasStopped -> stringResource(R.string.batch_stopped)
                progress.isFinished -> pluralStringResource(R.plurals.batch_saved, progress.saved, progress.saved)
                else -> stringResource(R.string.batch_saving, progress.total, progress.done + 1)
            }
            Text(
                title, Modifier.semantics {
                    heading()
                    liveRegion = LiveRegionMode.Polite
                },
                size = 21.sp, weight = FontWeight.Bold, align = TextAlign.Center,
            )
            if (!progress.isFinished) {
                Spacer(
                    Modifier
                        .padding(vertical = 18.dp)
                        .widthIn(max = 420.dp)
                        .fillMaxWidth()
                        .height(4.dp)
                        .semantics { progressBarRangeInfo = ProgressBarRangeInfo(progress.whole, 0f..1f) }
                        .drawBehind {
                            val round = CornerRadius(size.height / 2)
                            drawRoundRect(colors.faint, cornerRadius = round)
                            drawRoundRect(colors.tint, size = Size(size.width * progress.whole, size.height), cornerRadius = round)
                        },
                )
            } else {
                Spacer(Modifier.height(12.dp))
            }
            val notes = buildList {
                if (progress.wasStopped) add(pluralStringResource(R.plurals.batch_saved, progress.saved, progress.saved))
                if (progress.failed > 0) add(pluralStringResource(R.plurals.batch_failed, progress.failed, progress.failed))
                add(stringResource(if (progress.isFinished) R.string.batch_saved_note else R.string.batch_note_originals))
                if (!progress.isFinished) add(stringResource(R.string.batch_note_background))
            }
            notes.forEach {
                Text(it, Modifier.padding(bottom = 6.dp), size = 14.5.sp, color = colors.muted, align = TextAlign.Center)
            }
        }
        BottomAction {
            if (progress.isFinished) MainKey(stringResource(R.string.auto_saved_done), saver::hide)
            else TextKey(stringResource(R.string.batch_stop), saver::stop)
        }
    }
}

/** The photo being saved on top of the next ones. */
@Composable
private fun Stack(progress: BatchProgress) {
    val resolver = LocalContext.current.contentResolver
    val colors = LocalColors.current
    // At the end the last photo stays to look at.
    var shown by remember { mutableStateOf<List<Uri>>(emptyList()) }
    if (progress.waiting.isNotEmpty()) shown = progress.waiting.take(3).map { it.uri }
    Box(Modifier.padding(top = 24.dp, bottom = 40.dp).size(220.dp)) {
        shown.asReversed().forEachIndexed { index, uri ->
            val place = shown.lastIndex - index
            val picture by produceState<Bitmap?>(null, uri) { value = resolver.loadPhoto(uri, STACK_EDGE) }
            Box(
                Modifier
                    .fillMaxSize()
                    .rotate(if (place == 0) 0f else if (place == 1) -5f else 7f)
                    .border(3.dp, colors.background, RoundedCornerShape(10.dp))
                    .padding(2.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.field),
            ) {
                picture?.let {
                    Image(remember(it) { it.asImageBitmap() }, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                }
            }
        }
    }
}

private const val STACK_EDGE = 512
