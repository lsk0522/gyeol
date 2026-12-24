package io.github.lsk0522.gyeol.ui

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.edit.Adjustment
import io.github.lsk0522.gyeol.core.edit.BodyPart
import io.github.lsk0522.gyeol.core.edit.Filter
import io.github.lsk0522.gyeol.core.edit.GlowStyle
import io.github.lsk0522.gyeol.core.edit.GradedZone
import io.github.lsk0522.gyeol.core.edit.HueBand
import io.github.lsk0522.gyeol.core.edit.LightShape
import io.github.lsk0522.gyeol.core.edit.Mask
import io.github.lsk0522.gyeol.core.edit.Profile
import io.github.lsk0522.gyeol.core.edit.Repair
import io.github.lsk0522.gyeol.core.edit.Shape
import io.github.lsk0522.gyeol.core.edit.Thing

/** The name next to its slider, short because the panel says the rest. See [fullName]. */
@get:StringRes
internal val Adjustment.label: Int
    get() = when (this) {
        Adjustment.EXPOSURE -> R.string.adjust_exposure
        Adjustment.CONTRAST -> R.string.adjust_contrast
        Adjustment.HIGHLIGHTS -> R.string.adjust_highlights
        Adjustment.SHADOWS -> R.string.adjust_shadows
        Adjustment.WHITES -> R.string.adjust_whites
        Adjustment.BLACKS -> R.string.adjust_blacks
        Adjustment.TEMPERATURE -> R.string.adjust_temperature
        Adjustment.TINT -> R.string.adjust_tint
        Adjustment.VIBRANCE -> R.string.adjust_vibrance
        Adjustment.SATURATION -> R.string.adjust_saturation
        Adjustment.AI_NOISE -> R.string.adjust_ai_noise
        Adjustment.AI_SHARPEN -> R.string.adjust_ai_sharpen
        Adjustment.ENLARGE -> R.string.adjust_enlarge
        Adjustment.HDR -> R.string.adjust_hdr
        Adjustment.HDR_AMOUNT -> R.string.adjust_hdr_amount
        Adjustment.HDR_RANGE -> R.string.adjust_hdr_range
        Adjustment.HDR_PEAK -> R.string.adjust_hdr_peak
        Adjustment.LENS_PROFILE -> R.string.adjust_lens_profile
        Adjustment.LENS_DISTORTION -> R.string.adjust_lens_distortion
        Adjustment.LENS_VIGNETTE -> R.string.adjust_lens_vignette
        Adjustment.LENS, Adjustment.LENS_BEND, Adjustment.LENS_SHADE, Adjustment.LENS_SHADE_FAR -> R.string.adjust_lens
        Adjustment.TEXTURE -> R.string.adjust_texture
        Adjustment.CLARITY -> R.string.adjust_clarity
        Adjustment.DEHAZE -> R.string.adjust_dehaze
        Adjustment.SHARPEN -> R.string.adjust_sharpen
        Adjustment.SHARPEN_RADIUS -> R.string.adjust_sharpen_radius
        Adjustment.SHARPEN_DETAIL -> R.string.adjust_sharpen_detail
        Adjustment.SHARPEN_MASK -> R.string.adjust_sharpen_mask
        Adjustment.NOISE -> R.string.adjust_noise
        Adjustment.NOISE_DETAIL -> R.string.adjust_noise_detail
        Adjustment.NOISE_CONTRAST -> R.string.adjust_noise_contrast
        Adjustment.COLOR_NOISE -> R.string.adjust_color_noise
        Adjustment.COLOR_NOISE_DETAIL -> R.string.adjust_color_noise_detail
        Adjustment.COLOR_NOISE_SMOOTH -> R.string.adjust_color_noise_smooth
        Adjustment.ZONE_HIGHLIGHTS -> R.string.zone_highlights
        Adjustment.ZONE_LIGHTS -> R.string.zone_lights
        Adjustment.ZONE_DARKS -> R.string.zone_darks
        Adjustment.ZONE_SHADOWS -> R.string.zone_shadows
        Adjustment.CURVE_SATURATION -> R.string.adjust_curve_saturation
        Adjustment.MIX_RED_HUE, Adjustment.MIX_ORANGE_HUE, Adjustment.MIX_YELLOW_HUE, Adjustment.MIX_GREEN_HUE,
        Adjustment.MIX_AQUA_HUE, Adjustment.MIX_BLUE_HUE, Adjustment.MIX_PURPLE_HUE, Adjustment.MIX_MAGENTA_HUE,
        Adjustment.GRADE_SHADOWS_HUE, Adjustment.GRADE_MIDDLE_HUE, Adjustment.GRADE_HIGHLIGHTS_HUE,
        Adjustment.GRADE_ALL_HUE,
        -> R.string.adjust_hue
        Adjustment.MIX_RED_SATURATION, Adjustment.MIX_ORANGE_SATURATION, Adjustment.MIX_YELLOW_SATURATION,
        Adjustment.MIX_GREEN_SATURATION, Adjustment.MIX_AQUA_SATURATION, Adjustment.MIX_BLUE_SATURATION,
        Adjustment.MIX_PURPLE_SATURATION, Adjustment.MIX_MAGENTA_SATURATION,
        -> R.string.adjust_saturation
        Adjustment.MIX_RED_BRIGHTNESS, Adjustment.MIX_ORANGE_BRIGHTNESS, Adjustment.MIX_YELLOW_BRIGHTNESS,
        Adjustment.MIX_GREEN_BRIGHTNESS, Adjustment.MIX_AQUA_BRIGHTNESS, Adjustment.MIX_BLUE_BRIGHTNESS,
        Adjustment.MIX_PURPLE_BRIGHTNESS, Adjustment.MIX_MAGENTA_BRIGHTNESS, Adjustment.GRADE_SHADOWS_BRIGHTNESS,
        Adjustment.GRADE_MIDDLE_BRIGHTNESS, Adjustment.GRADE_HIGHLIGHTS_BRIGHTNESS, Adjustment.GRADE_ALL_BRIGHTNESS,
        -> R.string.adjust_brightness
        Adjustment.GRADE_SHADOWS_STRENGTH, Adjustment.GRADE_MIDDLE_STRENGTH, Adjustment.GRADE_HIGHLIGHTS_STRENGTH,
        Adjustment.GRADE_ALL_STRENGTH,
        -> R.string.adjust_strength
        Adjustment.MONO -> R.string.panel_mono
        Adjustment.MONO_RED -> R.string.color_red
        Adjustment.MONO_ORANGE -> R.string.color_orange
        Adjustment.MONO_YELLOW -> R.string.color_yellow
        Adjustment.MONO_GREEN -> R.string.color_green
        Adjustment.MONO_AQUA -> R.string.color_aqua
        Adjustment.MONO_BLUE -> R.string.color_blue
        Adjustment.MONO_PURPLE -> R.string.color_purple
        Adjustment.MONO_MAGENTA -> R.string.color_magenta
        Adjustment.GRADE_BLENDING -> R.string.adjust_blending
        Adjustment.GRADE_BALANCE -> R.string.adjust_balance
        Adjustment.PRIMARY_SHADOW_TINT -> R.string.primary_shadow_tint
        Adjustment.PRIMARY_RED_HUE -> R.string.primary_red_hue
        Adjustment.PRIMARY_RED_SATURATION -> R.string.primary_red_saturation
        Adjustment.PRIMARY_GREEN_HUE -> R.string.primary_green_hue
        Adjustment.PRIMARY_GREEN_SATURATION -> R.string.primary_green_saturation
        Adjustment.PRIMARY_BLUE_HUE -> R.string.primary_blue_hue
        Adjustment.PRIMARY_BLUE_SATURATION -> R.string.primary_blue_saturation
        Adjustment.VIGNETTE, Adjustment.GRAIN, Adjustment.GLOW,
        -> R.string.adjust_amount
        Adjustment.VIGNETTE_MIDDLE -> R.string.adjust_middle
        Adjustment.VIGNETTE_ROUNDNESS -> R.string.adjust_roundness
        Adjustment.VIGNETTE_FEATHER -> R.string.adjust_feather
        Adjustment.VIGNETTE_HIGHLIGHTS -> R.string.adjust_keep_highlights
        Adjustment.GRAIN_SIZE -> R.string.adjust_grain_size
        Adjustment.GRAIN_ROUGHNESS -> R.string.adjust_roughness
        Adjustment.GLOW_STYLE -> R.string.adjust_glow_style
        Adjustment.GLOW_RANGE -> R.string.adjust_glow_range
        Adjustment.GLOW_SPREAD -> R.string.adjust_glow_spread
        Adjustment.GLOW_WARMTH -> R.string.adjust_glow_warmth
        Adjustment.GLOW_ANGLE -> R.string.adjust_glow_angle
        Adjustment.GLOW_SOFTNESS -> R.string.adjust_glow_softness
        Adjustment.WARP_VERTICAL -> R.string.warp_vertical
        Adjustment.WARP_HORIZONTAL -> R.string.warp_horizontal
        Adjustment.WARP_ROTATE -> R.string.warp_rotate
        Adjustment.WARP_DISTORTION -> R.string.warp_distortion
        Adjustment.WARP_ASPECT -> R.string.warp_aspect
        Adjustment.WARP_SCALE -> R.string.warp_scale
        Adjustment.WARP_X -> R.string.warp_x
        Adjustment.WARP_Y -> R.string.warp_y
        Adjustment.WARP_FILL -> R.string.warp_fill
        Adjustment.ABERRATION -> R.string.aberration
        Adjustment.ABERRATION_RED -> R.string.aberration_red
        Adjustment.ABERRATION_BLUE -> R.string.aberration_blue
        Adjustment.DEFRINGE_PURPLE -> R.string.defringe_purple
        Adjustment.DEFRINGE_PURPLE_RANGE -> R.string.defringe_purple_range
        Adjustment.DEFRINGE_GREEN -> R.string.defringe_green
        Adjustment.DEFRINGE_GREEN_RANGE -> R.string.defringe_green_range
        Adjustment.LENS_BLUR -> R.string.blur_amount
        Adjustment.LENS_BLUR_SHAPE -> R.string.blur_shape
        Adjustment.LENS_BLUR_FOCUS -> R.string.blur_focus
        Adjustment.LENS_BLUR_RANGE -> R.string.blur_range
        Adjustment.LENS_BLUR_LIGHTS -> R.string.blur_lights
        Adjustment.DUST -> R.string.adjust_dust
        Adjustment.BLEMISHES -> R.string.blemish_amount
        Adjustment.SKIN_SMOOTH -> R.string.blemish_smooth
        Adjustment.RED_EYE_SIZE -> R.string.red_eye_size
        Adjustment.RED_EYE_DARK -> R.string.red_eye_dark
        Adjustment.MOIRE -> R.string.mask_moire
    }

@get:StringRes
internal val HueBand.label: Int get() = mono.label

@get:StringRes
internal val GradedZone.label: Int
    get() = when (this) {
        GradedZone.SHADOWS -> R.string.zone_darks
        GradedZone.MIDDLE -> R.string.zone_middle
        GradedZone.HIGHLIGHTS -> R.string.zone_lights
        GradedZone.ALL -> R.string.zone_all
    }

/** What [label] leaves out. Null when it says everything. */
@get:StringRes
private val Adjustment.owner: Int?
    get() = when (this) {
        in Adjustment.MONO_RED..Adjustment.MONO_MAGENTA -> R.string.panel_mono
        in Adjustment.MIX_RED_HUE..Adjustment.MIX_MAGENTA_BRIGHTNESS ->
            HueBand.entries.first { this in it.shift..it.brightness }.label
        in Adjustment.GRADE_SHADOWS_HUE..Adjustment.GRADE_ALL_BRIGHTNESS ->
            GradedZone.entries.first { this in it.hue..it.brightness }.label
        Adjustment.GRADE_BLENDING, Adjustment.GRADE_BALANCE -> R.string.panel_grade
        in Adjustment.SHARPEN_RADIUS..Adjustment.SHARPEN_MASK -> R.string.panel_sharpen
        in Adjustment.NOISE_DETAIL..Adjustment.NOISE_CONTRAST -> R.string.panel_noise
        in Adjustment.VIGNETTE_MIDDLE..Adjustment.VIGNETTE_HIGHLIGHTS -> R.string.panel_vignette
        Adjustment.GRAIN_SIZE, Adjustment.GRAIN_ROUGHNESS -> R.string.panel_grain
        in Adjustment.GLOW_STYLE..Adjustment.GLOW_SOFTNESS -> R.string.panel_glow
        in Adjustment.WARP_VERTICAL..Adjustment.WARP_Y -> R.string.panel_perspective
        Adjustment.DEFRINGE_PURPLE, Adjustment.DEFRINGE_GREEN -> R.string.defringe
        Adjustment.RED_EYE_DARK -> R.string.panel_red_eye
        else -> null
    }

/** The name where nothing around it says what it belongs to, such as "Blue saturation". */
@Composable
internal fun Adjustment.fullName(): String = when (this) {
    Adjustment.VIGNETTE -> stringResource(R.string.panel_vignette)
    Adjustment.GRAIN -> stringResource(R.string.panel_grain)
    Adjustment.GLOW -> stringResource(R.string.panel_glow)
    Adjustment.LENS_BLUR -> stringResource(R.string.panel_lens_blur)
    else -> owner?.let { stringResource(R.string.name_of, stringResource(it), stringResource(label)) }
        ?: stringResource(label)
}

@get:StringRes
internal val Filter.label: Int
    get() = when (this) {
        Filter.CLEAR -> R.string.filter_clear
        Filter.WARM -> R.string.filter_warm
        Filter.COOL -> R.string.filter_cool
        Filter.SOFT_FILM -> R.string.filter_soft_film
        Filter.RICH_FILM -> R.string.filter_rich_film
        Filter.FADED_FILM -> R.string.filter_faded_film
        Filter.PORTRAIT -> R.string.filter_portrait
        Filter.LANDSCAPE -> R.string.filter_landscape
        Filter.NIGHT -> R.string.filter_night
        Filter.FOOD -> R.string.filter_food
        Filter.SOFT_MONO -> R.string.filter_soft_mono
        Filter.STRONG_MONO -> R.string.filter_strong_mono
    }

@get:StringRes
internal val Profile.label: Int
    get() = when (this) {
        Profile.VIVID -> R.string.profile_vivid
        Profile.SOFT -> R.string.profile_soft
        Profile.SKIN -> R.string.profile_skin
        Profile.NATURE -> R.string.profile_nature
        Profile.MONO -> R.string.panel_mono
    }

@get:StringRes
internal val GlowStyle.label: Int
    get() = when (this) {
        GlowStyle.SOFT -> R.string.glow_soft
        GlowStyle.DREAM -> R.string.glow_dream
        GlowStyle.RAYS -> R.string.glow_rays
        GlowStyle.STAR -> R.string.glow_star
        GlowStyle.HALO -> R.string.glow_halo
    }

@get:StringRes
internal val LightShape.label: Int
    get() = when (this) {
        LightShape.CIRCLE -> R.string.blur_circle
        LightShape.BUBBLE -> R.string.blur_bubble
        LightShape.PENTAGON -> R.string.blur_pentagon
        LightShape.RING -> R.string.blur_ring
        LightShape.CAT_EYE -> R.string.blur_cat_eye
        LightShape.OVAL -> R.string.blur_oval
    }

@get:StringRes
internal val Thing.label: Int
    get() = when (this) {
        Thing.SUBJECT -> R.string.mask_subject
        Thing.BACKGROUND -> R.string.mask_background
        Thing.SKY -> R.string.mask_sky
        Thing.MOUNTAINS -> R.string.mask_mountains
        Thing.WATER -> R.string.mask_water
        Thing.PLANTS -> R.string.mask_plants
        Thing.BUILDINGS -> R.string.mask_buildings
        Thing.GROUND -> R.string.mask_ground
        Thing.ROADS -> R.string.mask_roads
    }

@get:StringRes
internal val BodyPart.label: Int
    get() = when (this) {
        BodyPart.FACE -> R.string.mask_face
        BodyPart.SKIN -> R.string.mask_skin
        BodyPart.HAIR -> R.string.mask_hair
        BodyPart.CLOTHES -> R.string.mask_clothes
    }

/** What this part of a mask is called. */
@Composable
internal fun Shape.shownName(): String = when (this) {
    is Shape.Painted -> stringResource(R.string.mask_brush)
    is Shape.Linear -> stringResource(R.string.mask_linear)
    is Shape.Radial -> stringResource(R.string.mask_radial)
    is Shape.Colors -> stringResource(R.string.mask_colors)
    is Shape.Brightness -> stringResource(R.string.mask_brightness)
    is Shape.Depth -> stringResource(R.string.mask_depth)
    is Shape.Found -> stringResource(thing.label)
    is Shape.Touched -> stringResource(R.string.mask_object)
    is Shape.Person -> when {
        parts.isNotEmpty() -> parts.sorted().map { stringResource(it.label) }.joinToString()
        number == Shape.Person.EVERYONE -> stringResource(R.string.mask_person)
        else -> stringResource(R.string.mask_person_number, number + 1)
    }
}

/** The name that the user gave, or else what it is made of. */
@Composable
internal fun Mask.shownName(): String = name.ifEmpty { parts.firstOrNull()?.shape?.shownName().orEmpty() }

/** What a repair is called, counting from 1 among those of its kind. */
@Composable
internal fun Repair.shownName(number: Int): String = when (this) {
    is Repair.Erase -> stringResource(if (found is Shape.Person) R.string.erase_person_place else R.string.erase_place, number)
    is Repair.Patch -> stringResource(if (heals) R.string.erase_healed_place else R.string.erase_cloned_place, number)
    is Repair.RedEye -> stringResource(R.string.panel_red_eye)
}
