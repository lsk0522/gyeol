package io.github.lsk0522.gyeol.ui

import androidx.annotation.StringRes
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.edit.Adjustment
import io.github.lsk0522.gyeol.core.edit.GradedZone
import io.github.lsk0522.gyeol.core.edit.HueBand

/** Whether the AI has to look at the photo for it. */
internal val Adjustment.needsAi: Boolean
    get() = this in Adjustment.LENS_BLUR..Adjustment.LENS_BLUR_LIGHTS || this == Adjustment.BLEMISHES || this == Adjustment.SKIN_SMOOTH

/** What the value does, in words for someone who has never edited a photo. */
@get:StringRes
internal val Adjustment.help: Int
    get() = when (this) {
        Adjustment.EXPOSURE -> R.string.help_exposure
        Adjustment.CONTRAST -> R.string.help_contrast
        Adjustment.HIGHLIGHTS -> R.string.help_highlights
        Adjustment.SHADOWS -> R.string.help_shadows
        Adjustment.WHITES -> R.string.help_whites
        Adjustment.BLACKS -> R.string.help_blacks
        Adjustment.TEMPERATURE -> R.string.help_temperature
        Adjustment.TINT -> R.string.help_tint
        Adjustment.VIBRANCE -> R.string.help_vibrance
        Adjustment.SATURATION -> R.string.help_saturation
        Adjustment.TEXTURE -> R.string.help_texture
        Adjustment.CLARITY -> R.string.help_clarity
        Adjustment.DEHAZE -> R.string.help_dehaze
        Adjustment.SHARPEN -> R.string.help_sharpen
        Adjustment.SHARPEN_RADIUS -> R.string.help_sharpen_radius
        Adjustment.SHARPEN_DETAIL -> R.string.help_sharpen_detail
        Adjustment.SHARPEN_MASK -> R.string.help_sharpen_mask
        Adjustment.NOISE -> R.string.help_noise
        Adjustment.NOISE_DETAIL -> R.string.help_noise_detail
        Adjustment.NOISE_CONTRAST -> R.string.help_noise_contrast
        Adjustment.COLOR_NOISE -> R.string.help_color_noise
        Adjustment.COLOR_NOISE_DETAIL -> R.string.help_color_noise_detail
        Adjustment.COLOR_NOISE_SMOOTH -> R.string.help_color_noise_smooth
        Adjustment.ZONE_HIGHLIGHTS,
        Adjustment.ZONE_LIGHTS,
        Adjustment.ZONE_DARKS,
        Adjustment.ZONE_SHADOWS,
        -> R.string.help_zones
        Adjustment.CURVE_SATURATION -> R.string.help_curve_saturation
        Adjustment.MONO -> R.string.help_mono
        Adjustment.GRADE_BLENDING -> R.string.help_grade_blending
        Adjustment.GRADE_BALANCE -> R.string.help_grade_balance
        Adjustment.PRIMARY_SHADOW_TINT -> R.string.help_primary_tint
        Adjustment.PRIMARY_RED_HUE,
        Adjustment.PRIMARY_GREEN_HUE,
        Adjustment.PRIMARY_BLUE_HUE,
        -> R.string.help_primary_hue
        Adjustment.PRIMARY_RED_SATURATION,
        Adjustment.PRIMARY_GREEN_SATURATION,
        Adjustment.PRIMARY_BLUE_SATURATION,
        -> R.string.help_primary_saturation
        Adjustment.VIGNETTE -> R.string.help_vignette
        Adjustment.VIGNETTE_MIDDLE -> R.string.help_vignette_middle
        Adjustment.VIGNETTE_ROUNDNESS -> R.string.help_vignette_roundness
        Adjustment.VIGNETTE_FEATHER -> R.string.help_vignette_feather
        Adjustment.VIGNETTE_HIGHLIGHTS -> R.string.help_vignette_highlights
        Adjustment.GRAIN -> R.string.help_grain
        Adjustment.GRAIN_SIZE -> R.string.help_grain_size
        Adjustment.GRAIN_ROUGHNESS -> R.string.help_grain_roughness
        Adjustment.GLOW -> R.string.help_glow
        Adjustment.GLOW_STYLE -> R.string.help_glow_style
        Adjustment.GLOW_RANGE -> R.string.help_glow_range
        Adjustment.GLOW_SPREAD -> R.string.help_glow_spread
        Adjustment.GLOW_WARMTH -> R.string.help_glow_warmth
        Adjustment.GLOW_ANGLE -> R.string.help_glow_angle
        Adjustment.GLOW_SOFTNESS -> R.string.help_glow_softness
        Adjustment.WARP_VERTICAL -> R.string.help_warp_vertical
        Adjustment.WARP_HORIZONTAL -> R.string.help_warp_horizontal
        Adjustment.WARP_ROTATE -> R.string.help_warp_rotate
        Adjustment.WARP_DISTORTION -> R.string.help_warp_distortion
        Adjustment.WARP_ASPECT -> R.string.help_warp_aspect
        Adjustment.WARP_SCALE -> R.string.help_warp_scale
        Adjustment.WARP_X, Adjustment.WARP_Y -> R.string.help_warp_place
        Adjustment.WARP_FILL -> R.string.help_warp_fill
        Adjustment.ABERRATION, Adjustment.ABERRATION_RED, Adjustment.ABERRATION_BLUE -> R.string.help_aberration
        Adjustment.DEFRINGE_PURPLE, Adjustment.DEFRINGE_GREEN -> R.string.help_defringe
        Adjustment.DEFRINGE_PURPLE_RANGE, Adjustment.DEFRINGE_GREEN_RANGE -> R.string.help_defringe_range
        Adjustment.LENS_BLUR -> R.string.help_lens_blur
        Adjustment.LENS_BLUR_SHAPE -> R.string.help_lens_blur_shape
        Adjustment.LENS_BLUR_FOCUS -> R.string.help_lens_blur_focus
        Adjustment.LENS_BLUR_RANGE -> R.string.help_lens_blur_range
        Adjustment.LENS_BLUR_LIGHTS -> R.string.help_lens_blur_lights
        Adjustment.BLEMISHES -> R.string.help_blemishes
        Adjustment.SKIN_SMOOTH -> R.string.help_skin_smooth
        Adjustment.RED_EYE_SIZE -> R.string.help_red_eye_size
        Adjustment.RED_EYE_DARK -> R.string.help_red_eye_dark
        Adjustment.MOIRE -> R.string.help_moire
        Adjustment.AI_NOISE -> R.string.help_ai_noise
        Adjustment.AI_SHARPEN -> R.string.help_ai_sharpen
        Adjustment.ENLARGE -> R.string.help_enlarge
        Adjustment.HDR -> R.string.hdr_hint_note
        Adjustment.HDR_AMOUNT -> R.string.help_hdr_amount
        Adjustment.HDR_RANGE -> R.string.help_hdr_range
        Adjustment.HDR_PEAK -> R.string.help_hdr_peak
        Adjustment.LENS_PROFILE, Adjustment.LENS, Adjustment.LENS_BEND, Adjustment.LENS_SHADE, Adjustment.LENS_SHADE_FAR,
        -> R.string.help_lens_profile
        Adjustment.LENS_DISTORTION -> R.string.help_lens_distortion
        Adjustment.LENS_VIGNETTE -> R.string.help_lens_vignette
        Adjustment.DUST -> R.string.help_dust
        else -> when {
            HueBand.entries.any { this == it.shift } -> R.string.help_mix_hue
            HueBand.entries.any { this == it.saturation } -> R.string.help_mix_saturation
            HueBand.entries.any { this == it.brightness } -> R.string.help_mix_brightness
            HueBand.entries.any { this == it.mono } -> R.string.help_mono_mix
            GradedZone.entries.any { this == it.hue } -> R.string.help_grade_hue
            GradedZone.entries.any { this == it.strength } -> R.string.help_grade_strength
            GradedZone.entries.any { this == it.brightness } -> R.string.help_grade_brightness
            else -> error("No help for $this")
        }
    }
