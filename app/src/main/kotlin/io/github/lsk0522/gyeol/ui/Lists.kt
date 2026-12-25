package io.github.lsk0522.gyeol.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lsk0522.gyeol.R

/** The space at both ends of a row inside a [Group]. */
val RowSpace = 16.dp

internal val RowIconSize = 26.dp
internal val RowIconGap = 14.dp

/** Where the words of a [ListRow] with an icon start. Lines between rows start there too. */
private val RowTextStart = RowSpace + RowIconSize + RowIconGap

/** The thinnest line that every screen can still show. */
fun DrawScope.hairline(): Float = maxOf(1f, 0.5.dp.toPx())

/** Rows that belong together, on one rounded sheet. */
@Composable
fun Group(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(LocalColors.current.cell),
        content = content,
    )
}

@Composable
fun GroupTitle(text: String, note: String? = null, first: Boolean = false, action: (@Composable () -> Unit)? = null) {
    val muted = LocalColors.current.muted
    // A key is taller than the words, so it takes the place of most of the space around them.
    val space = if (action == null) PaddingValues(top = if (first) 6.dp else 24.dp, bottom = 7.dp) else PaddingValues(top = if (first) 0.dp else 8.dp)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = RowSpace).padding(space),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = if (action == null) Alignment.Top else Alignment.CenterVertically,
    ) {
        Text(text, if (action == null) Modifier.semantics { heading() } else Modifier.weight(1f).semantics { heading() }, size = 14.sp, color = muted)
        if (note != null) Text(note, size = 14.sp, color = muted)
        if (action != null) action()
    }
}

/** A short explanation under a [Group]. */
@Composable
fun GroupNote(text: String) {
    Text(
        text,
        Modifier.padding(start = RowSpace, end = RowSpace, top = 7.dp),
        size = 13.5.sp, color = LocalColors.current.muted,
    )
}

/** The line between two rows of a [Group]. */
@Composable
fun Divider(start: Dp = RowTextStart) {
    val line = LocalColors.current.line
    Spacer(
        Modifier.fillMaxWidth().padding(start = start)
            .drawBehind { drawRect(line, Offset(0f, -hairline()), Size(size.width, hairline())) },
    )
}

/** One line of a [Group]: icon, title, then whatever sits at the end. */
@Composable
fun ListRow(
    title: String,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    enabled: Boolean = true,
    color: Color = LocalColors.current.ink,
    end: @Composable RowScope.() -> Unit = {},
) {
    val colors = LocalColors.current
    Row(
        modifier.fillMaxWidth().heightIn(min = 50.dp).padding(horizontal = RowSpace, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(RowIconGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, size = RowIconSize, color = if (enabled) colors.tint else colors.muted)
        Text(title, Modifier.weight(1f), color = if (enabled) color else colors.muted)
        end()
    }
}

/** A row that opens another page. */
@Composable
fun LinkRow(
    title: String,
    @DrawableRes icon: Int? = null,
    value: @Composable () -> Unit = {},
    onClick: () -> Unit,
) {
    val touch = rememberTouch()
    ListRow(title, Modifier.touchable(touch, onClick = onClick).pressedRow(touch), icon) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            value()
            LinkArrow()
        }
    }
}

/** The main thing to do on a screen, larger than the other rows. */
@Composable
fun FeatureRow(@DrawableRes icon: Int, title: String, detail: String, onClick: () -> Unit) {
    val colors = LocalColors.current
    val touch = rememberTouch()
    Row(
        Modifier
            .fillMaxWidth()
            .touchable(touch, onClick = onClick)
            .pressedRow(touch)
            .heightIn(min = 80.dp)
            .padding(horizontal = RowSpace, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(48.dp).background(colors.tint, RoundedCornerShape(11.dp)), Alignment.Center) {
            Icon(icon, size = 29.dp, color = colors.onTint)
        }
        Column(Modifier.weight(1f)) {
            Text(title, weight = FontWeight.SemiBold)
            Text(detail, size = 14.sp, color = colors.muted)
        }
        LinkArrow()
    }
}

@Composable
fun LinkArrow() = Icon(R.drawable.ic_caret_right, size = 17.dp, color = LocalColors.current.faint)

@Composable
fun SwitchRow(title: String, checked: Boolean, @DrawableRes icon: Int? = null, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    val touch = rememberSwitchTouch(checked)
    ListRow(title, Modifier.switches(checked, touch, enabled, onChange), icon, enabled) { Switch(checked, touch) }
}

/** A switch between sliders, without a [Group] around it. [middle] can hold what goes with it. */
@Composable
fun SwitchLine(
    title: String, checked: Boolean, onChange: (Boolean) -> Unit, @DrawableRes icon: Int? = null,
    enabled: Boolean = true, middle: @Composable () -> Unit = {},
) {
    val touch = rememberSwitchTouch(checked)
    Row(
        Modifier.fillMaxWidth().alpha(if (enabled) 1f else 0.4f).switches(checked, touch, enabled, onChange).heightIn(min = 48.dp).padding(horizontal = SideSpace),
        horizontalArrangement = Arrangement.spacedBy(9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, size = 22.dp, color = LocalColors.current.tint)
        Text(title, Modifier.weight(1f), size = 15.5.sp, maxLines = 2)
        middle()
        Switch(checked, touch)
    }
}

@Composable
private fun Modifier.switches(checked: Boolean, touch: Touch, enabled: Boolean, onChange: (Boolean) -> Unit) =
    toggleable(checked, touch.interaction, null, enabled, Role.Switch, onChange).pressedRow(touch)

/** Vibrates once the switch has reached its other side. */
@Composable
private fun rememberSwitchTouch(checked: Boolean): Touch {
    val touch = rememberTouch(vibrates = false)
    val haptics = rememberHaptics()
    var shown by remember { mutableStateOf(checked) }
    // Waits for the change itself, so turning vibration on can be felt and turning it off is silent.
    LaunchedEffect(checked) {
        if (shown != checked) haptics.toggle(checked)
        shown = checked
    }
    return touch
}

/** The moving part of a switch. The whole row takes the touch. */
@Composable
private fun Switch(checked: Boolean, touch: Touch) {
    val colors = LocalColors.current
    val place by animateFloatAsState(if (checked) 1f else 0f, spring(dampingRatio = 0.8f, stiffness = 700f))
    Canvas(Modifier.size(50.dp, 30.dp)) {
        val gap = 2.dp.toPx()
        val height = size.height - 2 * gap
        // The thumb stretches a little under the finger.
        val width = height + 5.dp.toPx() * touch.shade
        val left = gap + (size.width - 2 * gap - width) * place
        val track = lerp(colors.faint, colors.tint, place.coerceIn(0f, 1f))
        drawRoundRect(track, cornerRadius = CornerRadius(size.height / 2))
        drawRoundRect(Color.White, Offset(left, gap), Size(width, height), CornerRadius(height / 2))
    }
}

/** Darkens the whole row while pressed and pulls its words in a little. */
@Composable
fun Modifier.pressedRow(touch: Touch): Modifier = pressShade(touch).shrinks(touch, by = 4.dp)
