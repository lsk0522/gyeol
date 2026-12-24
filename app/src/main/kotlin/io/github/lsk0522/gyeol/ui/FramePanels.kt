package io.github.lsk0522.gyeol.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.edit.Adjustment
import io.github.lsk0522.gyeol.core.edit.CropRatio
import io.github.lsk0522.gyeol.core.edit.GlowStyle
import io.github.lsk0522.gyeol.core.edit.Upright
import io.github.lsk0522.gyeol.core.edit.glowStyle
import io.github.lsk0522.gyeol.core.edit.mirroredSideways
import io.github.lsk0522.gyeol.core.edit.mirroredUpDown
import io.github.lsk0522.gyeol.core.edit.turned
import io.github.lsk0522.gyeol.edit.EditTarget
import io.github.lsk0522.gyeol.edit.EditorSession
import io.github.lsk0522.gyeol.edit.PhotoSession
import io.github.lsk0522.gyeol.library.EditablePhoto

@get:DrawableRes
private val GlowStyle.icon: Int
    get() = when (this) {
        GlowStyle.SOFT -> R.drawable.ic_cloud
        GlowStyle.DREAM -> R.drawable.ic_moon_stars
        GlowStyle.RAYS -> R.drawable.ic_sun_horizon
        GlowStyle.STAR -> R.drawable.ic_star_four
        GlowStyle.HALO -> R.drawable.ic_film_strip
    }

@get:DrawableRes
private val GlowStyle.selectedIcon: Int
    get() = when (this) {
        GlowStyle.SOFT -> R.drawable.ic_cloud_fill
        GlowStyle.DREAM -> R.drawable.ic_moon_stars_fill
        GlowStyle.RAYS -> R.drawable.ic_sun_horizon_fill
        GlowStyle.STAR -> R.drawable.ic_star_four_fill
        GlowStyle.HALO -> R.drawable.ic_film_strip_fill
    }

/** A few choices with a picture and a name each. [icon] is told whether it is the chosen one. */
@Composable
internal fun <T> IconSegments(
    options: List<T>, selected: T, name: @Composable (T) -> String, icon: T.(Boolean) -> Int, onSelect: (T) -> Unit,
) {
    val columns = if (hasLargeText() && options.size > 5) options.size / 2 else options.size
    BarTextScale {
        Column(Modifier.fillMaxWidth().padding(bottom = 2.dp).selectableGroup()) {
            options.chunked(columns).forEach { row -> IconSegmentRow(row, selected, name, icon, onSelect) }
        }
    }
}

@Composable
private fun <T> IconSegmentRow(
    options: List<T>, selected: T, name: @Composable (T) -> String, icon: T.(Boolean) -> Int, onSelect: (T) -> Unit,
) {
    Row(Modifier.fillMaxWidth()) {
        options.forEach { option ->
            val on = option == selected
            val touch = rememberTouch()
            val color = if (on) LocalColors.current.tint else LocalColors.current.muted
            Column(
                Modifier
                    .weight(1f)
                    .selectable(on, touch.interaction, null, role = Role.RadioButton) { onSelect(option) }
                    .fades(touch)
                    .shrinks(touch, by = 3.dp)
                    .padding(vertical = 5.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(option.icon(on), color = color)
                Text(
                    name(option), Modifier.padding(top = 4.dp), size = 13.sp, color = color,
                    weight = if (on) FontWeight.SemiBold else FontWeight.Normal, align = TextAlign.Center, maxLines = 1,
                )
            }
        }
    }
}

/** The ways in which light can spill over, and how much it does. */
@Composable
internal fun GlowPanel(session: EditTarget) = Padded {
    val style = session.edits.glowStyle
    IconSegments(GlowStyle.entries, style, { stringResource(it.label) }, { if (it) selectedIcon else icon }) {
        session.apply(session.edits.with(Adjustment.GLOW_STYLE, it.ordinal))
    }
    Panel.GLOW.adjustments.forEach {
        if (it != Adjustment.GLOW_STYLE && (it != Adjustment.GLOW_ANGLE || style.hasRays)) EditSlider(session, it)
    }
}

/** The shapes of a crop, and turning and mirroring. */
@Composable
internal fun FramePanel(session: EditorSession, photo: EditablePhoto) {
    val crop = session.edits.crop
    WordRow {
        OfferedRatios.forEach { offered ->
            val on = crop.ratio == offered || crop.ratio == offered.turned
            WordKey(ratioName(if (on) crop.ratio else offered), on) {
                // Pressing the chosen shape again lays it on its side.
                val next: CropRatio = if (on) crop.ratio.turned else offered
                session.apply(session.edits.with(crop.withRatio(next, photo.width, photo.height)))
            }
        }
    }
    Padded {
        CropPanel(
            crop, photo.width, photo.height, { session.change(session.edits.with(it)) }, session::commit,
            onTurn = { right -> session.apply(session.edits.turned(right)) },
            onMirror = { upDown ->
                session.apply(if (upDown) session.edits.mirroredUpDown() else session.edits.mirroredSideways())
            },
        )
    }
}

private enum class UprightKey(@StringRes val label: Int, val mode: Upright) {
    AUTO(R.string.upright_auto, Upright.AUTO),
    LEVEL(R.string.upright_level, Upright.LEVEL),
    VERTICAL(R.string.upright_vertical, Upright.VERTICAL),
    FULL(R.string.upright_full, Upright.FULL),
}

/** Sets a leaning photo upright, by itself or by hand. */
@Composable
internal fun WarpPanel(session: EditorSession, onGuides: () -> Unit) {
    BarTextScale {
        Row(
            Modifier.fillMaxWidth().scrollsSideways().padding(horizontal = SideSpace - 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            UprightKey.entries.forEach { key ->
                TextKey(
                    stringResource(key.label), { session.setUpright(key.mode) },
                    Modifier.padding(horizontal = 6.dp), enabled = !session.isMeasuring,
                )
            }
            TextKey(
                stringResource(R.string.upright_guided), onGuides,
                Modifier.padding(horizontal = 6.dp), icon = R.drawable.ic_line_segments,
            )
        }
    }
    Padded {
        val message = if (session.isMeasuring) R.string.upright_working else R.string.upright_none
        if (session.isMeasuring || session.hasNoLines) {
            Text(
                stringResource(message), Modifier.padding(bottom = 6.dp), size = 15.sp, color = LocalColors.current.muted,
            )
        }
        Panel.WARP.adjustments.forEach { if (it != Adjustment.WARP_FILL) EditSlider(session, it) }
    }
}

@Composable
internal fun FillRow(session: EditorSession) = SwitchLine(
    stringResource(R.string.warp_fill), session.edits[Adjustment.WARP_FILL] == 1,
    { session.apply(session.edits.with(Adjustment.WARP_FILL, if (it) 1 else 0)) },
)

/** Undoes what the lens did: bent lines, dark corners and coloured rims. */
@Composable
internal fun LensPanel(session: EditorSession, state: EditorState) {
    if (session is PhotoSession) LensProfile(session, state)
    SwitchLine(
        stringResource(R.string.aberration), session.edits[Adjustment.ABERRATION] == 1 || session.isMeasuring,
        session::removeAberration,
    )
    Padded {
        PanelTitle(stringResource(R.string.defringe))
        Panel.LENS.adjustments.forEach { if (it >= Adjustment.DEFRINGE_PURPLE) EditSlider(session, it) }
    }
}
