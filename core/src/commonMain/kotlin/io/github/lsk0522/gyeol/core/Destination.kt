package io.github.lsk0522.gyeol.core

/** A screen that can sit in the bottom bar. [id] is what gets saved, so never change an existing one. */
enum class Destination(val id: String) {
    PHOTO("photo"),
    VIDEO("video"),
    MENU("menu"),
    EXPERT("expert"),
    SETTINGS("settings"),
    FILTER("filter"),
    AUTO("auto"),
    RECENT("recent"),
}
