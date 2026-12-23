package io.github.lsk0522.gyeol.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.Destination
import io.github.lsk0522.gyeol.core.Scene

@get:StringRes
val Destination.label: Int
    get() = when (this) {
        Destination.PHOTO -> R.string.tab_photo
        Destination.VIDEO -> R.string.tab_video
        Destination.MENU -> R.string.tab_menu
        Destination.EXPERT -> R.string.tab_expert
        Destination.SETTINGS -> R.string.tab_settings
        Destination.FILTER -> R.string.tab_filter
        Destination.AUTO -> R.string.tab_auto
        Destination.RECENT -> R.string.tab_recent
    }

@get:DrawableRes
val Destination.icon: Int
    get() = when (this) {
        Destination.PHOTO -> R.drawable.ic_image
        Destination.VIDEO -> R.drawable.ic_film_strip
        Destination.MENU -> R.drawable.ic_squares_four
        Destination.EXPERT -> R.drawable.ic_sliders_horizontal
        Destination.SETTINGS -> R.drawable.ic_gear_six
        Destination.FILTER -> R.drawable.ic_swatches
        Destination.AUTO -> R.drawable.ic_magic_wand
        Destination.RECENT -> R.drawable.ic_clock_counter_clockwise
    }

@get:DrawableRes
val Destination.selectedIcon: Int
    get() = when (this) {
        Destination.PHOTO -> R.drawable.ic_image_fill
        Destination.VIDEO -> R.drawable.ic_film_strip_fill
        Destination.MENU -> R.drawable.ic_squares_four_fill
        Destination.EXPERT -> R.drawable.ic_sliders_horizontal_fill
        Destination.SETTINGS -> R.drawable.ic_gear_six_fill
        Destination.FILTER -> R.drawable.ic_swatches_fill
        Destination.AUTO -> R.drawable.ic_magic_wand_fill
        Destination.RECENT -> R.drawable.ic_clock_counter_clockwise_fill
    }

@get:StringRes
val Scene.label: Int
    get() = when (this) {
        Scene.LANDSCAPE -> R.string.scene_landscape
        Scene.PORTRAIT -> R.string.scene_portrait
        Scene.NIGHT -> R.string.scene_night
        Scene.LOW_LIGHT -> R.string.scene_low_light
        Scene.OVEREXPOSED -> R.string.scene_overexposed
        Scene.OTHER -> R.string.scene_other
    }

@get:DrawableRes
val Scene.icon: Int
    get() = when (this) {
        Scene.LANDSCAPE -> R.drawable.ic_mountains_fill
        Scene.PORTRAIT -> R.drawable.ic_user_fill
        Scene.NIGHT -> R.drawable.ic_moon_stars_fill
        Scene.LOW_LIGHT -> R.drawable.ic_cloud_moon_fill
        Scene.OVEREXPOSED -> R.drawable.ic_sun_fill
        Scene.OTHER -> R.drawable.ic_dots_three_fill
    }
