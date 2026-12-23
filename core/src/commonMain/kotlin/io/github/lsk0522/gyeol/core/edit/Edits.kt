package io.github.lsk0522.gyeol.core.edit

/**
 * A value the user can move.
 *
 * Every value is a whole number so it can be saved and compared exactly.
 *
 * @property id written into saved edits, so it must never change
 */
enum class Adjustment(val id: String, val range: IntRange, val default: Int = 0) {
    /** In hundredths of a stop: 100 is twice the light. */
    EXPOSURE("exposure", -500..500),
    CONTRAST("contrast", -100..100),
    HIGHLIGHTS("highlights", -100..100),
    SHADOWS("shadows", -100..100),
    WHITES("whites", -100..100),
    BLACKS("blacks", -100..100),

    TEMPERATURE("temperature", -100..100),
    TINT("tint", -100..100),
    VIBRANCE("vibrance", -100..100),
    SATURATION("saturation", -100..100),

    TEXTURE("texture", -100..100),
    CLARITY("clarity", -100..100),
    DEHAZE("dehaze", -100..100),

    SHARPEN("sharpen", 0..100),

    /** In tenths of a pixel of the full photo. */
    SHARPEN_RADIUS("sharpen_radius", 5..30, 10),
    SHARPEN_DETAIL("sharpen_detail", 0..100, 25),
    SHARPEN_MASK("sharpen_mask", 0..100),

    NOISE("noise", 0..100),
    NOISE_DETAIL("noise_detail", 0..100, 50),
    NOISE_CONTRAST("noise_contrast", 0..100),
    COLOR_NOISE("color_noise", 0..100),
    COLOR_NOISE_DETAIL("color_noise_detail", 0..100, 50),
    COLOR_NOISE_SMOOTH("color_noise_smooth", 0..100, 50),

    ZONE_HIGHLIGHTS("zone_highlights", -100..100),
    ZONE_LIGHTS("zone_lights", -100..100),
    ZONE_DARKS("zone_darks", -100..100),
    ZONE_SHADOWS("zone_shadows", -100..100),

    /** How much stronger colours get where curves add contrast. */
    CURVE_SATURATION("curve_saturation", -100..100),

    MIX_RED_HUE("mix_red_hue", -100..100),
    MIX_RED_SATURATION("mix_red_saturation", -100..100),
    MIX_RED_BRIGHTNESS("mix_red_brightness", -100..100),
    MIX_ORANGE_HUE("mix_orange_hue", -100..100),
    MIX_ORANGE_SATURATION("mix_orange_saturation", -100..100),
    MIX_ORANGE_BRIGHTNESS("mix_orange_brightness", -100..100),
    MIX_YELLOW_HUE("mix_yellow_hue", -100..100),
    MIX_YELLOW_SATURATION("mix_yellow_saturation", -100..100),
    MIX_YELLOW_BRIGHTNESS("mix_yellow_brightness", -100..100),
    MIX_GREEN_HUE("mix_green_hue", -100..100),
    MIX_GREEN_SATURATION("mix_green_saturation", -100..100),
    MIX_GREEN_BRIGHTNESS("mix_green_brightness", -100..100),
    MIX_AQUA_HUE("mix_aqua_hue", -100..100),
    MIX_AQUA_SATURATION("mix_aqua_saturation", -100..100),
    MIX_AQUA_BRIGHTNESS("mix_aqua_brightness", -100..100),
    MIX_BLUE_HUE("mix_blue_hue", -100..100),
    MIX_BLUE_SATURATION("mix_blue_saturation", -100..100),
    MIX_BLUE_BRIGHTNESS("mix_blue_brightness", -100..100),
    MIX_PURPLE_HUE("mix_purple_hue", -100..100),
    MIX_PURPLE_SATURATION("mix_purple_saturation", -100..100),
    MIX_PURPLE_BRIGHTNESS("mix_purple_brightness", -100..100),
    MIX_MAGENTA_HUE("mix_magenta_hue", -100..100),
    MIX_MAGENTA_SATURATION("mix_magenta_saturation", -100..100),
    MIX_MAGENTA_BRIGHTNESS("mix_magenta_brightness", -100..100),

    /** 1 makes the photo black and white. The others say how bright each colour turns out then. */
    MONO("mono", 0..1),
    MONO_RED("mono_red", -100..100),
    MONO_ORANGE("mono_orange", -100..100),
    MONO_YELLOW("mono_yellow", -100..100),
    MONO_GREEN("mono_green", -100..100),
    MONO_AQUA("mono_aqua", -100..100),
    MONO_BLUE("mono_blue", -100..100),
    MONO_PURPLE("mono_purple", -100..100),
    MONO_MAGENTA("mono_magenta", -100..100),

    /** Hues are degrees on the colour wheel, starting at red. */
    GRADE_SHADOWS_HUE("grade_shadows_hue", 0..359),
    GRADE_SHADOWS_STRENGTH("grade_shadows_strength", 0..100),
    GRADE_SHADOWS_BRIGHTNESS("grade_shadows_brightness", -100..100),
    GRADE_MIDDLE_HUE("grade_middle_hue", 0..359),
    GRADE_MIDDLE_STRENGTH("grade_middle_strength", 0..100),
    GRADE_MIDDLE_BRIGHTNESS("grade_middle_brightness", -100..100),
    GRADE_HIGHLIGHTS_HUE("grade_highlights_hue", 0..359),
    GRADE_HIGHLIGHTS_STRENGTH("grade_highlights_strength", 0..100),
    GRADE_HIGHLIGHTS_BRIGHTNESS("grade_highlights_brightness", -100..100),
    GRADE_ALL_HUE("grade_all_hue", 0..359),
    GRADE_ALL_STRENGTH("grade_all_strength", 0..100),
    GRADE_ALL_BRIGHTNESS("grade_all_brightness", -100..100),
    GRADE_BLENDING("grade_blending", 0..100, 50),
    GRADE_BALANCE("grade_balance", -100..100),

    PRIMARY_SHADOW_TINT("primary_shadow_tint", -100..100),
    PRIMARY_RED_HUE("primary_red_hue", -100..100),
    PRIMARY_RED_SATURATION("primary_red_saturation", -100..100),
    PRIMARY_GREEN_HUE("primary_green_hue", -100..100),
    PRIMARY_GREEN_SATURATION("primary_green_saturation", -100..100),
    PRIMARY_BLUE_HUE("primary_blue_hue", -100..100),
    PRIMARY_BLUE_SATURATION("primary_blue_saturation", -100..100),

    VIGNETTE("vignette", -100..100),
    VIGNETTE_MIDDLE("vignette_middle", 0..100, 50),
    VIGNETTE_ROUNDNESS("vignette_roundness", -100..100),
    VIGNETTE_FEATHER("vignette_feather", 0..100, 50),
    VIGNETTE_HIGHLIGHTS("vignette_highlights", 0..100),

    GRAIN("grain", 0..100),
    GRAIN_SIZE("grain_size", 0..100, 25),
    GRAIN_ROUGHNESS("grain_roughness", 0..100, 50),

    GLOW("glow", 0..100),

    /** The place of a [GlowStyle]. */
    GLOW_STYLE("glow_style", 0..4),
    GLOW_RANGE("glow_range", 0..100, 50),
    GLOW_SPREAD("glow_spread", 0..100, 50),
    GLOW_WARMTH("glow_warmth", -100..100),

    /** Degrees, for the styles with rays. */
    GLOW_ANGLE("glow_angle", -90..90),
    GLOW_SOFTNESS("glow_softness", 0..100, 50),

    WARP_VERTICAL("warp_vertical", -100..100),
    WARP_HORIZONTAL("warp_horizontal", -100..100),

    /** In tenths of a degree. */
    WARP_ROTATE("warp_rotate", -100..100),
    WARP_DISTORTION("warp_distortion", -100..100),
    WARP_ASPECT("warp_aspect", -100..100),
    WARP_SCALE("warp_scale", 50..150, 100),
    WARP_X("warp_x", -100..100),
    WARP_Y("warp_y", -100..100),

    /** 1 enlarges the photo until no empty corners are left. */
    WARP_FILL("warp_fill", 0..1, 1),

    /** 1 moves red and blue, as measured in the photo, back onto green. */
    ABERRATION("aberration", 0..1),
    ABERRATION_RED("aberration_red", -100..100),
    ABERRATION_BLUE("aberration_blue", -100..100),
    DEFRINGE_PURPLE("defringe_purple", 0..100),
    DEFRINGE_PURPLE_RANGE("defringe_purple_range", 0..100, 50),
    DEFRINGE_GREEN("defringe_green", 0..100),
    DEFRINGE_GREEN_RANGE("defringe_green_range", 0..100, 50),

    /** Blurs what is nearer or further than [LENS_BLUR_FOCUS], as a lens with a wide opening does. */
    LENS_BLUR("lens_blur", 0..100),

    /** The place of a [LightShape]. */
    LENS_BLUR_SHAPE("lens_blur_shape", 0..5),

    /** 0 is the furthest place of the photo and 100 the nearest. */
    LENS_BLUR_FOCUS("lens_blur_focus", 0..100, 80),
    LENS_BLUR_RANGE("lens_blur_range", 0..100, 25),
    LENS_BLUR_LIGHTS("lens_blur_lights", 0..100, 50),

    BLEMISHES("blemishes", 0..100),
    SKIN_SMOOTH("skin_smooth", 0..100),
    RED_EYE_SIZE("red_eye_size", 0..100, 50),
    RED_EYE_DARK("red_eye_dark", 0..100, 50),

    /** Coloured patterns that fine cloth gets in photos. */
    MOIRE("moire", 0..100),

    /** How much of what an image model makes of the photo is taken: without its noise, and with sharper edges. */
    AI_NOISE("ai_noise", 0..100),
    AI_SHARPEN("ai_sharpen", 0..100),

    /** 1 saves the photo twice as wide and high, with detail made up by an image model. */
    ENLARGE("enlarge", 0..1),

    /** 1 makes bright places brighter than white on screens that can do that. */
    HDR("hdr", 0..1),
    HDR_AMOUNT("hdr_amount", 0..100, 70),

    /** How far down from white it reaches. */
    HDR_RANGE("hdr_range", 0..100, 40),

    /** In tenths: 40 is four times as bright as white. */
    HDR_PEAK("hdr_peak", 15..80, 40),

    /** 1 undoes what the lens did to the photo, as much as the next two say. */
    LENS_PROFILE("lens_profile", 0..1),
    LENS_DISTORTION("lens_distortion", 0..200, 100),
    LENS_VIGNETTE("lens_vignette", 0..200, 100),

    /** The [LensData.number] of the lens. */
    LENS("lens", 0..0xFFFFFF),

    /** What is known about it, as in [LensFix], in tenths of a thousandth. */
    LENS_BEND("lens_bend", -3000..3000),
    LENS_SHADE("lens_shade", -50_000..50_000),
    LENS_SHADE_FAR("lens_shade_far", -50_000..50_000),

    /** How faint the spots of dust may be that are painted over. */
    DUST("dust", 0..100),
    ;

    companion object {
        private val byId = entries.associateBy { it.id }
        fun find(id: String): Adjustment? = byId[id]
    }
}

/**
 * Everything done to one photo. The photo itself is never changed: this list is applied to it each time.
 *
 * Automatic corrections, filters and presets are to be made of the same values.
 */
@ConsistentCopyVisibility
data class Edits private constructor(
    private val values: Map<Adjustment, Int>,
    val curves: Curves,
    val crop: Crop,
    val pickedColors: List<PickedColor>,
    val profile: LookChoice?,
    val filter: LookChoice?,
    val masks: List<Mask>,
    val repairs: List<Repair>,
) {
    constructor() : this(emptyMap(), Curves(), Crop(), emptyList(), null, null, emptyList(), emptyList())

    operator fun get(adjustment: Adjustment): Int = values[adjustment] ?: adjustment.default

    /** The value as the renderer uses it: -1..1 or 0..1 for a full slider. */
    fun amount(adjustment: Adjustment): Float = this[adjustment] / 100f

    /** Only values that differ from the default are kept, so equal looks are equal edits. */
    fun with(adjustment: Adjustment, value: Int): Edits {
        val inRange = value.coerceIn(adjustment.range)
        return copy(values = if (inRange == adjustment.default) values - adjustment else values + (adjustment to inRange))
    }

    fun with(curves: Curves): Edits = copy(curves = curves)

    fun with(crop: Crop): Edits = copy(crop = crop)

    fun with(pickedColors: List<PickedColor>): Edits = copy(pickedColors = pickedColors.take(PickedColor.LIMIT))

    fun withProfile(profile: LookChoice?): Edits = copy(profile = profile)

    fun withFilter(filter: LookChoice?): Edits = copy(filter = filter)

    fun withMasks(masks: List<Mask>): Edits = copy(masks = masks.take(Mask.LIMIT))

    fun withRepairs(repairs: List<Repair>): Edits = copy(repairs = repairs.take(Repair.LIMIT))

    fun with(vararg changes: Pair<Adjustment, Int>): Edits =
        changes.fold(this) { edits, (adjustment, value) -> edits.with(adjustment, value) }

    fun reset(adjustments: Collection<Adjustment>): Edits = copy(values = values - adjustments.toSet())

    /** Without the crop, the curves, what belongs to single places, and every value that is not [wanted]. */
    internal fun keeping(wanted: (Adjustment) -> Boolean): Edits = copy(
        values = values.filterKeys(wanted), curves = Curves(), crop = Crop(), masks = emptyList(), repairs = emptyList(),
    )

    val isUnchanged: Boolean get() = this == Edits()

    /** Whether anything but the place of things changes. */
    val changesColors: Boolean get() = copy(values = values - Framing, crop = Crop()) != Edits()

    /** Only what decides where things are: the crop, the perspective and the lens. */
    fun framing(): Edits = Edits().copy(values = values.filterKeys { it in Framing }, crop = crop)

    /** What was moved, for a short description of the edit. */
    val changed: List<Adjustment> get() = Adjustment.entries.filter { it in values }

    /** One line of text that [decode] reads back. */
    fun encode(): String = buildList {
        changed.forEach { add("${it.id}=${values[it]}") }
        CurveChannel.entries.forEach { channel ->
            curves[channel].takeIf { !it.isStraight }?.let { add("${channel.id}=${it.encode()}") }
        }
        if (crop != Crop()) add("$CROP=${crop.encode()}")
        pickedColors.forEach { add("$PICKED=${it.encode()}") }
        profile?.let { add("$PROFILE=${it.encode()}") }
        filter?.let { add("$FILTER=${it.encode()}") }
        repairs.forEach { add("$REPAIR=${it.encode()}") }
        masks.forEach { add("$MASK=${it.encode()}") }
    }.joinToString(";")

    companion object {
        private val Framing =
            (Adjustment.entries.filter { it in Adjustment.WARP_VERTICAL..Adjustment.ABERRATION_BLUE } + listOf(
                Adjustment.ENLARGE, Adjustment.LENS_PROFILE, Adjustment.LENS_DISTORTION, Adjustment.LENS, Adjustment.LENS_BEND,
            )).toSet()

        private const val CROP = "crop"
        private const val PICKED = "picked"
        private const val PROFILE = "profile"
        private const val FILTER = "filter"
        private const val REPAIR = "repair"
        private const val MASK = "mask"

        /** Skips what it does not know, so edits saved by a newer version still open. */
        fun decode(text: String): Edits = text.split(';').fold(Edits()) { edits, part ->
            val name = part.substringBefore('=')
            val value = part.substringAfter('=', "")
            val adjustment = Adjustment.find(name)
            val channel = CurveChannel.entries.find { it.id == name }
            when {
                adjustment != null -> value.toIntOrNull()?.let { edits.with(adjustment, it) }
                channel != null -> Curve.decode(value)?.let { edits.with(edits.curves.with(channel, it)) }
                name == CROP -> Crop.decode(value)?.let(edits::with)
                name == PICKED -> PickedColor.decode(value)?.let { edits.with(edits.pickedColors + it) }
                name == PROFILE -> edits.withProfile(LookChoice.decode(value))
                name == FILTER -> edits.withFilter(LookChoice.decode(value))
                name == REPAIR -> Repair.decode(value)?.let { edits.withRepairs(edits.repairs + it) }
                name == MASK -> Mask.decode(value)?.let { edits.withMasks(edits.masks + it) }
                else -> null
            } ?: edits
        }
    }
}
