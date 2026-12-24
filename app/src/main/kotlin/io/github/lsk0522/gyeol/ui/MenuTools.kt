package io.github.lsk0522.gyeol.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.edit.Shape
import io.github.lsk0522.gyeol.core.edit.Thing

/** What a panel is called outside of the editor, where the name of its group is not above it. */
@get:StringRes
internal val Panel.menuName: Int
    get() = when (this) {
        Panel.LIGHT -> R.string.menu_light
        Panel.COLOR -> R.string.menu_color
        Panel.RESTORE -> R.string.menu_restore
        Panel.MARGINS -> R.string.menu_margins
        Panel.PEOPLE -> R.string.menu_people
        Panel.TRIM -> R.string.menu_trim
        Panel.ORDER -> R.string.menu_order
        Panel.MASK_AREA -> R.string.menu_masks
        else -> label
    }

@get:DrawableRes
internal val Panel.icon: Int
    get() = when (this) {
        Panel.LIGHT -> R.drawable.ic_sun
        Panel.CURVE -> R.drawable.ic_chart_line
        Panel.ZONES -> R.drawable.ic_wave_sine
        Panel.HDR -> R.drawable.ic_sun_horizon
        Panel.COLOR -> R.drawable.ic_thermometer
        Panel.MIX -> R.drawable.ic_drop_half
        Panel.PICK -> R.drawable.ic_eyedropper
        Panel.GRADE -> R.drawable.ic_circles_three
        Panel.MONO -> R.drawable.ic_circle_half
        Panel.PROFILE -> R.drawable.ic_palette
        Panel.TEXTURE -> R.drawable.ic_waves
        Panel.VIGNETTE -> R.drawable.ic_frame_corners
        Panel.GRAIN -> R.drawable.ic_grains
        Panel.BLUR -> R.drawable.ic_aperture
        Panel.MOTION -> R.drawable.ic_film_slate
        Panel.NOISE -> R.drawable.ic_dots_nine
        Panel.RESTORE -> R.drawable.ic_star_four
        Panel.WARP -> R.drawable.ic_perspective
        Panel.LENS -> R.drawable.ic_camera
        Panel.MARGINS -> R.drawable.ic_arrows_out
        Panel.HEAL -> R.drawable.ic_bandaids
        Panel.CLONE -> R.drawable.ic_stamp
        Panel.BLEMISH -> R.drawable.ic_smiley
        Panel.RED_EYE -> R.drawable.ic_eye
        Panel.DUST -> R.drawable.ic_broom
        Panel.PEOPLE -> R.drawable.ic_user_minus
        Panel.EYES -> R.drawable.ic_eye_closed
        Panel.TRIM -> R.drawable.ic_scissors
        Panel.SPEED -> R.drawable.ic_speedometer
        Panel.ORDER -> R.drawable.ic_list_numbers
        else -> group.icon
    }

/** What a group of tools is called in the menu. */
@get:StringRes
internal val ToolGroup.menuName: Int get() = if (this == ToolGroup.MASK) R.string.menu_masks else label

/** One group in the menu. */
internal class MenuGroup(val group: ToolGroup, vararg val panels: Panel)

/**
 * The tools in the menu, in their order. Every panel of the editor has to be here, or `MenuToolsTest` fails.
 * Masks are there by their most used kinds, [MenuShapes].
 */
internal val PhotoMenu = listOf(
    MenuGroup(ToolGroup.LIGHT, Panel.LIGHT, Panel.CURVE, Panel.ZONES, Panel.HDR),
    MenuGroup(ToolGroup.COLOR, Panel.COLOR, Panel.MIX, Panel.PICK, Panel.GRADE, Panel.MONO, Panel.PROFILE),
    MenuGroup(ToolGroup.EFFECT, Panel.BLUR, Panel.TEXTURE, Panel.GLOW, Panel.GRAIN, Panel.VIGNETTE, Panel.MOTION),
    MenuGroup(ToolGroup.DETAIL, Panel.SHARPEN, Panel.NOISE, Panel.RESTORE),
    MenuGroup(ToolGroup.CROP, Panel.CROP, Panel.WARP, Panel.LENS, Panel.MARGINS),
    MenuGroup(ToolGroup.MASK, Panel.MASK_AREA),
    MenuGroup(
        ToolGroup.ERASE, Panel.ERASE_OBJECT, Panel.HEAL, Panel.CLONE, Panel.BLEMISH, Panel.RED_EYE, Panel.DUST, Panel.PEOPLE,
        Panel.EYES,
    ),
)

internal val VideoMenu = listOf(
    MenuGroup(ToolGroup.TIME, Panel.TRIM, Panel.SPEED, Panel.ORDER),
    MenuGroup(ToolGroup.SOUND, Panel.SOUND),
) + PhotoMenu.filter { it.group in ToolGroup.OfVideos }.map { menu ->
    val forVideos = menu.group.panelsFor(isVideo = true)
    MenuGroup(menu.group, *menu.panels.filter { it in forVideos }.toTypedArray())
}

/** The kinds of masks in the menu. The others are found by their names, and in the editor. */
internal val MenuShapes = MaskShapes.filter {
    it is Shape.Found && (it.thing == Thing.SUBJECT || it.thing == Thing.SKY) || it is Shape.Person || it is Shape.Painted
}

/** What can be done with several photos at once. */
internal enum class ManyTool(@StringRes val label: Int, @DrawableRes val icon: Int, val kind: MergeKind? = null) {
    CORRECT(R.string.menu_batch, R.drawable.ic_images),
    HDR(R.string.menu_hdr, R.drawable.ic_stack, MergeKind.LIGHT),
    PANORAMA(R.string.merge_panorama, R.drawable.ic_panorama, MergeKind.VIEWS),
}
