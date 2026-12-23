package io.github.lsk0522.gyeol.core

/** A picture for the home screen, drawn once for light and once for dark. [id] gets saved, so never change one. */
enum class AppIcon(val id: String) {
    SILK("silk"),
    RING("ring"),
    WOVEN("woven"),
    FOLDED("folded"),
    ;

    companion object {
        fun decode(value: String?): AppIcon = entries.find { it.id == value } ?: SILK
    }
}

/** Which icon the user wants, and whether it follows the app's screen mode or stays light or dark. */
data class IconChoice(val icon: AppIcon = AppIcon.SILK, val mode: ThemeMode = ThemeMode.SYSTEM) {
    /** [appIsDark] is how the app looks now, which already takes the app's own screen mode into account. */
    fun isDark(appIsDark: Boolean): Boolean = mode.isDark(appIsDark)
}
