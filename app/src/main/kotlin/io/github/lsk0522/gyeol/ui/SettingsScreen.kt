package io.github.lsk0522.gyeol.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.AppSettings
import io.github.lsk0522.gyeol.core.Scene
import io.github.lsk0522.gyeol.core.ThemeMode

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
    val dark = LocalColors.current.isDark
    Screen(stringResource(R.string.tab_settings)) {
        SectionTitle(stringResource(R.string.settings_display), first = true)
        LinkRow(
            R.drawable.ic_dots_six,
            stringResource(R.string.settings_bar),
            stringResource(R.string.settings_bar_detail),
        ) { onOpen(SettingsPage.BAR) }
        Divider()
        LinkRow(
            R.drawable.ic_circle_half,
            stringResource(R.string.settings_theme),
            value = { Text(stringResource(settings.themeMode.label), size = 15.sp, color = LocalColors.current.muted) },
        ) { onOpen(SettingsPage.THEME) }
        Divider()
        LinkRow(
            R.drawable.ic_palette,
            stringResource(R.string.settings_scene),
            stringResource(R.string.settings_scene_detail),
            value = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    (Scene.entries - Scene.OTHER).forEach {
                        SceneDot(settings.sceneColors.accent(it, dark).fill.toColor())
                    }
                }
            },
        ) { onOpen(SettingsPage.SCENE_COLORS) }
        Divider()
        LinkRow(
            R.drawable.ic_app_window,
            stringResource(R.string.settings_icon),
            stringResource(R.string.settings_icon_detail),
            value = { IconPicture(settings.icon.icon, settings.icon.isDark(dark), 34.dp) },
        ) { onOpen(SettingsPage.ICON) }

        SectionTitle(stringResource(R.string.settings_touch))
        SwitchRow(
            R.drawable.ic_vibrate,
            stringResource(R.string.settings_vibration),
            stringResource(R.string.settings_vibration_detail),
            checked = settings.touchVibration,
        ) { on -> update { it.copy(touchVibration = on) } }

        SectionTitle(stringResource(R.string.settings_library))
        SwitchRow(
            R.drawable.ic_arrows_clockwise,
            stringResource(R.string.settings_sync),
            stringResource(R.string.settings_sync_detail),
            checked = settings.liveLibrary,
        ) { on -> update { it.copy(liveLibrary = on) } }

        // Not built yet. They have no switch, so they cannot look like they work.
        SectionTitle(stringResource(R.string.coming_soon))
        Upcoming.forEachIndexed { index, (icon, title, detail) ->
            if (index > 0) Divider()
            ListRow(icon, stringResource(title), detail = detail?.let { stringResource(it) }, enabled = false)
        }
    }
}

private val Upcoming = listOf(
    Triple(R.drawable.ic_magic_wand, R.string.settings_auto_apply, R.string.settings_auto_apply_detail),
    Triple(R.drawable.ic_list_checks, R.string.settings_auto_option, null),
    Triple(R.drawable.ic_copy, R.string.settings_keep_original, R.string.settings_keep_original_detail),
    Triple(R.drawable.ic_file_image, R.string.settings_format, null),
    Triple(R.drawable.ic_hand_heart, R.string.settings_donate, R.string.settings_donate_detail),
)

@Composable
fun LinkRow(
    @DrawableRes icon: Int,
    title: String,
    detail: String? = null,
    value: @Composable () -> Unit = {},
    onClick: () -> Unit,
) {
    val touch = rememberTouch()
    ListRow(icon, title, Modifier.touchable(touch, onClick = onClick).pressedRow(touch), detail) {
        value()
        Icon(R.drawable.ic_caret_right, size = 18.dp, color = LocalColors.current.muted)
    }
}

@Composable
fun SwitchRow(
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
    ListRow(icon, title, look, detail) { Switch(checked, touch) }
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
        drawRoundRect(lerp(colors.surfaceEdge, colors.ink, on), cornerRadius = CornerRadius(size.height / 2))
        drawRoundRect(
            lerp(Color.White, colors.onInk, on),
            Offset(left, gap),
            Size(width, height),
            CornerRadius(height / 2),
        )
    }
}

/** Darkens a row a little past its sides and pulls it in while pressed. */
@Composable
private fun Modifier.pressedRow(touch: Touch): Modifier = pressShade(touch, outset = 12.dp).shrinks(touch, by = 4.dp)
