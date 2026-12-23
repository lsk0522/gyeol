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

/** The black and white base of the app. Colour only comes from scenes. */
@Immutable
data class GyeolColors(
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceEdge: Color,
    val bar: Color,
    val line: Color,
    val ink: Color,
    val inkEdge: Color,
    val onInk: Color,
    val muted: Color,
)

val LightColors = GyeolColors(
    isDark = false,
    background = Color(0xFFF1F2F4),
    surface = Color.White,
    surfaceEdge = Color(0xFFC6CBD1),
    bar = Color.White,
    line = Color(0xFFDADEE2),
    ink = Color(0xFF121417),
    inkEdge = Color.Black,
    onInk = Color.White,
    muted = Color(0xFF4B525A),
)

val DarkColors = GyeolColors(
    isDark = true,
    background = Color(0xFF1C1D1F),
    surface = Color(0xFF34373B),
    surfaceEdge = Color(0xFF0C0D0E),
    bar = Color(0xFF2A2C2F),
    line = Color(0xFF484C51),
    ink = Color.White,
    inkEdge = Color(0xFF8F969E),
    onInk = Color(0xFF121417),
    muted = Color(0xFFBDC3CA),
)

val LocalColors = staticCompositionLocalOf { LightColors }

val Pretendard = FontFamily(
    Font(R.font.pretendard_medium, FontWeight.Medium),
    Font(R.font.pretendard_bold, FontWeight.Bold),
    Font(R.font.pretendard_extrabold, FontWeight.ExtraBold),
)

fun Rgb.toColor(): Color = Color(red, green, blue)

/** The fill, bottom edge and content colour of something that looks pressable. */
@Immutable
data class Tone(val fill: Color, val edge: Color, val content: Color)

val GyeolColors.surfaceTone get() = Tone(surface, surfaceEdge, ink)
val GyeolColors.inkTone get() = Tone(ink, inkEdge, onInk)
fun Accent.toTone() = Tone(fill.toColor(), edge.toColor(), content.toColor())

@Composable
fun GyeolTheme(dark: Boolean, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalColors provides if (dark) DarkColors else LightColors, content = content)
}

@Composable
fun Text(
    text: String,
    modifier: Modifier = Modifier,
    size: TextUnit = 16.sp,
    weight: FontWeight = FontWeight.Medium,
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
            lineHeight = 1.35.em,
            textAlign = align,
        ),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}
