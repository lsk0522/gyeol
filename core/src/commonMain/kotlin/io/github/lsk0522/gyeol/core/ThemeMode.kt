package io.github.lsk0522.gyeol.core

enum class ThemeMode(val id: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark"),
    ;

    fun isDark(systemIsDark: Boolean): Boolean = when (this) {
        SYSTEM -> systemIsDark
        LIGHT -> false
        DARK -> true
    }

    companion object {
        fun decode(value: String?): ThemeMode = entries.find { it.id == value } ?: SYSTEM
    }
}
