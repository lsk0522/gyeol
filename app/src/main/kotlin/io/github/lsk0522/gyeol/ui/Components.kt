package io.github.lsk0522.gyeol.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lsk0522.gyeol.R

private val MaxContentWidth = 600.dp
private const val DISABLED_ALPHA = 0.55f
private const val PRESSED_SHADE = 0.35f
private const val PRESS_SHADE = 0.1f

/** The space at both sides of a screen. */
val SideSpace = 20.dp

/** True when the user made text much bigger, so grids need fewer columns. */
@Composable
fun hasLargeText(): Boolean = LocalDensity.current.fontScale > 1.25f

/** The bottom edge of a raised button. A screen has at most one: the thing to press next. */
val RaisedDepth = 4.dp

/**
 * Draws a flat shape, with a thin solid bottom edge when it has [depth].
 * With a [touch], pressing pushes the face down onto that edge and darkens it a little.
 */
fun Modifier.raised(tone: Tone, radius: Dp = 15.dp, depth: Dp = RaisedDepth, touch: Touch? = null): Modifier =
    drawBehind {
        val corner = CornerRadius(radius.toPx())
        val body = Size(size.width, size.height - depth.toPx())
        if (depth > 0.dp) drawRoundRect(tone.edge, Offset(0f, depth.toPx()), body, corner)
        val fill = if (touch == null) tone.fill else lerp(tone.fill, tone.edge, touch.shade * PRESSED_SHADE)
        drawRoundRect(fill, Offset(0f, (touch?.depth ?: 0f) * depth.toPx()), body, corner)
    }.padding(bottom = depth)

/** A button, flat unless it has [depth]. Pressing it pushes its face down, and letting go springs it back up. */
@Composable
fun Key(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tone: Tone = LocalColors.current.surfaceTone,
    radius: Dp = 15.dp,
    depth: Dp = 0.dp,
    enabled: Boolean = true,
    role: Role = Role.Button,
    contentAlignment: Alignment = Alignment.Center,
    content: @Composable BoxScope.() -> Unit,
) {
    val touch = rememberTouch()
    val focused by touch.interaction.collectIsFocusedAsState()
    Box(
        modifier
            .alpha(if (enabled) 1f else DISABLED_ALPHA)
            .touchable(touch, enabled, role, onClick)
            .shrinks(touch)
            .raised(tone, radius, depth, touch)
            .graphicsLayer { translationY = touch.depth * depth.toPx() }
            .border(1.5.dp, if (focused) LocalColors.current.ink else Color.Transparent, RoundedCornerShape(radius)),
        propagateMinConstraints = true,
    ) {
        Box(contentAlignment = contentAlignment, content = content)
    }
}

@Composable
fun Icon(
    @DrawableRes icon: Int,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    color: Color = LocalColors.current.ink,
    description: String? = null,
) {
    Image(painterResource(icon), description, modifier.size(size), colorFilter = ColorFilter.tint(color))
}

@Composable
fun TextKey(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    enabled: Boolean = true,
    minHeight: Dp = 48.dp,
) {
    Key(onClick, modifier.heightIn(min = minHeight), enabled = enabled) {
        Row(
            Modifier.padding(horizontal = 13.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) Icon(icon, size = 18.dp)
            Text(text, size = 15.sp, weight = FontWeight.Bold, maxLines = 1)
        }
    }
}

/** The one raised button of a screen. */
@Composable
fun MainKey(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tone: Tone = LocalColors.current.inkTone,
    enabled: Boolean = true,
) {
    Key(onClick, modifier.fillMaxWidth().heightIn(min = 60.dp), tone, depth = RaisedDepth, enabled = enabled) {
        Text(
            text,
            Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            size = 16.5.sp, weight = FontWeight.Bold, color = tone.content, align = TextAlign.Center,
        )
    }
}

/** An icon or a word that can be pressed, with nothing drawn around it until a finger lands on it. */
@Composable
fun BareKey(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    role: Role = Role.Button,
    content: @Composable BoxScope.() -> Unit,
) {
    val touch = rememberTouch()
    Box(
        modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .touchable(touch, role = role, onClick = onClick)
            .pressShade(touch)
            .shrinks(touch),
        contentAlignment = Alignment.Center,
        content = content,
    )
}

/** Darkens the place behind something flat while it is pressed or focused, up to [outset] past its sides. */
@Composable
fun Modifier.pressShade(touch: Touch, outset: Dp = 0.dp, radius: Dp = 15.dp): Modifier {
    val focused by touch.interaction.collectIsFocusedAsState()
    val ink = LocalColors.current.ink
    return drawBehind {
        val side = outset.toPx()
        drawRoundRect(
            ink,
            Offset(-side, 0f),
            Size(size.width + 2 * side, size.height),
            CornerRadius(radius.toPx()),
            alpha = PRESS_SHADE * if (focused) 1f else touch.shade,
        )
    }
}

/** The thick line around the chosen one of several tiles. */
@Composable
fun Modifier.selectionOutline(on: Boolean, radius: Dp = 15.dp): Modifier =
    border(3.dp, if (on) LocalColors.current.ink else Color.Transparent, RoundedCornerShape(radius))

/** A small mark in the colour of a scene. The scene's name is always written next to it. */
@Composable
fun SceneDot(color: Color, size: Dp = 10.dp) {
    Spacer(Modifier.size(size).drawBehind { drawCircle(color) })
}

/** A word at the end of the title row. */
@Composable
fun HeaderAction(text: String, onClick: () -> Unit) {
    BareKey(onClick) {
        Text(text, Modifier.padding(horizontal = 12.dp), size = 16.sp, weight = FontWeight.Bold, maxLines = 1)
    }
}

/** The frame of every screen: a title row above scrolling content. */
@Composable
fun Screen(
    title: String,
    onBack: (() -> Unit)? = null,
    action: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(
        Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(Modifier.widthIn(max = MaxContentWidth).fillMaxSize()) {
            Row(
                // Pressable things here have room of their own around them, so they sit closer to the side.
                Modifier.fillMaxWidth().heightIn(min = if (onBack == null) 64.dp else 56.dp)
                    .padding(start = if (onBack == null) SideSpace else 8.dp, end = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (onBack != null) {
                    BareKey(onBack) { Icon(R.drawable.ic_arrow_left, description = stringResource(R.string.back)) }
                }
                Text(
                    title,
                    Modifier.weight(1f).semantics { heading() },
                    size = if (onBack == null) 34.sp else 19.sp,
                    weight = if (onBack == null) FontWeight.ExtraBold else FontWeight.Bold,
                )
                action()
            }
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(start = SideSpace, end = SideSpace, top = 6.dp, bottom = 24.dp),
                content = content,
            )
        }
    }
}

@Composable
fun SectionTitle(text: String, note: String? = null, first: Boolean = false) {
    Row(
        Modifier.fillMaxWidth().padding(top = if (first) 4.dp else 26.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Bottom,
    ) {
        Text(
            text,
            Modifier.semantics { heading() },
            size = 15.sp, weight = FontWeight.Bold, color = LocalColors.current.muted,
        )
        if (note != null) Text(note, size = 14.sp, color = LocalColors.current.muted)
    }
}

@Composable
fun Divider() {
    val line = LocalColors.current.line
    Spacer(Modifier.fillMaxWidth().height(1.dp).drawBehind { drawRect(line) })
}

/** One line of a list: icon, title with an optional detail, then whatever sits at the end. */
@Composable
fun ListRow(
    @DrawableRes icon: Int,
    title: String,
    modifier: Modifier = Modifier,
    detail: String? = null,
    enabled: Boolean = true,
    end: @Composable RowScope.() -> Unit = {},
) {
    val colors = LocalColors.current
    val color = if (enabled) colors.ink else colors.muted
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, color = color)
        Column(Modifier.weight(1f)) {
            Text(title, weight = if (enabled) FontWeight.Bold else FontWeight.Medium, size = 16.5.sp, color = color)
            if (detail != null) Text(detail, size = 14.sp, color = colors.muted)
        }
        end()
    }
}
