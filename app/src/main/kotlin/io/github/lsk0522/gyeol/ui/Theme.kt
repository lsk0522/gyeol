package io.github.lsk0522.gyeol.ui

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.Accent
import io.github.lsk0522.gyeol.core.Rgb

/** Greys for the pages and one colour for everything that can be pressed. Other colours come from photos and scenes. */
@Immutable
data class GyeolColors(
    val isDark: Boolean,
    /** Behind photos and around the bottom bar's icons. */
    val background: Color,
    val bar: Color,
    /** Behind lists, whose groups are drawn in [cell]. */
    val page: Color,
    val cell: Color,
    /** Like [page], for what slides up over a photo. */
    val sheet: Color,
    /** Search fields and other places to type in. */
    val field: Color,
    val line: Color,
    val ink: Color,
    val muted: Color,
    /** Arrows, handles and switches that are off: things that need no reading. */
    val faint: Color,
    val tint: Color,
    val onTint: Color,
)

val LightColors = GyeolColors(
    isDark = false,
    background = Color.White,
    bar = Color.White,
    page = Color(0xFFF2F2F5),
    cell = Color.White,
    sheet = Color(0xFFF2F2F5),
    field = Color(0xFFE6E6EA),
    line = Color(0xFFD3D3D8),
    ink = Color(0xFF0B0B0D),
    muted = Color(0xFF66666C),
    faint = Color(0xFFC4C4C9),
    tint = Color(0xFFBF430A),
    onTint = Color.White,
)

val DarkColors = GyeolColors(
    isDark = true,
    background = Color.Black,
    bar = Color(0xFF0E0E10),
    page = Color.Black,
    cell = Color(0xFF1B1B1E),
    sheet = Color(0xFF111113),
    field = Color(0xFF29292E),
    line = Color(0xFF35353A),
    ink = Color.White,
    muted = Color(0xFF9A9AA1),
    faint = Color(0xFF56565C),
    tint = Color(0xFFFF9A5C),
    onTint = Color(0xFF0B0B0D),
)

val LocalColors = staticCompositionLocalOf { LightColors }

val Pretendard = FontFamily(
    Font(R.font.pretendard_regular, FontWeight.Normal),
    Font(R.font.pretendard_semibold, FontWeight.SemiBold),
    Font(R.font.pretendard_bold, FontWeight.Bold),
)

fun Rgb.toColor(): Color = Color(red, green, blue)

/** The fill and the content colour of a button. */
@Immutable
data class Tone(val fill: Color, val content: Color)

val GyeolColors.cellTone get() = Tone(cell, ink)
val GyeolColors.tintTone get() = Tone(tint, onTint)
fun Accent.toTone() = Tone(fill.toColor(), content.toColor())

@Composable
fun GyeolTheme(dark: Boolean, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalColors provides if (dark) DarkColors else LightColors, content = content)
}

@Composable
fun Text(
    text: String,
    modifier: Modifier = Modifier,
    size: TextUnit = 17.sp,
    weight: FontWeight = FontWeight.Normal,
    color: Color = LocalColors.current.ink,
    align: TextAlign = TextAlign.Start,
    maxLines: Int = Int.MAX_VALUE,
) {
    BasicText(
        text = text,
        modifier = modifier,
        style = TextStyle(
            color = color,
            fontFamily = Pretendard,
            fontSize = size,
            fontWeight = weight,
            letterSpacing = (-0.01).em,
            lineHeight = 1.3.em,
            textAlign = align,
        ),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}
