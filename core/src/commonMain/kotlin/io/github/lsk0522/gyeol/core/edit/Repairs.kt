package io.github.lsk0522.gyeol.core.edit

/** Something in the photo that is painted over before anything else is done to it. */
sealed interface Repair {
    /**
     * Covers what was painted with another place of the photo.
     *
     * @property heals whether its colours are fitted to what is around, instead of being copied as they are
     * @property across how far to the side that place is, in steps of [Point]
     * @property opacity 1 to 100
     */
    data class Patch(
        val stroke: Stroke, val across: Int, val down: Int, val heals: Boolean = true, val opacity: Int = 100,
    ) : Repair

    /**
     * Takes a thing away and makes up what could be behind it.
     *
     * @property strokes what was painted
     * @property found what a model has to find: something that was touched, or a [Shape.Person]
     */
    data class Erase(val strokes: List<Stroke>, val found: Shape? = null) : Repair

    /** @property radius of the eye that shines red, in [SIZE_STEPS] */
    data class RedEye(val middle: Point, val radius: Int) : Repair

    /** Whether an image model takes part. */
    val needsModel: Boolean get() = this is Erase

    /** Somewhere in the middle of it, to mark it. */
    val place: Point
        get() = when (this) {
            is Patch -> stroke.points.middle()
            is Erase -> (strokes.flatMap { it.points } + (found as? Shape.Touched)?.points.orEmpty()).middle()
            is RedEye -> middle
        }

    companion object {
        const val LIMIT = 200

        private fun List<Point>.middle(): Point {
            if (isEmpty()) return Point(0, 0)
            return Point(sumOf { it.across } / size, sumOf { it.down } / size)
        }

        internal fun decode(text: String): Repair? {
            val fields = text.substringAfter(':', "").split('|')
            return when (text.substringBefore(':')) {
                "patch" -> {
                    val n = fields[0].split(',').map { it.toIntOrNull() ?: return null }
                    if (n.size < 4) return null
                    Stroke.decode(fields.getOrNull(1) ?: return null)
                        ?.let { Patch(it, n[0], n[1], heals = n[2] == 1, opacity = n[3].coerceIn(1, 100)) }
                }
                "erase" -> {
                    val found = fields.getOrNull(1)?.let(MaskPart::decode)?.shape?.takeIf { it is Shape.Touched || it is Shape.Person }
                    val strokes = fields[0].split('/').mapNotNull(Stroke::decode)
                    if (strokes.isEmpty() && found == null) null else Erase(strokes, found)
                }
                "redeye" -> {
                    val n = fields[0].split(',').map { it.toIntOrNull() ?: return null }
                    if (n.size < 3) null else RedEye(Point(n[0], n[1]), n[2].coerceIn(1, 10_000))
                }
                else -> null
            }
        }
    }
}

internal fun Repair.encode(): String = when (this) {
    is Repair.Patch -> "patch:$across,$down,${if (heals) 1 else 0},$opacity|${stroke.encode()}"
    is Repair.Erase -> "erase:" + strokes.joinToString("/") { it.encode() } +
        (found?.let { "|" + MaskPart(it).encode() }.orEmpty())
    is Repair.RedEye -> "redeye:${middle.across},${middle.down},$radius"
}

/** Whether the pixels of the photo itself are changed, before light and colour. */
val Edits.repairsPhoto: Boolean
    get() = restoresPhoto || repairsPlaces

/** Whether an image model works on all of the photo first. */
val Edits.restoresPhoto: Boolean get() = this[Adjustment.AI_NOISE] > 0 || this[Adjustment.AI_SHARPEN] > 0

/** Whether anything is painted over. */
val Edits.repairsPlaces: Boolean
    get() = repairs.isNotEmpty() || this[Adjustment.BLEMISHES] > 0 || this[Adjustment.SKIN_SMOOTH] > 0 ||
        this[Adjustment.DUST] > 0

/** What image models do to all of the photo. */
val RestoredValues = listOf(Adjustment.AI_NOISE, Adjustment.AI_SHARPEN)

private val RepairValues = RestoredValues + listOf(
    Adjustment.BLEMISHES, Adjustment.SKIN_SMOOTH, Adjustment.RED_EYE_SIZE, Adjustment.RED_EYE_DARK,
    Adjustment.DUST,
)

/** Only what changes the pixels of the photo itself. */
val Edits.repairWork: Edits
    get() = Edits().withRepairs(repairs).with(
        *RepairValues.map { it to this[it] }.toTypedArray(),
    )

val Edits.blursLens: Boolean get() = this[Adjustment.LENS_BLUR] > 0
