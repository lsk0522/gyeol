package io.github.lsk0522.gyeol.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.auto.AutoSession
import io.github.lsk0522.gyeol.core.AppSettings
import io.github.lsk0522.gyeol.core.Scene
import io.github.lsk0522.gyeol.core.SceneColors
import io.github.lsk0522.gyeol.core.auto.Choice
import io.github.lsk0522.gyeol.core.auto.LightProblems
import io.github.lsk0522.gyeol.core.auto.Plan
import io.github.lsk0522.gyeol.core.auto.Problem
import io.github.lsk0522.gyeol.core.auto.Style
import io.github.lsk0522.gyeol.core.auto.Subject
import io.github.lsk0522.gyeol.core.auto.Taste
import io.github.lsk0522.gyeol.core.edit.Edits
import io.github.lsk0522.gyeol.edit.SaveState

/**
 * A photo to correct automatically.
 *
 * @property takenAt null for a file that was picked
 */
data class Corrected(val uri: Uri, val takenAt: Long? = null) {
    companion object {
        val Saver: Saver<Corrected?, Any> = listSaver(
            save = { corrected -> corrected?.let { listOf(it.uri.toString(), it.takenAt) }.orEmpty() },
            restore = { (uri, takenAt) -> Corrected((uri as String).toUri(), takenAt as Long?) },
        )
    }
}

/** What can be done with a corrected photo. */
internal sealed interface AutoEnd {
    /**
     * @property onEdit opens the editor with these edits to go on from
     * @property onLearn called with what the user decided to save
     */
    class Save(
        val hasPlace: Boolean, val onEdit: (Edits) -> Unit, val onLearn: (Plan) -> Unit, val onFinish: () -> Unit,
    ) : AutoEnd

    /** For one of many photos, which are saved together later. */
    class Use(val onUse: (Choice) -> Unit) : AutoEnd
}

/** One photo with its automatic correction, and the ways to change it. */
@Composable
internal fun AutoScreen(
    session: AutoSession, settings: AppSettings, @StringRes backTo: Int, end: AutoEnd, onBack: () -> Unit,
) {
    var explains by rememberSaveable { mutableStateOf(false) }
    BackHandler { if (explains) explains = false else onBack() }
    val plan = session.plan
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
                    end = {
                        if (session.memory.choosing) {
                            TextKey(
                                stringResource(R.string.auto_reset), { session.choose(Choice()) },
                                enabled = session.choice != Choice() && session.saveState !is SaveState.Working,
                            )
                        }
                    },
                )
                BoxWithConstraints(Modifier.weight(1f)) {
                    val controls = @Composable { modifier: Modifier ->
                        Column(
                            modifier
                                .verticalScroll(rememberScrollState())
                                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
                                .padding(bottom = 6.dp),
                        ) { Controls(session, settings, end) { explains = true } }
                    }
                    if (maxWidth > maxHeight) {
                        Row(Modifier.fillMaxSize()) {
                            Photo(session, Modifier.weight(1f).fillMaxHeight())
                            controls(Modifier.width(380.dp).fillMaxHeight())
                        }
                    } else {
                        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                            Photo(session, Modifier.weight(1f).fillMaxWidth())
                            controls(Modifier.widthIn(max = 600.dp).heightIn(max = this@BoxWithConstraints.maxHeight * 0.62f))
                        }
                    }
                }
            }
            Reasons(explains && plan != null, plan, session, settings.sceneColors) { explains = false }
        }
    }
}

/** Everything that can be pressed takes on the colour of the scene. */
@Composable
internal fun SceneTint(scene: Scene?, sceneColors: SceneColors, content: @Composable () -> Unit) {
    val colors = LocalColors.current
    val accent = scene?.let { sceneColors.accent(it, colors.isDark) }
    val tint by animateColorAsState(accent?.fill?.toColor() ?: colors.tint, tween(260), label = "tint")
    val onTint = accent?.content?.toColor() ?: colors.onTint
    CompositionLocalProvider(LocalColors provides colors.copy(tint = tint, onTint = onTint), content = content)
}

@Composable
private fun Photo(session: AutoSession, modifier: Modifier) {
    val colors = LocalColors.current
    Box(modifier.background(if (colors.isDark) colors.bar else colors.page), contentAlignment = Alignment.Center) {
        val comparison = session.comparison
        val problem = if (session.isUnreadable) R.string.viewer_failed else R.string.edit_failed.takeIf { session.hasFailed }
        when {
            problem != null -> Text(stringResource(problem), Modifier.padding(24.dp), color = colors.muted, align = TextAlign.Center)
            comparison == null -> Unit
            session.facts == null -> Image(
                remember(comparison) { comparison.before.asImageBitmap() }, stringResource(R.string.viewer_photo),
                Modifier.fillMaxSize(), contentScale = ContentScale.Fit,
            )
            else -> CompareView(comparison, Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun Controls(session: AutoSession, settings: AppSettings, end: AutoEnd, onExplain: () -> Unit) {
    if (session.isUnreadable) return
    val plan = session.plan
    val choosing = session.memory.choosing
    val isBusy = session.saveState is SaveState.Working
    if (settings.auto.usesAi || !choosing) {
        Findings(plan, onExplain)
    } else {
        Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
            Text(
                stringResource(R.string.auto_ask), Modifier.padding(horizontal = SideSpace).semantics { heading() },
                weight = FontWeight.SemiBold,
            )
            Text(
                stringResource(R.string.auto_ask_detail), Modifier.padding(horizontal = SideSpace),
                size = 14.sp, color = LocalColors.current.muted,
            )
            Row(
                Modifier.horizontalScroll(rememberScrollState()).selectableGroup()
                    .padding(horizontal = SideSpace, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Subjects(session.choice.subject, settings.sceneColors) {
                    // Pressing it again takes the answer back.
                    session.choose(session.choice.copy(subject = it.takeIf { it != session.choice.subject }))
                }
            }
        }
    }
    Line()
    if (choosing) {
        Row(
            Modifier.fillMaxWidth().selectableGroup().padding(start = SideSpace, end = SideSpace, top = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Style.entries.forEach { style ->
                Sample(session, style, on = style == plan?.style, enabled = plan != null && !isBusy, Modifier.weight(1f)) {
                    session.choose(session.choice.copy(style = style))
                }
            }
        }
        if (plan != null) {
            Column(Modifier.padding(horizontal = SideSpace)) {
                ValueSlider(
                    stringResource(R.string.auto_strength), plan.strength, 0..100, Taste.DEFAULT_STRENGTH, "${plan.strength}",
                    // While saving, what is being saved stays on screen.
                    { session.choose(session.choice.copy(strength = it)) }, {}, origin = 0,
                )
            }
        }
    } else if (plan != null && (isBusy || session.isSaved)) {
        Applied(plan, isBusy, session::showStyles)
    }
    Column(
        Modifier.fillMaxWidth().padding(start = SideSpace, end = SideSpace, top = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        when (end) {
            is AutoEnd.Use -> MainKey(
                stringResource(R.string.auto_use), { end.onUse(session.choice) }, Modifier.padding(bottom = 12.dp),
                enabled = plan != null,
            )
            is AutoEnd.Save -> Saving(session, settings, end)
        }
    }
}

@Composable
private fun Line() {
    val line = LocalColors.current.line
    Spacer(Modifier.fillMaxWidth().drawBehind { drawRect(line, size = Size(size.width, hairline())) })
}

/** What the app saw, in two lines. */
@Composable
private fun Findings(plan: Plan?, onExplain: () -> Unit) {
    val colors = LocalColors.current
    Row(
        Modifier.fillMaxWidth().padding(start = SideSpace, end = SideSpace, top = 8.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SceneDot(if (plan == null) colors.faint else colors.tint)
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
            Text(if (plan == null) stringResource(R.string.auto_reading) else headline(plan), weight = FontWeight.SemiBold)
            Text(
                if (plan == null) stringResource(R.string.auto_reading_detail) else summary(plan),
                size = 14.sp, color = colors.muted,
            )
        }
        TextKey(stringResource(R.string.auto_change), onExplain, enabled = plan != null)
    }
}

/** A style with the photo as it would look. */
@Composable
private fun Sample(
    session: AutoSession, style: Style, on: Boolean, enabled: Boolean, modifier: Modifier, onSelect: () -> Unit,
) {
    val colors = LocalColors.current
    val touch = rememberTouch()
    Column(
        modifier
            .selectable(on, touch.interaction, null, enabled, Role.RadioButton, onSelect)
            .shrinks(touch, by = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1.36f)
                .border(2.dp, if (on) colors.tint else Color.Transparent, RoundedCornerShape(9.dp))
                .padding(4.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(colors.field)
                .pressShade(touch),
        ) {
            session.samples[style]?.let {
                Image(remember(it) { it.asImageBitmap() }, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
        }
        Text(
            stringResource(style.label), Modifier.padding(top = 4.dp),
            size = 14.sp, weight = if (on) FontWeight.SemiBold else FontWeight.Normal,
            color = if (on) colors.tint else colors.ink, align = TextAlign.Center, maxLines = 2,
        )
    }
}

/** Says what the app did by itself. */
@Composable
private fun Applied(plan: Plan, isBusy: Boolean, onOthers: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = SideSpace, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!isBusy) Icon(R.drawable.ic_check_circle_fill, size = 23.dp, color = LocalColors.current.tint)
        Text(
            stringResource(if (isBusy) R.string.auto_applying else R.string.auto_applied, stringResource(plan.style.label)),
            Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
            size = 16.sp,
        )
        if (!isBusy) TextKey(stringResource(R.string.auto_others), onOthers)
    }
}

@Composable
private fun Saving(session: AutoSession, settings: AppSettings, end: AutoEnd.Save) {
    val context = LocalContext.current
    val state = session.saveState
    val plan = session.plan
    val choosing = session.memory.choosing
    val request = rememberSaveRequest(end.hasPlace && settings.saveOptions.keepLocation) {
        // What the app chose by itself says nothing about the user.
        val isDecided = session.memory.choosing
        session.save(settings.saveOptions) { if (isDecided) end.onLearn(it) }
    }
    if (!choosing && plan != null && session.memory.saved == null) {
        LaunchedEffect(session) { if (session.saveState == SaveState.Idle && !request.isDenied) request.start() }
    }
    val edit = @Composable {
        TextKey(stringResource(R.string.auto_edit), { plan?.let { end.onEdit(it.edits) } }, enabled = plan != null)
    }
    when {
        state is SaveState.Working -> {
            Progress(state.progress)
            TextKey(stringResource(R.string.save_cancel), session::undoSave)
        }
        session.isSaved && choosing -> {
            Message(stringResource(R.string.save_done), isGood = true)
            MainKey(stringResource(R.string.auto_saved_done), end.onFinish)
            TextKey(stringResource(R.string.auto_undo_save), session::undoSave)
        }
        session.isSaved -> {
            val colors = LocalColors.current
            MainKey(
                stringResource(R.string.auto_undo_save), session::undoSave, tone = Tone(colors.field, colors.ink),
            )
            edit()
        }
        else -> {
            if (request.isDenied) Message(stringResource(R.string.save_failed_permission))
            if (state is SaveState.Failed) Message(stringResource(state.problem.message))
            val replaces = session.memory.saved?.isAutomatic == true
            MainKey(
                stringResource(if (replaces) R.string.auto_save_instead else R.string.auto_save), request.start,
                enabled = plan != null && !session.hasFailed,
            )
            if (request.isDenied) TextKey(stringResource(R.string.library_settings), context::openAppSettings) else edit()
        }
    }
}

/** What a photo can be of, each with the colour of its scene. */
@Composable
private fun Subjects(selected: Subject?, sceneColors: SceneColors, onSelect: (Subject) -> Unit) {
    val colors = LocalColors.current
    Subject.entries.forEach { subject ->
        val on = subject == selected
        val touch = rememberTouch()
        Row(
            Modifier
                .selectable(on, touch.interaction, null, role = Role.RadioButton) { onSelect(subject) }
                .shrinks(touch)
                .clip(RoundedCornerShape(9.dp))
                .background(if (on) colors.tint else colors.field)
                .pressShade(touch)
                .heightIn(min = 40.dp)
                .padding(horizontal = 13.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SceneDot(if (on) colors.onTint else sceneColors.accent(subject.scene, colors.isDark).fill.toColor(), 9.dp)
            Text(
                stringResource(subject.label),
                size = 15.5.sp, weight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                color = if (on) colors.onTint else colors.ink, maxLines = 1,
            )
        }
    }
}

/** Slides up from below and says what the app saw and did, and lets the user set it right. */
@Composable
private fun Reasons(
    isOpen: Boolean, plan: Plan?, session: AutoSession, sceneColors: SceneColors, onClose: () -> Unit,
) {
    val colors = LocalColors.current
    val close = stringResource(R.string.auto_why_done)
    AnimatedVisibility(isOpen, enter = fadeIn(tween(180)), exit = fadeOut(tween(180))) {
        Spacer(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.42f))
                .clickable(remember { MutableInteractionSource() }, null, onClickLabel = close, onClick = onClose),
        )
    }
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(
            isOpen, enter = slideInVertically(tween(260)) { it }, exit = slideOutVertically(tween(200)) { it },
        ) {
            val title = stringResource(R.string.auto_why)
            Column(
                Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxWidth()
                    .heightIn(max = this@BoxWithConstraints.maxHeight * 0.86f)
                    .clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp))
                    .background(if (colors.isDark) colors.cell else colors.background)
                    // Keeps touches from reaching what is behind.
                    .clickable(remember { MutableInteractionSource() }, null, enabled = false) {}
                    .semantics { paneTitle = title }
                    .verticalScroll(rememberScrollState())
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                    .padding(start = SideSpace, end = SideSpace, bottom = 12.dp),
            ) {
                Row(Modifier.fillMaxWidth().heightIn(min = 54.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(title, Modifier.weight(1f).semantics { heading() }, weight = FontWeight.SemiBold)
                    TextKey(close, onClose)
                }
                if (plan != null) ReasonsContent(plan, session, sceneColors)
            }
        }
    }
}

@Composable
private fun ReasonsContent(plan: Plan, session: AutoSession, sceneColors: SceneColors) {
    val colors = LocalColors.current
    val choice = session.choice
    SheetTitle(R.string.auto_scene)
    FlowRow(
        Modifier.selectableGroup().padding(bottom = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
    ) { Subjects(plan.reading.subject, sceneColors) { session.choose(choice.copy(subject = it)) } }

    SheetTitle(R.string.auto_found)
    if (plan.reading.findings.isEmpty()) {
        Text(stringResource(R.string.auto_found_none), Modifier.padding(vertical = 8.dp))
    }
    plan.reading.findings.forEach { finding ->
        Row(
            Modifier.fillMaxWidth().padding(vertical = 9.dp).semantics(mergeDescendants = true) {},
            horizontalArrangement = Arrangement.spacedBy(13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(finding.problem.text.icon, color = colors.tint)
            Column(Modifier.weight(1f)) {
                Text(stringResource(finding.problem.text.title))
                Text(reason(finding), size = 13.5.sp, color = colors.muted)
            }
            Text(
                answer(plan, finding.problem) ?: stringResource(R.string.auto_left),
                Modifier.widthIn(max = 130.dp), size = 15.sp, color = colors.muted, align = TextAlign.End,
            )
        }
        Line()
    }
    if (choice.keep.light || plan.reading.findings.any { it.problem in LightProblems }) {
        Question(
            R.string.auto_wrong_light, if (choice.keep.light) R.string.auto_fix_light else R.string.auto_keep_light,
        ) { session.choose(choice.copy(keep = choice.keep.copy(light = !choice.keep.light))) }
    }
    if (plan.reading.has(Problem.TILTED)) {
        Question(
            R.string.auto_wrong_tilt, if (choice.keep.tilt) R.string.auto_fix_tilt else R.string.auto_keep_tilt,
        ) { session.choose(choice.copy(keep = choice.keep.copy(tilt = !choice.keep.tilt))) }
    }
}

@Composable
private fun SheetTitle(@StringRes title: Int) = Text(
    stringResource(title), Modifier.padding(top = 4.dp, bottom = 9.dp).semantics { heading() },
    size = 14.sp, color = LocalColors.current.muted,
)

@Composable
private fun Question(@StringRes question: Int, @StringRes answer: Int, onClick: () -> Unit) {
    Column(Modifier.padding(top = 12.dp)) {
        Text(stringResource(question), size = 15.sp, color = LocalColors.current.muted)
        TextKey(stringResource(answer), onClick)
    }
}
