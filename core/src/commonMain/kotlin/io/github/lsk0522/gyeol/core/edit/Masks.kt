package io.github.lsk0522.gyeol.core.edit

import kotlin.math.roundToInt

/**
 * A place in the upright photo before any crop, in steps of which 4095 make its width or height.
 *
 * Whole steps, so that a place is the same after it was written down.
 */
data class Point(val across: Int, val down: Int) {
    val x: Float get() = across / STEPS
    val y: Float get() = down / STEPS

    /** Two letters for each direction. Only for places inside the photo. */
    internal fun encode(): String = buildString {
        for (value in intArrayOf(across, down)) {
            val inside = value.coerceIn(0, MOST)
            append(LETTERS[inside shr 6]).append(LETTERS[inside and 63])
        }
    }

    companion object {
        private const val MOST = 4095
        private const val STEPS = 4095f
        private const val LETTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

        /** Gradients can start a little outside of the photo, but not anywhere. */
        fun at(x: Float, y: Float) =
            Point((x * STEPS).roundToInt().coerceIn(-MOST, 2 * MOST), (y * STEPS).roundToInt().coerceIn(-MOST, 2 * MOST))

        internal fun decodeAll(text: String): List<Point> = text.chunked(4).mapNotNull { letters ->
            val numbers = letters.map { LETTERS.indexOf(it) }
            if (numbers.size < 4 || numbers.any { it < 0 }) null
            else Point(numbers[0] * 64 + numbers[1], numbers[2] * 64 + numbers[3])
        }
    }
}

/** Sizes on a photo are in ten thousandths of its longer side. */
const val SIZE_STEPS = 10_000f

/**
 * One line drawn with a finger.
 *
 * @property radius of the brush, in [SIZE_STEPS]
 * @property feather how much of the brush fades out towards its rim, 0 to 100
 * @property flow how strong it is, 1 to 100
 * @property erases takes away what was painted before
 * @property snaps stays on what looks like the middle of the brush
 */
data class Stroke(
    val points: List<Point>, val radius: Int, val feather: Int = 50, val flow: Int = 100,
    val erases: Boolean = false, val snaps: Boolean = false,
) {
    /** A longer line. Fingers report more places than a line needs. */
    fun through(point: Point, photoWidth: Int, photoHeight: Int): Stroke {
        val last = points.lastOrNull() ?: return copy(points = listOf(point))
        val longest = maxOf(photoWidth, photoHeight)
        val across = (point.x - last.x) * photoWidth / longest
        val down = (point.y - last.y) * photoHeight / longest
        val step = maxOf(radius / SIZE_STEPS / 5, 0.0015f)
        return if (across * across + down * down < step * step) this else copy(points = points + point)
    }

    internal fun encode(): String {
        val ways = (if (erases) 1 else 0) + (if (snaps) 2 else 0)
        return "$radius,$feather,$flow,$ways," + points.joinToString("") { it.encode() }
    }

    companion object {
        internal fun decode(text: String): Stroke? {
            val parts = text.split(',')
            val numbers = parts.take(4).map { it.toIntOrNull() ?: return null }
            if (parts.size < 5) return null
            val points = Point.decodeAll(parts[4]).ifEmpty { return null }
            return Stroke(
                points, numbers[0].coerceIn(1, 10_000), numbers[1].coerceIn(0, 100), numbers[2].coerceIn(1, 100),
                erases = numbers[3] and 1 != 0, snaps = numbers[3] and 2 != 0,
            )
        }
    }
}

/** What the image models can find by themselves. The ids are written into saved edits, so they must never change. */
enum class Thing(val id: String) {
    SUBJECT("subject"), BACKGROUND("background"), SKY("sky"),
    MOUNTAINS("mountains"), WATER("water"), PLANTS("plants"), BUILDINGS("buildings"), GROUND("ground"), ROADS("roads"),
    ;

    companion object {
        /** What there can be in a landscape. */
        val Landscape = listOf(SKY, MOUNTAINS, WATER, PLANTS, BUILDINGS, GROUND, ROADS)
    }
}

/** What can be told apart about a person. */
enum class BodyPart(val id: String) { FACE("face"), SKIN("skin"), HAIR("hair"), CLOTHES("clothes") }

/** One way to say which places are meant. */
sealed interface Shape {
    data class Painted(val strokes: List<Stroke>) : Shape

    /** Full at [from], nothing at [to] and beyond. */
    data class Linear(val from: Point, val to: Point) : Shape

    /**
     * @property width from the middle to the side, in [SIZE_STEPS]
     * @property angle in degrees to the right
     * @property feather how much of it fades out towards the rim, 0 to 100
     */
    data class Radial(val middle: Point, val width: Int, val height: Int, val angle: Int = 0, val feather: Int = 50) : Shape

    /** Everything that looks like one of [colors], which are 0xRRGGBB. */
    data class Colors(val colors: List<Int>, val range: Int = 50) : Shape {
        companion object {
            const val LIMIT = 5
        }
    }

    /** From [from] to [to] out of 100, and fading over [softness] beyond them. */
    data class Brightness(val from: Int, val to: Int, val softness: Int = 20) : Shape

    /** Like [Brightness]. 0 is the furthest place of the photo and 100 the nearest. */
    data class Depth(val from: Int, val to: Int, val softness: Int = 20) : Shape

    data class Found(val thing: Thing) : Shape

    /**
     * @property number which one, from left to right starting at 0, or [EVERYONE]
     * @property parts empty for all of the person
     */
    data class Person(val number: Int, val parts: Set<BodyPart> = emptySet()) : Shape {
        companion object {
            const val EVERYONE = -1
        }
    }

    /** The thing that was touched at [points], or that fills the box between [from] and [to]. */
    data class Touched(val points: List<Point>, val from: Point? = null, val to: Point? = null) : Shape

    /** Whether an image model has to look at the photo first. */
    val needsModel: Boolean get() = this is Depth || this is Found || this is Person || this is Touched
}

/** How a part of a mask goes together with those before it. */
enum class Join(internal val sign: Char) { ADD('+'), SUBTRACT('-'), OVERLAP('*') }

data class MaskPart(val shape: Shape, val join: Join = Join.ADD, val inverted: Boolean = false) {
    internal fun encode(): String {
        val (kind, value) = when (shape) {
            is Shape.Painted -> "paint" to shape.strokes.joinToString("/") { it.encode() }
            is Shape.Linear -> "linear" to numbers(shape.from.across, shape.from.down, shape.to.across, shape.to.down)
            is Shape.Radial -> "radial" to
                numbers(shape.middle.across, shape.middle.down, shape.width, shape.height, shape.angle, shape.feather)
            is Shape.Colors -> "colors" to numbers(shape.range, *shape.colors.toIntArray())
            is Shape.Brightness -> "brightness" to numbers(shape.from, shape.to, shape.softness)
            is Shape.Depth -> "depth" to numbers(shape.from, shape.to, shape.softness)
            is Shape.Found -> "found" to shape.thing.id
            is Shape.Person -> "person" to (listOf("${shape.number}") + shape.parts.sorted().map { it.id }).joinToString(",")
            is Shape.Touched -> "touched" to buildString {
                shape.points.forEach { append(it.encode()) }
                if (shape.from != null && shape.to != null) append(',').append(shape.from.encode()).append(shape.to.encode())
            }
        }
        return "${join.sign}${if (inverted) "!" else ""}$kind:$value"
    }

    companion object {
        private fun numbers(vararg values: Int) = values.joinToString(",")

        internal fun decode(text: String): MaskPart? {
            val join = Join.entries.find { it.sign == text.firstOrNull() } ?: return null
            val inverted = text.startsWith("!", 1)
            val rest = text.drop(if (inverted) 2 else 1)
            return shape(rest.substringBefore(':'), rest.substringAfter(':', ""))?.let { MaskPart(it, join, inverted) }
        }

        private fun shape(kind: String, value: String): Shape? {
            val n = value.split(',').mapNotNull { it.toIntOrNull() }
            fun part(at: Int) = n[at].coerceIn(0, 100)
            return when (kind) {
                "paint" -> value.split('/').mapNotNull(Stroke::decode).ifEmpty { null }?.let { Shape.Painted(it) }
                "linear" -> if (n.size < 4) null else Shape.Linear(Point(n[0], n[1]), Point(n[2], n[3]))
                "radial" -> if (n.size < 6) null else Shape.Radial(
                    Point(n[0], n[1]), n[2].coerceIn(10, 30_000), n[3].coerceIn(10, 30_000), n[4], part(5),
                )
                "colors" -> if (n.size < 2) null else Shape.Colors(n.drop(1).take(Shape.Colors.LIMIT), part(0))
                "brightness" -> if (n.size < 3) null else Shape.Brightness(part(0), part(1), part(2))
                "depth" -> if (n.size < 3) null else Shape.Depth(part(0), part(1), part(2))
                "found" -> Thing.entries.find { it.id == value }?.let { Shape.Found(it) }
                "person" -> n.firstOrNull()?.let { number ->
                    val ids = value.split(',')
                    Shape.Person(number, BodyPart.entries.filter { it.id in ids }.toSet())
                }
                "touched" -> {
                    val points = Point.decodeAll(value.substringBefore(','))
                    val box = Point.decodeAll(value.substringAfter(',', ""))
                    if (points.isEmpty() && box.size < 2) null
                    else Shape.Touched(points, box.getOrNull(0), box.getOrNull(1))
                }
                else -> null
            }
        }
    }
}

/**
 * Some places of a photo, and what is done to only them.
 *
 * @property name empty until the user gives one
 * @property edits the values for these places. Framing and masks in them mean nothing.
 * @property strength how much of [edits] is used, 0 to 100
 * @property feather how far the edge is blurred, 0 to 100
 * @property edge grows the places above 0 and shrinks them below, -100 to 100
 */
data class Mask(
    val parts: List<MaskPart>,
    val name: String = "",
    val edits: Edits = Edits(),
    val strength: Int = 100,
    val isOn: Boolean = true,
    val inverted: Boolean = false,
    val feather: Int = 0,
    val edge: Int = 0,
) {
    constructor(shape: Shape) : this(listOf(MaskPart(shape)))

    val needsModel: Boolean get() = parts.any { it.shape.needsModel }

    /** Only what decides which places are meant. */
    val area: Mask get() = Mask(parts, inverted = inverted, feather = feather, edge = edge)

    val changesSomething: Boolean get() = isOn && strength > 0 && edits.changesColors

    internal fun encode(): String = (
        listOf(
            "${if (isOn) 1 else 0},$strength,${if (inverted) 1 else 0},$feather,$edge", name.escaped(),
            edits.encode().replace(';', '&'),
        ) + parts.map { it.encode() }
        ).joinToString("|")

    companion object {
        /** More than this would make the screen slow. */
        const val LIMIT = 16

        internal fun decode(text: String): Mask? {
            val fields = text.split('|')
            if (fields.size < 4) return null
            val n = fields[0].split(',').map { it.toIntOrNull() ?: return null }
            if (n.size < 5) return null
            // A part that this version does not know would leave the wrong places.
            val parts = fields.drop(3).map { MaskPart.decode(it) ?: return null }
            return Mask(
                parts, fields[1].unescaped(), Edits.decode(fields[2].replace('&', ';')),
                n[1].coerceIn(0, 100), n[0] == 1, n[2] == 1, n[3].coerceIn(0, 100), n[4].coerceIn(-100, 100),
            )
        }
    }
}

/** Signs that hold saved edits together, and so cannot be in a name. */
private const val SIGNS = "%;|&="

private fun String.escaped(): String =
    oneLine().map { if (it in SIGNS) "%${SIGNS.indexOf(it)}" else "$it" }.joinToString("")

private fun String.unescaped(): String =
    SIGNS.indices.reversed().fold(this) { text, sign -> text.replace("%$sign", "${SIGNS[sign]}") }
