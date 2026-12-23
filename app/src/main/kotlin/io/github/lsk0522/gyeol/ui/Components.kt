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
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lsk0522.gyeol.R

private val MaxContentWidth = 600.dp
private const val DISABLED_ALPHA = 0.55f
private const val PRESSED_SHADE = 0.35f

/** True when the user made text much bigger, so grids need fewer columns. */
@Composable
fun hasLargeText(): Boolean = LocalDensity.current.fontScale > 1.25f

/**
 * Draws a flat shape with a thin solid bottom edge. This is the only depth in the design.
 * With a [touch], pressing pushes the face down onto that edge and darkens it a little.
 */
fun Modifier.raised(tone: Tone, radius: Dp = 15.dp, depth: Dp = 4.dp, touch: Touch? = null): Modifier =
    drawBehind {
        val corner = CornerRadius(radius.toPx())
        val body = Size(size.width, size.height - depth.toPx())
        drawRoundRect(tone.edge, Offset(0f, depth.toPx()), body, corner)
        val fill = if (touch == null) tone.fill else lerp(tone.fill, tone.edge, touch.shade * PRESSED_SHADE)
        drawRoundRect(fill, Offset(0f, (touch?.depth ?: 0f) * depth.toPx()), body, corner)
    }.padding(bottom = depth)

/** A button. Pressing it pushes its face down, and letting go springs it back up. */
@Composable
fun Key(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tone: Tone = LocalColors.current.surfaceTone,
    radius: Dp = 13.dp,
    depth: Dp = 4.dp,
    enabled: Boolean = true,
    outline: Color = Color.Transparent,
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
            .border(1.5.dp, if (focused) LocalColors.current.ink else outline, RoundedCornerShape(radius)),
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
    outline: Color = Color.Transparent,
    minHeight: Dp = 48.dp,
) {
    Key(onClick, modifier.heightIn(min = minHeight), enabled = enabled, outline = outline) {
        Row(
            Modifier.padding(horizontal = 13.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) Icon(icon, size = 18.dp)
            Text(text, size = 14.5.sp, weight = FontWeight.Bold, maxLines = 1)
        }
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
                Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (onBack != null) {
                    Key(onBack, Modifier.size(48.dp, 50.dp)) {
                        Icon(R.drawable.ic_arrow_left, description = stringResource(R.string.back))
                    }
                }
                Text(
                    title,
                    Modifier.weight(1f).semantics { heading() },
                    size = if (onBack == null) 28.sp else 20.sp,
                    weight = if (onBack == null) FontWeight.ExtraBold else FontWeight.Bold,
                )
                action()
            }
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 24.dp),
                content = content,
            )
        }
    }
}

@Composable
fun SectionTitle(text: String, note: String? = null, first: Boolean = false) {
    Row(
        Modifier.fillMaxWidth().padding(top = if (first) 0.dp else 20.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Bottom,
    ) {
        Text(text, Modifier.semantics { heading() }, size = 16.5.sp, weight = FontWeight.Bold)
        if (note != null) Text(note, size = 14.sp, color = LocalColors.current.muted)
    }
}

@Composable
fun Card(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().raised(LocalColors.current.surfaceTone).clip(RoundedCornerShape(15.dp)),
        content = content,
    )
}

@Composable
fun Divider() {
    val line = LocalColors.current.line
    Spacer(Modifier.fillMaxWidth().height(1.5.dp).drawBehind { drawRect(line) })
}

/** One line in a [Card]: icon, title with an optional detail, then whatever sits at the end. */
@Composable
fun CardRow(
    @DrawableRes icon: Int,
    title: String,
    modifier: Modifier = Modifier,
    detail: String? = null,
    enabled: Boolean = true,
    end: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .alpha(if (enabled) 1f else DISABLED_ALPHA)
            .padding(PaddingValues(horizontal = 14.dp, vertical = 8.dp)),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon)
        Column(Modifier.weight(1f)) {
            Text(title, weight = FontWeight.Bold, size = 16.5.sp)
            if (detail != null) Text(detail, size = 14.sp, color = LocalColors.current.muted)
        }
        end()
    }
}
