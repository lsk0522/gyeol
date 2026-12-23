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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.edit.Adjustment
import io.github.lsk0522.gyeol.core.edit.Crop
import io.github.lsk0522.gyeol.core.edit.Curves
import io.github.lsk0522.gyeol.core.edit.Edits
import io.github.lsk0522.gyeol.core.edit.WhiteBalance
import io.github.lsk0522.gyeol.edit.EditorSession
import io.github.lsk0522.gyeol.library.EditablePhoto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What the sliders area shows. */
internal enum class Panel(@StringRes val label: Int, vararg val adjustments: Adjustment) {
    LIGHT(
        R.string.panel_basic,
        Adjustment.EXPOSURE, Adjustment.CONTRAST, Adjustment.HIGHLIGHTS,
        Adjustment.SHADOWS, Adjustment.WHITES, Adjustment.BLACKS,
    ),
    CURVE(R.string.panel_curve),
    COLOR(
        R.string.panel_basic,
        Adjustment.TEMPERATURE, Adjustment.TINT, Adjustment.VIBRANCE, Adjustment.SATURATION,
    ),
    EFFECT(R.string.panel_basic, Adjustment.TEXTURE, Adjustment.CLARITY, Adjustment.DEHAZE),
    SHARPEN(
        R.string.panel_sharpen,
        Adjustment.SHARPEN, Adjustment.SHARPEN_RADIUS, Adjustment.SHARPEN_DETAIL, Adjustment.SHARPEN_MASK,
    ),
    NOISE(
        R.string.panel_noise,
        Adjustment.NOISE, Adjustment.NOISE_DETAIL, Adjustment.NOISE_CONTRAST,
        Adjustment.COLOR_NOISE, Adjustment.COLOR_NOISE_DETAIL, Adjustment.COLOR_NOISE_SMOOTH,
    ),
    CROP(R.string.group_crop),
    ;

    fun reset(edits: Edits): Edits = when (this) {
        CURVE -> edits.with(Curves())
        CROP -> edits.with(Crop())
        else -> edits.reset(adjustments.asList())
    }
}

/** The tools at the bottom. Those without panels are not built yet. */
internal enum class ToolGroup(
    @StringRes val label: Int, @DrawableRes val icon: Int, @DrawableRes val selectedIcon: Int, vararg val panels: Panel,
) {
    LIGHT(R.string.group_light, R.drawable.ic_sun, R.drawable.ic_sun_fill, Panel.LIGHT, Panel.CURVE),
    COLOR(R.string.group_color, R.drawable.ic_drop, R.drawable.ic_drop_fill, Panel.COLOR),
    EFFECT(R.string.group_effect, R.drawable.ic_sparkle, R.drawable.ic_sparkle_fill, Panel.EFFECT),
    DETAIL(R.string.group_detail, R.drawable.ic_triangle, R.drawable.ic_triangle_fill, Panel.SHARPEN, Panel.NOISE),
    CROP(R.string.group_crop, R.drawable.ic_crop, R.drawable.ic_crop_fill, Panel.CROP),
    MASK(R.string.group_mask, R.drawable.ic_selection_plus, R.drawable.ic_selection_plus),
    ERASE(R.string.group_erase, R.drawable.ic_eraser, R.drawable.ic_eraser),
}

/** One photo with everything that can be changed about it. */
@Composable
fun EditorScreen(session: EditorSession, @StringRes backTo: Int, onBack: () -> Unit, onSave: () -> Unit) {
    BackHandler(onBack = onBack)
    var group by rememberSaveable { mutableStateOf(ToolGroup.LIGHT) }
    var panel by rememberSaveable { mutableStateOf(Panel.LIGHT) }
    var picksGrey by rememberSaveable { mutableStateOf(false) }
    val photo = session.photo

    val preview = @Composable { modifier: Modifier ->
        EditorPreview(
            session, panel, picksGrey,
            onPicked = { picksGrey = false },
            onForget = {
                session.forget()
                onBack()
            },
            modifier,
        )
    }
    val tools = @Composable { panelModifier: Modifier ->
        PanelTabs(session, group, panel) { panel = it }
        Column(panelModifier.verticalScroll(rememberScrollState()).padding(horizontal = SideSpace)) {
            if (photo != null) PanelContent(session, photo, panel, picksGrey) { picksGrey = it }
        }
        GroupBar(group) {
            group = it
            panel = it.panels.first()
            picksGrey = false
        }
    }
    Column(
        Modifier
            .fillMaxSize()
            .background(LocalColors.current.background)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
    ) {
        TopBar(
            start = { BackKey(onBack, backTo) },
            end = { TextKey(stringResource(R.string.edit_save), onSave, enabled = photo != null) },
        ) {
            StepKey(R.drawable.ic_arrow_u_up_left, R.string.edit_undo, session.history.canUndo, session::undo)
            StepKey(R.drawable.ic_arrow_u_up_right, R.string.edit_redo, session.history.canRedo, session::redo)
        }
        BoxWithConstraints(Modifier.weight(1f)) {
            if (maxWidth > maxHeight) {
                Row(Modifier.fillMaxSize()) {
                    preview(Modifier.weight(1f).fillMaxHeight())
                    Column(Modifier.width(380.dp).fillMaxHeight()) { tools(Modifier.weight(1f)) }
                }
            } else {
                // The photo keeps its size while moving between sliders, and never loses more than half the screen.
                val height = minOf(panel.height, maxHeight * 0.45f)
                Column(Modifier.fillMaxSize()) {
                    preview(Modifier.weight(1f).fillMaxWidth())
                    tools(Modifier.height(height))
                }
            }
        }
    }
}

private val Panel.height: Dp
    get() = when (this) {
        Panel.CURVE -> 312.dp
        Panel.CROP -> 172.dp
        else -> 276.dp
    }

@Composable
private fun StepKey(@DrawableRes icon: Int, @StringRes name: Int, enabled: Boolean, onClick: () -> Unit) {
    BareKey(onClick, Modifier.width(60.dp), enabled) {
        Icon(icon, color = LocalColors.current.tint, description = stringResource(name))
    }
}

/** The panels of a group, or the shapes of a crop, next to the way back to how it was. */
@Composable
private fun PanelTabs(session: EditorSession, group: ToolGroup, panel: Panel, onSelect: (Panel) -> Unit) {
    val colors = LocalColors.current
    val edits = session.edits
    val photo = session.photo
    BarTextScale {
        Row(
            Modifier
                .fillMaxWidth()
                .height(48.dp)
                .drawBehind { drawRect(colors.line, size = Size(size.width, hairline())) }
                .padding(end = SideSpace),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(start = 5.dp).selectableGroup(),
            ) {
                if (panel == Panel.CROP) {
                    OfferedRatios.forEach { offered ->
                        val on = edits.crop.ratio == offered || edits.crop.ratio == offered.turned
                        TabKey(ratioName(if (on) edits.crop.ratio else offered), on, enabled = photo != null) {
                            // Pressing the chosen shape again lays it on its side.
                            val next = if (on) edits.crop.ratio.turned else offered
                            if (photo != null) {
                                session.apply(edits.with(edits.crop.withRatio(next, photo.width, photo.height)))
                            }
                        }
                    }
                } else {
                    group.panels.forEach { TabKey(stringResource(it.label), it == panel) { onSelect(it) } }
                }
            }
            val reset = panel.reset(edits)
            TextKey(
                stringResource(R.string.edit_reset), { session.apply(reset) },
                Modifier.padding(start = 8.dp), enabled = photo != null && reset != edits,
            )
        }
    }
}

@Composable
private fun TabKey(name: String, on: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    val colors = LocalColors.current
    val touch = rememberTouch()
    Box(
        Modifier
            .selectable(on, touch.interaction, indication = null, enabled = enabled, role = Role.Tab, onClick = onClick)
            .fades(touch)
            .shrinks(touch)
            .heightIn(min = 48.dp)
            .padding(horizontal = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            name,
            size = 16.sp,
            weight = if (on) FontWeight.SemiBold else FontWeight.Normal,
            color = if (on) colors.tint else colors.muted,
            maxLines = 1,
        )
    }
}

@Composable
private fun ColumnScope.PanelContent(
    session: EditorSession, photo: EditablePhoto, panel: Panel, picksGrey: Boolean, onPickGrey: (Boolean) -> Unit,
) {
    val edits = session.edits
    when (panel) {
        Panel.CURVE -> {
            val histogram = session.preview?.histogram?.collectAsState()?.value
            CurveEditor(edits.curves, histogram, { session.change(session.edits.with(it)) }, session::commit)
        }
        Panel.CROP -> CropPanel(
            edits.crop, photo.width, photo.height, { session.change(session.edits.with(it)) }, session::commit,
        )
        else -> {
            if (panel == Panel.COLOR) BalanceRow(session, photo, picksGrey, onPickGrey)
            panel.adjustments.forEach { adjustment ->
                AdjustSlider(
                    stringResource(adjustment.label), adjustment, edits[adjustment],
                    { session.change(session.edits.with(adjustment, it)) }, session::commit,
                )
            }
        }
    }
}

private enum class Balance(@StringRes val label: Int) {
    AS_SHOT(R.string.balance_as_shot), AUTO(R.string.balance_auto)
}

internal fun Edits.with(balance: WhiteBalance): Edits =
    with(Adjustment.TEMPERATURE, balance.temperature).with(Adjustment.TINT, balance.tint)

@Composable
private fun BalanceRow(session: EditorSession, photo: EditablePhoto, picks: Boolean, onPick: (Boolean) -> Unit) {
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
                { onPick(!picks) },
                icon = R.drawable.ic_eyedropper,
            )
        }
    }
}

@Composable
private fun GroupBar(selected: ToolGroup, onSelect: (ToolGroup) -> Unit) {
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
            ToolGroup.entries.forEach { group ->
                val on = group == selected
                val enabled = group.panels.isNotEmpty()
                val touch = rememberTouch()
                val color = if (on) colors.tint else colors.muted
                Column(
                    Modifier
                        .weight(1f)
                        .alpha(if (enabled) 1f else 0.4f)
                        .selectable(on, touch.interaction, null, enabled, Role.Tab) { if (!on) onSelect(group) }
                        .pressShade(touch)
                        .shrinks(touch, by = 4.dp)
                        .padding(vertical = 7.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(if (on) group.selectedIcon else group.icon, size = 27.dp, color = color)
                    Text(
                        stringResource(group.label),
                        Modifier.padding(top = 2.dp),
                        size = 12.sp, color = color, align = TextAlign.Center, maxLines = 1,
                    )
                }
            }
        }
    }
}
