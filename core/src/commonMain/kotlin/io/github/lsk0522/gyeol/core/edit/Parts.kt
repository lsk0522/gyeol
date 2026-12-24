package io.github.lsk0522.gyeol.core.edit

/**
 * What belongs together when edits are copied or kept as a preset.
 *
 * @property id written into saved presets, so it must never change
 */
enum class Part(val id: String) {
    FILTER("filter"), LIGHT("light"), CURVE("curve"), COLOR("color"), EFFECT("effect"), DETAIL("detail"), FRAME("frame"),

    /** Masks, repairs and the blurred background. */
    PLACES("places"),
    ;

    companion object {
        /** Every place is different in each photo, so these are only taken along when asked for. */
        val Usual: Set<Part> = entries.toSet() - FRAME - PLACES
    }
}

val Adjustment.part: Part
    get() = when (this) {
        in Adjustment.EXPOSURE..Adjustment.BLACKS -> Part.LIGHT
        in Adjustment.TEMPERATURE..Adjustment.SATURATION -> Part.COLOR
        in Adjustment.TEXTURE..Adjustment.DEHAZE -> Part.EFFECT
        in Adjustment.SHARPEN..Adjustment.COLOR_NOISE_SMOOTH -> Part.DETAIL
        in Adjustment.AI_NOISE..Adjustment.ENLARGE -> Part.DETAIL
        in Adjustment.HDR..Adjustment.HDR_PEAK -> Part.LIGHT
        in Adjustment.ZONE_HIGHLIGHTS..Adjustment.CURVE_SATURATION -> Part.CURVE
        in Adjustment.MIX_RED_HUE..Adjustment.PRIMARY_BLUE_SATURATION -> Part.COLOR
        in Adjustment.VIGNETTE..Adjustment.GLOW_SOFTNESS -> Part.EFFECT
        in Adjustment.LENS_BLUR..Adjustment.MOIRE, Adjustment.DUST -> Part.PLACES
        else -> Part.FRAME
    }

/** How many things of [part] were changed. */
fun Edits.countIn(part: Part): Int = changed.count { it.part == part } + when (part) {
    Part.FILTER -> if (filter != null) 1 else 0
    Part.CURVE -> CurveChannel.entries.count { !curves[it].isStraight }
    Part.COLOR -> pickedColors.count { it.changesAnything } + if (profile != null) 1 else 0
    Part.FRAME -> if (crop != Crop()) 1 else 0
    Part.PLACES -> masks.size + repairs.size
    else -> 0
}

val Edits.changedParts: Set<Part> get() = Part.entries.filter { countIn(it) > 0 }.toSet()

/** These edits with [parts] as they are in [other]. */
fun Edits.taking(other: Edits, parts: Set<Part>): Edits {
    fun values(edits: Edits, wanted: (Part) -> Boolean) = edits.changed.filter { wanted(it.part) }.map { it to edits[it] }
    val all = values(this) { it !in parts } + values(other) { it in parts }
    fun from(part: Part) = if (part in parts) other else this
    return Edits().with(*all.toTypedArray())
        .with(from(Part.CURVE).curves)
        .with(from(Part.FRAME).crop)
        .with(from(Part.COLOR).pickedColors)
        .withProfile(from(Part.COLOR).profile)
        .withFilter(from(Part.FILTER).filter)
        .withMasks(from(Part.PLACES).masks)
        .withRepairs(from(Part.PLACES).repairs)
}

/** What needs a model or a map of its own for each picture. Working that out for every frame of a video would take too long. */
val OnlyForPhotos: Set<Adjustment> = Adjustment.entries.filterTo(HashSet()) {
    it.part == Part.PLACES || it in Adjustment.AI_NOISE..Adjustment.ENLARGE || it in Adjustment.HDR..Adjustment.HDR_PEAK ||
        it in Adjustment.LENS_PROFILE..Adjustment.LENS_SHADE_FAR
}

/** These edits without what only works on photos. A preset that was made on a photo can hold some of it. */
fun Edits.forVideo(): Edits = reset(OnlyForPhotos).withMasks(emptyList()).withRepairs(emptyList())

/** One difference between two steps, for the history. */
sealed interface Change {
    data class Value(val adjustment: Adjustment, val from: Int, val to: Int) : Change
    data class Bend(val channel: CurveChannel) : Change
    data class Frame(val ratio: CropRatio) : Change
    data object Picked : Change
    data class Profiled(val choice: LookChoice?) : Change
    data class Filtered(val choice: LookChoice?) : Change

    /** @property count how many there are now, when one came or went. Null when one was changed. */
    data class Masked(val count: Int?) : Change

    /** @property repair what came last, or null when something was taken back or changed */
    data class Repaired(val repair: Repair?) : Change
}

/** Everything that differs in [next], with what is most worth telling first. */
fun Edits.changesTo(next: Edits): List<Change> = buildList {
    if (filter != next.filter) add(Change.Filtered(next.filter))
    if (profile != next.profile) add(Change.Profiled(next.profile))
    (changed + next.changed).distinct().sorted().forEach { adjustment ->
        val from = this@changesTo[adjustment]
        val to = next[adjustment]
        if (from != to) add(Change.Value(adjustment, from, to))
    }
    CurveChannel.entries.forEach { if (curves[it] != next.curves[it]) add(Change.Bend(it)) }
    if (pickedColors != next.pickedColors) add(Change.Picked)
    if (masks != next.masks) add(Change.Masked(next.masks.size.takeIf { it != masks.size }))
    if (repairs != next.repairs) add(Change.Repaired(next.repairs.lastOrNull().takeIf { next.repairs.size > repairs.size }))
    if (crop != next.crop) add(Change.Frame(next.crop.ratio))
}
