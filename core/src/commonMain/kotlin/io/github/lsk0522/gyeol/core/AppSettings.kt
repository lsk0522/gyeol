package io.github.lsk0522.gyeol.core

import io.github.lsk0522.gyeol.core.auto.AutoSettings
import io.github.lsk0522.gyeol.core.edit.SaveOptions
import io.github.lsk0522.gyeol.core.edit.ToolList
import io.github.lsk0522.gyeol.core.video.ExportOptions

data class AppSettings(
    val bottomBar: BottomBar = BottomBar.Default,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val sceneColors: SceneColors = SceneColors(),
    /** Whether buttons vibrate. The phone's own touch vibration setting still comes first. */
    val touchVibration: Boolean = true,
    val icon: IconChoice = IconChoice(),
    /** Whether new photos appear while the gallery is on screen, or only when it is opened again. */
    val liveLibrary: Boolean = true,
    /** Whether the first screen, which asks for the gallery, is done with. */
    val welcomed: Boolean = false,
    /** How photos were saved the last time. */
    val saveOptions: SaveOptions = SaveOptions(),
    /** How videos were saved the last time. */
    val exportOptions: ExportOptions = ExportOptions(),
    val auto: AutoSettings = AutoSettings(),
    /** The user's own choice of sliders in the editor. */
    val tools: ToolList = ToolList(),
)
