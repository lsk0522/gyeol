package io.github.lsk0522.gyeol.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.AppSettings
import io.github.lsk0522.gyeol.core.ThemeMode

/** How dark a pressed row gets. */
private const val ROW_SHADE = 0.1f

val ThemeMode.label: Int
    get() = when (this) {
        ThemeMode.SYSTEM -> R.string.theme_system
        ThemeMode.LIGHT -> R.string.theme_light
        ThemeMode.DARK -> R.string.theme_dark
    }

@Composable
fun SettingsScreen(
    settings: AppSettings,
    onOpen: (SettingsPage) -> Unit,
    update: ((AppSettings) -> AppSettings) -> Unit,
) {
    Screen(stringResource(R.string.tab_settings)) {
        SectionTitle(stringResource(R.string.settings_auto), first = true)
        Card {
            SoonRow(
                R.drawable.ic_magic_wand,
                stringResource(R.string.settings_auto_apply),
                stringResource(R.string.settings_auto_apply_detail),
            )
            Divider()
            SoonRow(R.drawable.ic_list_checks, stringResource(R.string.settings_auto_option))
        }

        SectionTitle(stringResource(R.string.settings_display))
        Card {
            LinkRow(
                R.drawable.ic_dots_six,
                stringResource(R.string.settings_bar),
                stringResource(R.string.settings_bar_detail),
            ) { onOpen(SettingsPage.BAR) }
            Divider()
            LinkRow(
                R.drawable.ic_circle_half,
                stringResource(R.string.settings_theme),
                stringResource(R.string.settings_theme_detail),
                value = stringResource(settings.themeMode.label),
            ) { onOpen(SettingsPage.THEME) }
            Divider()
            LinkRow(
                R.drawable.ic_palette,
                stringResource(R.string.settings_scene),
                stringResource(R.string.settings_scene_detail),
            ) { onOpen(SettingsPage.SCENE_COLORS) }
        }

        SectionTitle(stringResource(R.string.settings_touch))
        Card {
            SwitchRow(
                R.drawable.ic_vibrate,
                stringResource(R.string.settings_vibration),
                stringResource(R.string.settings_vibration_detail),
                checked = settings.touchVibration,
            ) { on -> update { it.copy(touchVibration = on) } }
        }

        SectionTitle(stringResource(R.string.settings_library))
        Card {
            SoonRow(
                R.drawable.ic_arrows_clockwise,
                stringResource(R.string.settings_sync),
                stringResource(R.string.settings_sync_detail),
            )
            Divider()
            SoonRow(
                R.drawable.ic_copy,
                stringResource(R.string.settings_keep_original),
                stringResource(R.string.settings_keep_original_detail),
            )
            Divider()
            SoonRow(R.drawable.ic_file_image, stringResource(R.string.settings_format))
        }

        Spacer(Modifier.height(20.dp))
        val tone = LocalColors.current.inkTone
        Key(onClick = {}, Modifier.fillMaxWidth(), tone, radius = 15.dp, enabled = false) {
            Row(
                Modifier.heightIn(min = 68.dp).padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(13.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(R.drawable.ic_hand_heart_fill, size = 30.dp, color = tone.content)
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.settings_donate),
                        size = 16.5.sp, weight = FontWeight.Bold, color = tone.content,
                    )
                    Text(stringResource(R.string.settings_donate_detail), size = 13.5.sp, color = tone.content)
                }
                Text(stringResource(R.string.coming_soon), size = 14.sp, color = tone.content)
            }
        }
    }
}

@Composable
private fun LinkRow(
    @DrawableRes icon: Int,
    title: String,
    detail: String,
    value: String? = null,
    onClick: () -> Unit,
) {
    val touch = rememberTouch()
    CardRow(icon, title, Modifier.touchable(touch, onClick = onClick).pressedRow(touch), detail) {
        if (value != null) Text(value, size = 14.5.sp, color = LocalColors.current.muted)
        Icon(R.drawable.ic_caret_right, size = 18.dp)
    }
}

@Composable
private fun SwitchRow(
    @DrawableRes icon: Int,
    title: String,
    detail: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    val touch = rememberTouch(vibrates = false)
    val haptics = rememberHaptics()
    var shown by remember { mutableStateOf(checked) }
    // Waits for the change itself, so turning vibration on can be felt and turning it off is silent.
    LaunchedEffect(checked) {
        if (shown != checked) haptics.toggle(checked)
        shown = checked
    }
    val look = Modifier
        .toggleable(checked, touch.interaction, indication = null, role = Role.Switch, onValueChange = onChange)
        .pressedRow(touch)
    CardRow(icon, title, look, detail) { Switch(checked, touch) }
}

/** The moving part of a [SwitchRow]. The whole row takes the touch. */
@Composable
private fun Switch(checked: Boolean, touch: Touch) {
    val colors = LocalColors.current
    val place by animateFloatAsState(if (checked) 1f else 0f, spring(dampingRatio = 0.7f, stiffness = 700f))
    Canvas(Modifier.size(52.dp, 30.dp)) {
        val on = place.coerceIn(0f, 1f)
        val gap = 3.dp.toPx()
        val height = size.height - 2 * gap
        // The thumb stretches a little under the finger.
        val width = height + 5.dp.toPx() * touch.shade
        val left = gap + (size.width - 2 * gap - width) * place
        drawRoundRect(lerp(colors.surfaceEdge, colors.ink, on), cornerRadius = CornerRadius(9.dp.toPx()))
        drawRoundRect(
            lerp(Color.White, colors.onInk, on),
            Offset(left, gap),
            Size(width, height),
            CornerRadius(7.dp.toPx()),
        )
    }
}

/** Darkens a row and pulls it in a little while pressed. */
@Composable
private fun Modifier.pressedRow(touch: Touch): Modifier {
    val focused by touch.interaction.collectIsFocusedAsState()
    val ink = LocalColors.current.ink
    return drawBehind { drawRect(ink, alpha = ROW_SHADE * if (focused) 1f else touch.shade) }
        .shrinks(touch, by = 4.dp)
}

/** A setting whose feature is not built yet. It has no switch, so it cannot look like it works. */
@Composable
private fun SoonRow(@DrawableRes icon: Int, title: String, detail: String? = null) {
    CardRow(icon, title, detail = detail, enabled = false) {
        Text(stringResource(R.string.coming_soon), size = 14.sp)
    }
}
