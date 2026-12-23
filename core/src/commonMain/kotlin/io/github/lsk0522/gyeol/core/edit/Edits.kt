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
) {
    constructor() : this(emptyMap(), Curves(), Crop())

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

    fun reset(adjustments: Collection<Adjustment>): Edits = copy(values = values - adjustments.toSet())

    val isUnchanged: Boolean get() = this == Edits()

    /** Whether anything but the crop changes the picture. */
    val changesColors: Boolean get() = values.isNotEmpty() || !curves.isStraight

    /** What was moved, for a short description of the edit. */
    val changed: List<Adjustment> get() = Adjustment.entries.filter { it in values }

    /** One line of text that [decode] reads back. */
    fun encode(): String = buildList {
        changed.forEach { add("${it.id}=${values[it]}") }
        CurveChannel.entries.forEach { channel ->
            curves[channel].takeIf { !it.isStraight }?.let { add("${channel.id}=${it.encode()}") }
        }
        if (crop != Crop()) add("$CROP=${crop.encode()}")
    }.joinToString(";")

    companion object {
        private const val CROP = "crop"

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
                else -> null
            } ?: edits
        }
    }
}
