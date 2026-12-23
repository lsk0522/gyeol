package io.github.lsk0522.gyeol.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.AppSettings
import io.github.lsk0522.gyeol.core.Scene
import io.github.lsk0522.gyeol.core.ThemeMode
import io.github.lsk0522.gyeol.core.edit.SaveOptions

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
            Divider()
            LinkRow(
                stringResource(R.string.settings_format),
                R.drawable.ic_file_image,
                value = { Text(settings.saveOptions.format.name, color = colors.muted) },
            ) { onOpen(SettingsPage.SAVING) }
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

        Group(Modifier.padding(top = 24.dp)) {
            LinkRow(stringResource(R.string.settings_about), R.drawable.ic_app_window) { onOpen(SettingsPage.ABOUT) }
        }

        // Not built yet. It cannot be pressed, so it cannot look like it works.
        GroupTitle(stringResource(R.string.coming_soon))
        Group { ListRow(stringResource(R.string.settings_donate), icon = R.drawable.ic_hand_heart, enabled = false) }
    }
}

/** How photos are saved unless the save screen says otherwise. It is the same choice as there. */
@Composable
internal fun SavingSettingsScreen(options: SaveOptions, onBack: () -> Unit, onOptions: (SaveOptions) -> Unit) {
    Screen(stringResource(R.string.settings_format), onBack) {
        Group(Modifier.padding(top = 8.dp)) { SaveChoices(options, onOptions = onOptions) }
        GroupNote(stringResource(R.string.settings_format_detail))
        Group(Modifier.padding(top = 22.dp)) {
            SwitchRow(stringResource(R.string.save_location), options.keepLocation) { onOptions(options.copy(keepLocation = it)) }
        }
        GroupNote(stringResource(R.string.save_location_note))
    }
}
