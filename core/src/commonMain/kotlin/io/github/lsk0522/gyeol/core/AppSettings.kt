package io.github.lsk0522.gyeol.core

data class AppSettings(
    val bottomBar: BottomBar = BottomBar.Default,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val sceneColors: SceneColors = SceneColors(),
    /** Whether buttons vibrate. The phone's own touch vibration setting still comes first. */
    val touchVibration: Boolean = true,
    val icon: IconChoice = IconChoice(),
)
