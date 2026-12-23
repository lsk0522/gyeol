package io.github.lsk0522.gyeol.core

data class AppSettings(
    val bottomBar: BottomBar = BottomBar.Default,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val sceneColors: SceneColors = SceneColors(),
)
