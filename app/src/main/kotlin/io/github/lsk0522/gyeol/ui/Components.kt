package io.github.lsk0522.gyeol.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lsk0522.gyeol.R

private val MaxContentWidth = 600.dp
private const val DISABLED_ALPHA = 0.35f
private const val PRESS_SHADE = 0.12f

/** The space at both sides of a screen. */
val SideSpace = 16.dp

/** Bars hold several words in one line, so their text grows with the phone's setting only up to this. */
private const val MAX_BAR_SCALE = 1.2f

/** True when the user made text much bigger, so grids need fewer columns. */
@Composable
fun hasLargeText(): Boolean = LocalDensity.current.fontScale > 1.25f

/** Keeps text inside the top and bottom bars from growing past what fits. */
@Composable
fun BarTextScale(content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val capped = Density(density.density, density.fontScale.coerceAtMost(MAX_BAR_SCALE))
    CompositionLocalProvider(LocalDensity provides capped, content = content)
}

@Composable
fun Icon(
    @DrawableRes icon: Int,
    modifier: Modifier = Modifier,
    size: Dp = 26.dp,
    color: Color = LocalColors.current.ink,
    description: String? = null,
) {
    Image(painterResource(icon), description, modifier.size(size), colorFilter = ColorFilter.tint(color))
}

/** A flat filled button. It dims and pulls in a little while pressed. */
@Composable
fun Key(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tone: Tone = LocalColors.current.cellTone,
    radius: Dp = 10.dp,
    enabled: Boolean = true,
    role: Role = Role.Button,
    content: @Composable BoxScope.() -> Unit,
) {
    val touch = rememberTouch()
    Box(
        modifier
            .alpha(if (enabled) 1f else DISABLED_ALPHA)
            .touchable(touch, enabled, role, onClick)
            .shrinks(touch, by = 3.dp)
            .clip(RoundedCornerShape(radius))
            .background(tone.fill)
            .pressShade(touch),
        contentAlignment = Alignment.Center,
        propagateMinConstraints = true,
    ) {
        Box(contentAlignment = Alignment.Center, content = content)
    }
}

/** The filled button for the main thing to do on a screen. A screen has at most one. */
@Composable
fun MainKey(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tone: Tone = LocalColors.current.tintTone,
    enabled: Boolean = true,
) {
    Key(onClick, modifier.fillMaxWidth().heightIn(min = 50.dp), tone, radius = 12.dp, enabled = enabled) {
        Text(
            text,
            Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            weight = FontWeight.SemiBold, color = tone.content, align = TextAlign.Center,
        )
    }
}

/** An icon or a word that can be pressed, with nothing drawn around it. It fades under the finger. */
@Composable
fun BareKey(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    role: Role = Role.Button,
    content: @Composable BoxScope.() -> Unit,
) {
    val touch = rememberTouch()
    Box(
        modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .touchable(touch, enabled, role, onClick)
            .focusShade(touch)
            .fades(touch, atRest = if (enabled) 1f else DISABLED_ALPHA)
            .shrinks(touch, by = 3.dp),
        contentAlignment = Alignment.Center,
        content = content,
    )
}

/** A word that can be pressed. Its colour alone says so. */
@Composable
fun TextKey(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    enabled: Boolean = true,
    size: TextUnit = 17.sp,
) {
    val tint = LocalColors.current.tint
    BareKey(onClick, modifier, enabled) {
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) Icon(icon, size = 20.dp, color = tint)
            Text(text, size = size, color = tint, maxLines = 1)
        }
    }
}

/** Darkens what is behind it while pressed, and a little while a keyboard is on it. */
@Composable
fun Modifier.pressShade(touch: Touch): Modifier {
    val focused by touch.interaction.collectIsFocusedAsState()
    val ink = LocalColors.current.ink
    return drawBehind { drawRect(ink, alpha = PRESS_SHADE * if (focused) 1f else touch.shade) }
}

/** Like [pressShade], on top of a picture. */
@Composable
fun Modifier.pressOver(touch: Touch): Modifier {
    val ink = LocalColors.current.ink
    return drawWithContent {
        drawContent()
        drawRect(ink, alpha = PRESS_SHADE * touch.shade)
    }
}

@Composable
private fun Modifier.focusShade(touch: Touch): Modifier {
    val focused by touch.interaction.collectIsFocusedAsState()
    return if (focused) background(LocalColors.current.ink.copy(alpha = PRESS_SHADE), RoundedCornerShape(8.dp)) else this
}

/** A small mark in the colour of a scene. The scene's name is always written next to it. */
@Composable
fun SceneDot(color: Color, size: Dp = 10.dp) {
    Spacer(Modifier.size(size).drawBehind { drawCircle(color) })
}

/** The colour behind a screen, up to the edges of the phone. */
enum class Backdrop { LIST, PHOTO }

/**
 * The frame of every screen: a bar with what can be done here, above scrolling content.
 *
 * A tab shows its name large, on top of the content, and in the bar once that has scrolled away.
 * A page opened from another one always has its name in the bar, next to the way back to [backTo],
 * unless [hasLargeTitle] says otherwise.
 */
@Composable
fun Screen(
    title: String,
    onBack: (() -> Unit)? = null,
    @StringRes backTo: Int = R.string.tab_settings,
    backdrop: Backdrop = Backdrop.LIST,
    hasLargeTitle: Boolean = onBack == null,
    action: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalColors.current
    val scroll = rememberScrollState()
    var largeTitleHeight by remember { mutableIntStateOf(Int.MAX_VALUE) }
    val titleInBar by remember(hasLargeTitle) {
        derivedStateOf { !hasLargeTitle || scroll.value >= largeTitleHeight }
    }
    Box(
        Modifier
            .fillMaxSize()
            .background(if (backdrop == Backdrop.LIST) colors.page else colors.background)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(Modifier.widthIn(max = MaxContentWidth).fillMaxSize()) {
            TopBar(
                title.takeIf { titleInBar },
                isHeading = !hasLargeTitle,
                start = { if (onBack != null) BackKey(onBack, backTo) },
                end = action,
                hasContentUnder = { scroll.value > 0 },
            )
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(scroll)
                    .padding(start = SideSpace, end = SideSpace, bottom = 28.dp),
            ) {
                if (hasLargeTitle) {
                    LargeTitle(title, Modifier.onSizeChanged { largeTitleHeight = it.height })
                }
                content()
            }
        }
    }
}

/** The name of a tab, on top of its content. */
@Composable
fun LargeTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier.padding(top = 2.dp, bottom = 8.dp).semantics { heading() },
        size = 34.sp, weight = FontWeight.Bold,
    )
}

/**
 * The bar above a screen's content: the way back or an action, the title, more actions.
 *
 * [isHeading] is false when a [LargeTitle] already says the title to screen readers.
 * A thin line appears once [hasContentUnder] the bar.
 */
@Composable
fun TopBar(
    title: String?,
    isHeading: Boolean = true,
    start: @Composable () -> Unit = {},
    end: @Composable () -> Unit = {},
    hasContentUnder: () -> Boolean = { false },
) = TopBar(start, end, hasContentUnder) {
    if (title != null) {
        val spoken = if (isHeading) Modifier.semantics { heading() } else Modifier.clearAndSetSemantics {}
        // Leaves room for the way back next to a long file name.
        Text(title, spoken.widthIn(max = 200.dp), weight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** A top bar with something other than a title in the middle. */
@Composable
fun TopBar(
    start: @Composable () -> Unit,
    end: @Composable () -> Unit,
    hasContentUnder: () -> Boolean = { false },
    middle: @Composable () -> Unit,
) {
    val colors = LocalColors.current
    BarTextScale {
        Row(
            Modifier
                .fillMaxWidth()
                .height(48.dp)
                .drawBehind {
                    val line = hairline()
                    if (hasContentUnder()) drawRect(colors.line, Offset(0f, size.height - line), Size(size.width, line))
                },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f).padding(start = 4.dp), Alignment.CenterStart) { start() }
            middle()
            Box(Modifier.weight(1f).padding(end = SideSpace), Alignment.CenterEnd) { end() }
        }
    }
}

/** Goes back, and says where to unless large text or [hasRoom] leaves no room for it. */
@Composable
fun BackKey(onBack: () -> Unit, @StringRes backTo: Int, hasRoom: Boolean = true) {
    val tint = LocalColors.current.tint
    BareKey(onBack) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(R.drawable.ic_caret_left, color = tint, description = stringResource(R.string.back))
            if (hasRoom && LocalDensity.current.fontScale < MAX_BAR_SCALE) {
                Text(stringResource(backTo), Modifier.padding(end = 6.dp), color = tint, maxLines = 1)
            }
        }
    }
}
