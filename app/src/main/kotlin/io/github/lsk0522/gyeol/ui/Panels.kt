package io.github.lsk0522.gyeol.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.edit.Adjustment
import io.github.lsk0522.gyeol.core.edit.Crop
import io.github.lsk0522.gyeol.core.edit.Curves
import io.github.lsk0522.gyeol.core.edit.Edits
import io.github.lsk0522.gyeol.core.edit.GradedZone
import io.github.lsk0522.gyeol.core.edit.HueBand
import io.github.lsk0522.gyeol.core.edit.Repair
import io.github.lsk0522.gyeol.core.edit.Shape

private fun values(range: ClosedRange<Adjustment>) = Adjustment.entries.filter { it in range }

/** What the area under the photo shows. */
internal enum class Panel(@StringRes val label: Int, val adjustments: List<Adjustment> = emptyList()) {
    FILTERS(R.string.panel_filters),
    PRESETS(R.string.panel_presets),
    MINE(R.string.panel_mine),

    LIGHT(R.string.panel_basic, values(Adjustment.EXPOSURE..Adjustment.BLACKS)),
    CURVE(R.string.panel_curve),
    ZONES(R.string.panel_zones, values(Adjustment.ZONE_HIGHLIGHTS..Adjustment.CURVE_SATURATION)),
    HDR(R.string.panel_hdr, values(Adjustment.HDR..Adjustment.HDR_PEAK)),

    COLOR(R.string.panel_basic, values(Adjustment.TEMPERATURE..Adjustment.SATURATION)),
    MIX(R.string.panel_mix, values(Adjustment.MIX_RED_HUE..Adjustment.MIX_MAGENTA_BRIGHTNESS)),
    PICK(R.string.panel_pick),
    GRADE(R.string.panel_grade, values(Adjustment.GRADE_SHADOWS_HUE..Adjustment.GRADE_BALANCE)),
    MONO(R.string.panel_mono, values(Adjustment.MONO..Adjustment.MONO_MAGENTA)),
    PROFILE(R.string.panel_profile, values(Adjustment.PRIMARY_SHADOW_TINT..Adjustment.PRIMARY_BLUE_SATURATION)),

    TEXTURE(R.string.panel_texture, values(Adjustment.TEXTURE..Adjustment.DEHAZE)),
    VIGNETTE(R.string.panel_vignette, values(Adjustment.VIGNETTE..Adjustment.VIGNETTE_HIGHLIGHTS)),
    GRAIN(R.string.panel_grain, values(Adjustment.GRAIN..Adjustment.GRAIN_ROUGHNESS)),
    GLOW(R.string.panel_glow, values(Adjustment.GLOW..Adjustment.GLOW_SOFTNESS)),

    SHARPEN(R.string.panel_sharpen, values(Adjustment.SHARPEN..Adjustment.SHARPEN_MASK)),
    NOISE(R.string.panel_noise, values(Adjustment.NOISE..Adjustment.COLOR_NOISE_SMOOTH)),
    RESTORE(R.string.panel_restore, listOf(Adjustment.AI_NOISE, Adjustment.AI_SHARPEN, Adjustment.ENLARGE)),

    CROP(R.string.panel_crop),
    WARP(R.string.panel_perspective, values(Adjustment.WARP_VERTICAL..Adjustment.WARP_FILL)),
    MARGINS(R.string.panel_margins),
    LENS(
        R.string.panel_lens,
        values(Adjustment.ABERRATION..Adjustment.DEFRINGE_GREEN_RANGE) + values(Adjustment.LENS_PROFILE..Adjustment.LENS_SHADE_FAR),
    ),

    MOTION(R.string.panel_motion),
    BLUR(R.string.panel_lens_blur, values(Adjustment.LENS_BLUR..Adjustment.LENS_BLUR_LIGHTS)),

    MASK_AREA(R.string.panel_area),
    MASK_LIGHT(R.string.group_light),
    MASK_CURVE(R.string.panel_curve),
    MASK_COLOR(R.string.group_color),
    MASK_GRADE(R.string.panel_grade),
    MASK_EFFECT(R.string.group_effect),
    MASK_DETAIL(R.string.group_detail),

    ERASE_OBJECT(R.string.panel_object),
    HEAL(R.string.panel_heal),
    CLONE(R.string.panel_clone),
    BLEMISH(R.string.panel_blemish, listOf(Adjustment.BLEMISHES, Adjustment.SKIN_SMOOTH)),
    RED_EYE(R.string.panel_red_eye, listOf(Adjustment.RED_EYE_SIZE, Adjustment.RED_EYE_DARK)),
    DUST(R.string.panel_dust, listOf(Adjustment.DUST)),
    PEOPLE(R.string.panel_people),
    EYES(R.string.panel_eyes),

    // Only for videos.
    TRIM(R.string.panel_trim),
    SPEED(R.string.panel_speed),
    ORDER(R.string.panel_order),
    SOUND(R.string.panel_sound),
    ;

    /** What a panel for masks changes, inside of the mask only. */
    val inMask: List<Adjustment>
        get() = when (this) {
            MASK_LIGHT -> LIGHT.adjustments
            MASK_COLOR -> COLOR.adjustments + MIX.adjustments
            MASK_GRADE -> GRADE.adjustments
            MASK_EFFECT -> TEXTURE.adjustments + GRAIN.adjustments + GLOW.adjustments
            MASK_DETAIL -> SHARPEN.adjustments + NOISE.adjustments + Adjustment.MOIRE
            else -> emptyList()
        }

    fun reset(edits: Edits): Edits = when (this) {
        FILTERS -> edits.withFilter(null)
        CURVE -> edits.with(Curves())
        PICK -> edits.with(emptyList())
        PROFILE -> edits.reset(adjustments).withProfile(null)
        CROP -> edits.with(Crop())
        MASK_CURVE -> edits.with(Curves())
        MASK_LIGHT, MASK_COLOR, MASK_GRADE, MASK_EFFECT, MASK_DETAIL -> edits.reset(inMask)
        ERASE_OBJECT, HEAL, CLONE, RED_EYE, PEOPLE -> edits.reset(adjustments).withRepairs(edits.repairs.filterNot { it in this })
        else -> edits.reset(adjustments)
    }

    val group: ToolGroup get() = ToolGroup.entries.first { this in it.panels }

    /** Whether [repair] is made and undone here. */
    operator fun contains(repair: Repair): Boolean = when (repair) {
        is Repair.Erase -> this == if (repair.found is Shape.Person) PEOPLE else ERASE_OBJECT
        is Repair.Patch -> this == if (repair.heals) HEAL else CLONE
        is Repair.RedEye -> this == RED_EYE
    }

    val height: Dp
        get() = when (this) {
            FILTERS, GRAIN, TEXTURE, CROP, ERASE_OBJECT, HEAL, CLONE, BLEMISH, RED_EYE, DUST, PEOPLE, EYES, MARGINS, MOTION -> 208.dp
            MASK_AREA, MASK_LIGHT, MASK_COLOR, MASK_EFFECT, MASK_DETAIL -> 236.dp
            CURVE, ZONES, GRADE, WARP, GLOW -> 312.dp
            else -> 276.dp
        }
}

/** The tools at the bottom. */
internal enum class ToolGroup(
    @StringRes val label: Int, @DrawableRes val icon: Int, @DrawableRes val selectedIcon: Int, vararg val panels: Panel,
) {
    COLLECTION(
        R.string.group_collection, R.drawable.ic_swatches, R.drawable.ic_swatches_fill,
        Panel.FILTERS, Panel.PRESETS, Panel.MINE,
    ),
    LIGHT(R.string.group_light, R.drawable.ic_sun, R.drawable.ic_sun_fill, Panel.LIGHT, Panel.CURVE, Panel.ZONES, Panel.HDR),
    COLOR(
        R.string.group_color, R.drawable.ic_drop, R.drawable.ic_drop_fill,
        Panel.COLOR, Panel.MIX, Panel.PICK, Panel.GRADE, Panel.MONO, Panel.PROFILE,
    ),
    EFFECT(
        R.string.group_effect, R.drawable.ic_sparkle, R.drawable.ic_sparkle_fill,
        Panel.TEXTURE, Panel.VIGNETTE, Panel.GRAIN, Panel.GLOW, Panel.BLUR, Panel.MOTION,
    ),
    DETAIL(
        R.string.group_detail, R.drawable.ic_triangle, R.drawable.ic_triangle_fill,
        Panel.SHARPEN, Panel.NOISE, Panel.RESTORE,
    ),
    CROP(R.string.group_crop, R.drawable.ic_crop, R.drawable.ic_crop_fill, Panel.CROP, Panel.WARP, Panel.LENS, Panel.MARGINS),
    MASK(
        R.string.group_mask, R.drawable.ic_selection_plus, R.drawable.ic_selection_plus_fill,
        Panel.MASK_AREA, Panel.MASK_LIGHT, Panel.MASK_CURVE, Panel.MASK_COLOR, Panel.MASK_GRADE, Panel.MASK_EFFECT,
        Panel.MASK_DETAIL,
    ),
    ERASE(
        R.string.group_erase, R.drawable.ic_eraser, R.drawable.ic_eraser_fill,
        Panel.ERASE_OBJECT, Panel.HEAL, Panel.CLONE, Panel.BLEMISH, Panel.RED_EYE, Panel.DUST,
        Panel.PEOPLE, Panel.EYES,
    ),
    TIME(R.string.group_time, R.drawable.ic_timer, R.drawable.ic_timer_fill, Panel.TRIM, Panel.SPEED, Panel.ORDER),
    SOUND(R.string.group_sound, R.drawable.ic_speaker_high, R.drawable.ic_speaker_high_fill, Panel.SOUND),
    ;

    /** The panels that there are for a photo or for a video. */
    fun panelsFor(isVideo: Boolean): List<Panel> = if (isVideo) panels.filter { it !in PhotoPanels } else panels.toList()

    companion object {
        private val PhotoPanels = setOf(Panel.HDR, Panel.RESTORE, Panel.BLUR, Panel.MOTION, Panel.MARGINS)

        /** The tools for a photo, in their order. */
        val OfPhotos = entries - TIME - SOUND

        /** The tools for a video. */
        val OfVideos = listOf(COLLECTION, TIME, LIGHT, COLOR, EFFECT, DETAIL, CROP, SOUND)
    }
}

/** What touching the photo picks. */
internal enum class Picks { GREY, COLOR }

/** What can be changed about one of the eight colours. */
internal enum class MixValue(@StringRes val label: Int, val of: (HueBand) -> Adjustment) {
    HUE(R.string.adjust_hue, HueBand::shift),
    SATURATION(R.string.adjust_saturation, HueBand::saturation),
    BRIGHTNESS(R.string.adjust_brightness, HueBand::brightness),
}

/** What lies over the editor. */
internal enum class SheetKind {
    HISTORY, VERSIONS, MORE, NAME_VERSION, DELETE_VERSION,
    NEW_PRESET, PASTE, NAME_PRESET, REPLACE_PRESET, DELETE_PRESET, DELETE_FILE, EXPLAIN,
    PEOPLE, LANDSCAPE, MASK, NAME_MASK, ASK_AI,
    LENSES,
}

/** Which tool is open, and what was chosen in it. */
@Stable
internal class EditorState(group: ToolGroup = ToolGroup.LIGHT) {
    var group by mutableStateOf(group)
        private set
    var panel by mutableStateOf(group.panels.first())
        private set

    var picks by mutableStateOf<Picks?>(null)

    /** The chosen one of the eight colours. */
    var band by mutableStateOf(HueBand.RED)

    /** Whether rubbing the photo changes the colour under the finger, and what about it. */
    var rubs by mutableStateOf(false)
    var rubbed by mutableStateOf(MixValue.SATURATION)

    /** The place of the chosen one among the picked colours. */
    var pickedColor by mutableIntStateOf(0)
    var zone by mutableStateOf(GradedZone.SHADOWS)

    /** The place of the chosen preset. */
    var preset by mutableIntStateOf(-1)

    /** Whether colours are shown instead of brightness. Null leaves it to the panel. */
    var showsScope by mutableStateOf<Boolean?>(null)

    /** The place in the picture that is seen larger. */
    var loupe by mutableStateOf(Offset(0.5f, 0.35f))

    var sheet by mutableStateOf<SheetKind?>(null)
        private set

    /** Which preset, version or [Adjustment] the sheet is about. */
    var target by mutableIntStateOf(0)
        private set

    /** What was chosen in the tools for only some places. */
    val places = PlacesState()

    /** What waits for the AI to be turned on. */
    var asked: (() -> Unit)? = null
        private set

    fun open(group: ToolGroup) {
        this.group = group
        open(group.panels.first())
    }

    fun open(panel: Panel) {
        this.panel = panel
        picks = null
        places.enter(panel)
    }

    fun open(sheet: SheetKind?, target: Int = 0) {
        this.sheet = sheet
        this.target = target
        picks = null
    }

    /** Goes to where [adjustment] can be changed. */
    fun open(adjustment: Adjustment) {
        val group = ToolGroup.entries.find { group -> group.panels.any { adjustment in it.adjustments } } ?: return
        this.group = group
        open(group.panels.first { adjustment in it.adjustments })
        HueBand.entries.find { adjustment in it.shift..it.brightness }?.let { band = it }
        GradedZone.entries.find { adjustment in it.hue..it.brightness }?.let { zone = it }
    }

    fun open(group: ToolGroup, panel: Panel) {
        this.group = group
        open(panel)
    }

    fun explain(adjustment: Adjustment) = open(SheetKind.EXPLAIN, adjustment.ordinal)

    /** Does [action] now, or once the user has agreed to turn the AI on. */
    fun withAi(ai: Ai, action: () -> Unit) {
        if (ai.isOn) return action()
        asked = action
        open(SheetKind.ASK_AI)
    }

    companion object {
        val Saver: Saver<EditorState, Any> = listSaver(
            save = {
                listOf(
                    it.group, it.panel, it.picks, it.band, it.rubs, it.rubbed, it.pickedColor, it.zone, it.preset,
                    it.showsScope, it.sheet, it.target, it.places.save(),
                )
            },
            restore = {
                EditorState(it[0] as ToolGroup).apply {
                    panel = it[1] as Panel
                    picks = it[2] as Picks?
                    band = it[3] as HueBand
                    rubs = it[4] as Boolean
                    rubbed = it[5] as MixValue
                    pickedColor = it[6] as Int
                    zone = it[7] as GradedZone
                    preset = it[8] as Int
                    showsScope = it[9] as Boolean?
                    // What the AI was asked for is not known any more.
                    sheet = (it[10] as SheetKind?).takeIf { kind -> kind != SheetKind.ASK_AI }
                    target = it[11] as Int
                    places.restore(it[12] as IntArray)
                }
            },
        )
    }
}

/**
 * Where the editor opens for someone who chose a tool before the photo.
 *
 * @property adjustment the value in [panel] that was looked for
 * @property shape what kind of mask to begin
 */
internal data class ToolStart(val panel: Panel, val adjustment: Adjustment? = null, val shape: Shape? = null) {
    fun save(): List<Any?> = arrayListOf(panel, adjustment, shape?.let(MaskShapes::indexOf))

    companion object {
        val Saver: Saver<ToolStart?, Any> = listSaver({ it?.save().orEmpty() }, ::restore)

        fun restore(saved: List<*>) =
            ToolStart(saved[0] as Panel, saved[1] as Adjustment?, (saved[2] as Int?)?.let(MaskShapes::getOrNull))
    }
}

/** @param group what is open unless [start] says something else */
@Composable
internal fun rememberEditorState(group: ToolGroup, start: ToolStart? = null): EditorState =
    rememberSaveable(saver = EditorState.Saver) {
        EditorState(group).apply {
            if (start != null) open(start.panel.group, start.panel)
            start?.adjustment?.let(::open)
        }
    }
