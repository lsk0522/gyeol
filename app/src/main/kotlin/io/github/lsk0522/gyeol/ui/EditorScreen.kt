package io.github.lsk0522.gyeol.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.edit.Adjustment
import io.github.lsk0522.gyeol.core.edit.Edits
import io.github.lsk0522.gyeol.core.edit.Presets
import io.github.lsk0522.gyeol.core.edit.ToolList
import io.github.lsk0522.gyeol.core.edit.WhiteBalance
import io.github.lsk0522.gyeol.edit.EditTarget
import io.github.lsk0522.gyeol.edit.EditorSession
import io.github.lsk0522.gyeol.edit.PhotoSession
import io.github.lsk0522.gyeol.library.EditablePhoto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One photo with everything that can be changed about it. */
@Composable
internal fun EditorScreen(
    session: PhotoSession,
    state: EditorState,
    tools: ToolList,
    @StringRes backTo: Int,
    onBack: () -> Unit,
    onOpen: (EditorPage) -> Unit,
) {
    BackHandler(onBack = onBack)
    val photo = session.photo

    val preview = @Composable { modifier: Modifier ->
        EditorPreview(
            session, state,
            onForget = {
                session.forget()
                onBack()
            },
            modifier,
        )
    }
    val controls = @Composable { panelModifier: Modifier ->
        val tabs = @Composable { PanelTabs(session, state) { onOpen(EditorPage.TOOLS) } }
        if (state.group == ToolGroup.MASK) MaskHeader(session, state, tabs) else tabs()
        Column(panelModifier) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                // Each panel starts at its top.
                if (photo != null) key(state.panel) { PanelContent(session, photo, state, tools, onOpen) }
            }
            when (state.panel) {
                Panel.MIX -> RubRow(state)
                Panel.WARP -> FillRow(session)
                Panel.BLUR -> DepthRow(state)
                Panel.MASK_AREA -> MaskSwitch(session, state)
                Panel.ERASE_OBJECT -> ObjectKeys(session, state)
                Panel.HEAL, Panel.CLONE -> PatchKeys(session, state)
                Panel.BLEMISH -> SpotCount(session)
                Panel.PEOPLE -> PeopleKeys(session, state)
                else -> Unit
            }
        }
        GroupBar(state.group, state::open)
    }
    Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalExplain provides state::explain) {
            EditorFrame(session, state, backTo, onBack, onOpen, preview, controls)
        }
        if (photo != null) EditorSheets(session, state)
    }
}

@Composable
private fun EditorFrame(
    session: PhotoSession, state: EditorState, @StringRes backTo: Int, onBack: () -> Unit, onOpen: (EditorPage) -> Unit,
    preview: @Composable (Modifier) -> Unit, controls: @Composable (Modifier) -> Unit,
) {
    val photo = session.photo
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
            end = { TextKey(stringResource(R.string.edit_save), { onOpen(EditorPage.SAVE) }, enabled = photo != null) },
        ) {
            StepKey(R.drawable.ic_arrow_u_up_left, R.string.edit_undo, session.history.canUndo, session::undo)
            StepKey(R.drawable.ic_arrow_u_up_right, R.string.edit_redo, session.history.canRedo, session::redo)
            StepKey(R.drawable.ic_clock_counter_clockwise, R.string.edit_history, photo != null) {
                session.commit()
                state.open(SheetKind.HISTORY)
            }
            StepKey(R.drawable.ic_magnifying_glass, R.string.find_tool, photo != null) { onOpen(EditorPage.FIND) }
        }
        BoxWithConstraints(Modifier.weight(1f)) {
            if (maxWidth > maxHeight) {
                Row(Modifier.fillMaxSize()) {
                    preview(Modifier.weight(1f).fillMaxHeight())
                    Column(Modifier.width(380.dp).fillMaxHeight()) { controls(Modifier.weight(1f)) }
                }
            } else {
                // The photo never loses more than half the screen.
                val height = minOf(state.panel.height, maxHeight * 0.45f)
                Column(Modifier.fillMaxSize()) {
                    preview(Modifier.weight(1f).fillMaxWidth())
                    controls(Modifier.height(height))
                }
            }
        }
    }
}

@Composable
internal fun StepKey(@DrawableRes icon: Int, @StringRes name: Int, enabled: Boolean, onClick: () -> Unit) {
    BareKey(onClick, Modifier.width(48.dp), enabled) {
        Icon(icon, color = LocalColors.current.tint, description = stringResource(name))
    }
}

/** The panels of a group, next to the way back to how it was. */
@Composable
internal fun PanelTabs(
    session: EditorSession, state: EditorState, reset: @Composable () -> Unit = { ResetKey(session, state) }, onPickTools: () -> Unit,
) {
    val colors = LocalColors.current
    BarTextScale {
        var width by remember { mutableIntStateOf(0) }
        Row(
            Modifier
                .fillMaxWidth()
                .height(48.dp)
                .drawBehind { drawRect(colors.line, size = Size(size.width, hairline())) }
                .padding(end = SideSpace),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(Modifier.weight(1f).onSizeChanged { width = it.width }.scrollsSideways().padding(start = 5.dp).selectableGroup()) {
                state.group.panelsFor(session.isVideo).forEach { panel ->
                    val on = panel == state.panel
                    val requester = remember { BringIntoViewRequester() }
                    // The key next to the tabs is not always equally wide.
                    if (on) LaunchedEffect(width) { requester.bringIntoView() }
                    Box(Modifier.bringIntoViewRequester(requester)) {
                        TabKey(stringResource(panel.label), on) { state.open(panel) }
                    }
                }
            }
            when (state.panel) {
                Panel.PRESETS -> {
                    val presets by session.tools.presets.presets.collectAsStateWithLifecycle()
                    Text(
                        stringResource(R.string.preset_count, presets?.all?.size ?: 0, Presets.LIMIT),
                        Modifier.padding(start = 8.dp), size = 16.sp, color = colors.muted,
                    )
                }
                Panel.MINE -> TextKey(stringResource(R.string.tools_pick), onPickTools, Modifier.padding(start = 8.dp))
                Panel.MASK_AREA ->
                    TextKey(stringResource(R.string.mask_more), { state.open(SheetKind.MASK) }, Modifier.padding(start = 8.dp))
                else -> reset()
            }
        }
    }
}

/** Takes everything back that the open panel did. */
@Composable
private fun ResetKey(session: EditorSession, state: EditorState) {
    val target = if (state.group != ToolGroup.MASK) session else MaskTarget(session, state.places.placeOf(session.edits))
    val reset = state.panel.reset(target.edits)
    TextKey(
        stringResource(R.string.edit_reset), { target.apply(reset) },
        Modifier.padding(start = 8.dp), enabled = session.photo != null && reset != target.edits,
    )
}

/** Follows the finger to the sides when there is more than fits. */
@Composable
internal fun Modifier.scrollsSideways(): Modifier = horizontalScroll(rememberScrollState())

@Composable
private fun TabKey(name: String, on: Boolean, onClick: () -> Unit) =
    ChoiceWord(name, on, LocalColors.current.tint, 48.dp, onClick)

/** One of the short words of a [WordRow]. */
@Composable
internal fun WordKey(name: String, on: Boolean, onClick: () -> Unit) =
    ChoiceWord(name, on, LocalColors.current.ink, 40.dp, onClick)

@Composable
private fun ChoiceWord(name: String, on: Boolean, color: Color, height: Dp, onClick: () -> Unit) {
    val touch = rememberTouch()
    Box(
        Modifier
            .selectable(on, touch.interaction, indication = null, role = Role.Tab, onClick = onClick)
            .fades(touch)
            .shrinks(touch)
            .heightIn(min = height)
            .padding(horizontal = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            name,
            size = 16.sp,
            weight = if (on) FontWeight.SemiBold else FontWeight.Normal,
            color = if (on) color else LocalColors.current.muted,
            maxLines = 1,
        )
    }
}

/** Keeps what is inside away from the sides of the screen. */
@Composable
internal fun Padded(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().padding(horizontal = SideSpace), content = content)

/** The slider for one value of the photo. */
@Composable
internal fun EditSlider(
    session: EditTarget, adjustment: Adjustment, name: String = stringResource(adjustment.label),
) {
    val explain = LocalExplain.current
    AdjustSlider(
        name, adjustment, session.edits[adjustment],
        { session.change(session.edits.with(adjustment, it)) }, session::commit,
        onExplain = { explain(adjustment) },
    )
}

/** Tells what a value does, for the one whose name is held. */
internal val LocalExplain = staticCompositionLocalOf<(Adjustment) -> Unit> { {} }

@Composable
internal fun PanelContent(
    session: EditorSession, photo: EditablePhoto, state: EditorState, tools: ToolList, onOpen: (EditorPage) -> Unit,
) {
    val panel = state.panel
    val ai = LocalAi.current
    val histogram = @Composable { session.preview?.histogram?.collectAsState()?.value }
    when (panel) {
        Panel.FILTERS -> FilterPanel(session)
        Panel.PRESETS -> PresetPanel(session, state)
        Panel.MINE -> MyToolsPanel(session, tools)
        Panel.CURVE -> Padded {
            CurveEditor(session.edits.curves, histogram(), { session.change(session.edits.with(it)) }, session::commit)
        }
        Panel.ZONES -> Padded {
            ZoneGraph(session.edits, histogram())
            panel.adjustments.forEach { EditSlider(session, it) }
        }
        Panel.COLOR -> Padded {
            BalanceRow(session, photo, state)
            panel.adjustments.forEach { EditSlider(session, it) }
        }
        Panel.MIX -> MixPanel(session, state)
        Panel.PICK -> PickPanel(session, state)
        Panel.GRADE -> GradePanel(session, state)
        Panel.MONO -> MonoPanel(session)
        Panel.PROFILE -> ProfilePanel(session, state)
        Panel.GLOW -> GlowPanel(session)
        Panel.CROP -> FramePanel(session, photo)
        Panel.WARP -> WarpPanel(session) { onOpen(EditorPage.GUIDES) }
        Panel.LENS -> LensPanel(session, state)
        Panel.RESTORE -> RestorePanel(session, state, photo)
        Panel.HDR -> HdrPanel(session)
        Panel.BLUR -> BlurPanel(session, state)
        Panel.MASK_AREA, Panel.MASK_LIGHT, Panel.MASK_CURVE, Panel.MASK_COLOR, Panel.MASK_GRADE, Panel.MASK_EFFECT, Panel.MASK_DETAIL,
        -> MaskPanel(session, state, histogram)
        Panel.ERASE_OBJECT -> ObjectPanel(session, state)
        Panel.HEAL, Panel.CLONE -> PatchPanel(session, state)
        Panel.BLEMISH -> BlemishPanel(session, state)
        Panel.RED_EYE -> RedEyePanel(session, state)
        Panel.DUST -> DustPanel(session, state)
        Panel.PEOPLE -> PeoplePanel(session, state)
        Panel.EYES -> OpenPage(R.string.eyes_open, R.string.eyes_about) { state.withAi(ai) { onOpen(EditorPage.EYES) } }
        Panel.MARGINS -> OpenPage(R.string.margins_open, R.string.margins_about) { state.withAi(ai) { onOpen(EditorPage.MARGINS) } }
        Panel.MOTION -> OpenPage(R.string.motion_open, R.string.motion_about) { onOpen(EditorPage.MOTION) }
        Panel.LIGHT, Panel.TEXTURE, Panel.VIGNETTE, Panel.GRAIN, Panel.SHARPEN, Panel.NOISE,
        -> Padded { panel.adjustments.forEach { EditSlider(session, it) } }
        // The video editor has these itself.
        Panel.TRIM, Panel.SPEED, Panel.ORDER, Panel.SOUND -> Unit
    }
}

private enum class Balance(@StringRes val label: Int) {
    AS_SHOT(R.string.balance_as_shot), AUTO(R.string.balance_auto)
}

internal fun Edits.with(balance: WhiteBalance): Edits =
    with(Adjustment.TEMPERATURE, balance.temperature).with(Adjustment.TINT, balance.tint)

@Composable
private fun BalanceRow(session: EditorSession, photo: EditablePhoto, state: EditorState) {
    val picks = state.picks == Picks.GREY
    val edits = session.edits
    val automatic by produceState<WhiteBalance?>(null, photo) {
        value = withContext(Dispatchers.Default) { WhiteBalance.automatic(photo.picture) }
    }
    val selected = when (WhiteBalance(edits[Adjustment.TEMPERATURE], edits[Adjustment.TINT])) {
        WhiteBalance(0, 0) -> Balance.AS_SHOT
        automatic -> Balance.AUTO
        else -> null
    }
    BarTextScale {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Segments(Balance.entries, selected, { stringResource(it.label) }) { choice ->
                val balance = if (choice == Balance.AUTO) automatic else WhiteBalance(0, 0)
                if (balance != null) session.apply(edits.with(balance))
            }
            TextKey(
                stringResource(if (picks) R.string.balance_cancel else R.string.balance_pick),
                { state.picks = if (picks) null else Picks.GREY },
                icon = R.drawable.ic_eyedropper,
            )
        }
    }
}

@Composable
internal fun GroupBar(
    selected: ToolGroup, onSelect: (ToolGroup) -> Unit, groups: List<ToolGroup> = ToolGroup.OfPhotos,
) {
    val colors = LocalColors.current
    BarTextScale {
        Row(
            Modifier
                .fillMaxWidth()
                .background(colors.bar)
                .drawBehind { drawRect(colors.line, size = Size(size.width, hairline())) }
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
                .padding(horizontal = 2.dp)
                .selectableGroup(),
        ) {
            groups.forEach { group ->
                val on = group == selected
                val touch = rememberTouch()
                val color = if (on) colors.tint else colors.muted
                Column(
                    Modifier
                        .weight(1f)
                        .selectable(on, touch.interaction, null, role = Role.Tab) { if (!on) onSelect(group) }
                        .pressShade(touch)
                        .shrinks(touch, by = 4.dp)
                        .padding(vertical = 7.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(if (on) group.selectedIcon else group.icon, size = 27.dp, color = color)
                    Text(
                        stringResource(group.label),
                        Modifier.padding(top = 2.dp),
                        size = 11.5.sp, color = color, align = TextAlign.Center, maxLines = 1,
                    )
                }
            }
        }
    }
}
