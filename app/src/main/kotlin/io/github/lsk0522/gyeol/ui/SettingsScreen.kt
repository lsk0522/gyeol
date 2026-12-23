package io.github.lsk0522.gyeol.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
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
    val colors = LocalColors.current
    Screen(stringResource(R.string.tab_settings)) {
        GroupTitle(stringResource(R.string.settings_display), first = true)
        Group {
            LinkRow(stringResource(R.string.settings_bar), R.drawable.ic_dots_six) { onOpen(SettingsPage.BAR) }
            Divider()
            LinkRow(
                stringResource(R.string.settings_theme),
                R.drawable.ic_circle_half,
                value = { Text(stringResource(settings.themeMode.label), color = colors.muted) },
            ) { onOpen(SettingsPage.THEME) }
            Divider()
            LinkRow(
                stringResource(R.string.settings_scene),
                R.drawable.ic_palette,
                value = {
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        (Scene.entries - Scene.OTHER).forEach {
                            SceneDot(settings.sceneColors.accent(it, colors.isDark).fill.toColor())
                        }
                    }
                },
            ) { onOpen(SettingsPage.SCENE_COLORS) }
            Divider()
            LinkRow(
                stringResource(R.string.settings_icon),
                R.drawable.ic_app_window,
                value = { IconPicture(settings.icon.icon, settings.icon.isDark(colors.isDark), 30.dp) },
            ) { onOpen(SettingsPage.ICON) }
        }

        GroupTitle(stringResource(R.string.settings_correction))
        Group {
            LinkRow(stringResource(R.string.tab_auto), R.drawable.ic_magic_wand) { onOpen(SettingsPage.AUTO) }
        }

        GroupTitle(stringResource(R.string.settings_touch))
        Group {
            SwitchRow(stringResource(R.string.settings_vibration), settings.touchVibration, R.drawable.ic_vibrate) { on ->
                update { it.copy(touchVibration = on) }
            }
        }
        GroupNote(stringResource(R.string.settings_vibration_detail))

        GroupTitle(stringResource(R.string.settings_library))
        Group {
            SwitchRow(stringResource(R.string.settings_sync), settings.liveLibrary, R.drawable.ic_arrows_clockwise) { on ->
                update { it.copy(liveLibrary = on) }
            }
        }
        GroupNote(stringResource(R.string.settings_sync_detail))

        // Not built yet. They have no switch, so they cannot look like they work.
        GroupTitle(stringResource(R.string.coming_soon))
        Group {
            Upcoming.forEachIndexed { index, (icon, title) ->
                if (index > 0) Divider()
                ListRow(stringResource(title), icon = icon, enabled = false)
            }
        }
    }
}

private val Upcoming = listOf(
    R.drawable.ic_copy to R.string.settings_keep_original,
    R.drawable.ic_file_image to R.string.settings_format,
    R.drawable.ic_hand_heart to R.string.settings_donate,
)
