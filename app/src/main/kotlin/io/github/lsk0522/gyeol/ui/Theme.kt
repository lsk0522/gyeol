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

/** The black and white base of the app. Colour only comes from photos and scenes. */
@Immutable
data class GyeolColors(
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceEdge: Color,
    val line: Color,
    val ink: Color,
    val inkEdge: Color,
    val onInk: Color,
    val muted: Color,
)

val LightColors = GyeolColors(
    isDark = false,
    background = Color.White,
    surface = Color(0xFFF3F3F1),
    surfaceEdge = Color(0xFFBFC2C4),
    line = Color(0xFFE7E7E4),
    ink = Color(0xFF121417),
    inkEdge = Color(0xFF5F656D),
    onInk = Color.White,
    muted = Color(0xFF5B6066),
)

val DarkColors = GyeolColors(
    isDark = true,
    background = Color(0xFF101113),
    surface = Color(0xFF1E2023),
    surfaceEdge = Color(0xFF4A4E54),
    line = Color(0xFF2A2C30),
    ink = Color(0xFFF6F6F4),
    inkEdge = Color(0xFF8D9299),
    onInk = Color(0xFF121417),
    muted = Color(0xFFA9ADB3),
)

val LocalColors = staticCompositionLocalOf { LightColors }

val Pretendard = FontFamily(
    Font(R.font.pretendard_medium, FontWeight.Medium),
    Font(R.font.pretendard_bold, FontWeight.Bold),
    Font(R.font.pretendard_extrabold, FontWeight.ExtraBold),
)

fun Rgb.toColor(): Color = Color(red, green, blue)

/** The fill, bottom edge and content colour of a button. Flat ones only show the edge colour while pressed. */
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
