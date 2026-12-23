package io.github.lsk0522.gyeol.core.edit

import kotlin.math.abs
import kotlin.math.roundToInt

/** @property id written into saved edits, so it must never change */
enum class CurveChannel(val id: String) { ALL("curve"), RED("curve_red"), GREEN("curve_green"), BLUE("curve_blue") }

/** Both sides go from 0 (black) to 255 (white). */
data class CurvePoint(val input: Int, val output: Int)

/**
 * A line from dark to bright through [points], ordered by input.
 *
 * It never swings past its points, so raising one part does not darken another.
 */
data class Curve(val points: List<CurvePoint> = Straight) {
    init {
        require(points.size >= 2) { "A curve needs two ends" }
        require(points.zipWithNext().all { (a, b) -> a.input < b.input }) { "Points must be in order: $points" }
    }

    val isStraight: Boolean get() = points == Straight

    /** The output, 0..1, for an input of 0..1. Flat outside the first and last point. */
    operator fun invoke(input: Float): Float {
        val x = input * MAX
        if (x <= points.first().input) return points.first().output / MAX
        if (x >= points.last().input) return points.last().output / MAX
        val next = points.indexOfFirst { it.input > x }
        val (x0, y0) = points[next - 1]
        val (x1, y1) = points[next]
        val width = (x1 - x0).toFloat()
        val t = (x - x0) / width
        val a = (1 + 2 * t) * (1 - t) * (1 - t) * y0 + t * (1 - t) * (1 - t) * width * slopes[next - 1]
        val b = t * t * (3 - 2 * t) * y1 + t * t * (t - 1) * width * slopes[next]
        return ((a + b) / MAX).coerceIn(0f, 1f)
    }

    /** The slope at each point, chosen so the line keeps rising or falling between points (Fritsch and Butland). */
    private val slopes: List<Float> by lazy {
        val steps = points.zipWithNext { a, b -> (b.output - a.output).toFloat() / (b.input - a.input) }
        points.indices.map { i ->
            when {
                i == 0 -> steps.first()
                i == points.lastIndex -> steps.last()
                steps[i - 1] * steps[i] <= 0 -> 0f
                else -> 2 * steps[i - 1] * steps[i] / (steps[i - 1] + steps[i])
            }
        }
    }

    /** Puts a point on the line at [input]. Returns this curve when there is no room for one. */
    fun add(input: Int): Curve {
        val at = input.coerceIn(0, MAX.toInt())
        if (points.size >= MAX_POINTS || points.any { abs(it.input - at) < MIN_GAP }) return this
        val point = CurvePoint(at, (this(at / MAX) * MAX).roundToInt())
        return Curve((points + point).sortedBy { it.input })
    }

    /** Moves the point at [index], but never past its neighbours. */
    fun move(index: Int, to: CurvePoint): Curve {
        val low = if (index == 0) 0 else points[index - 1].input + MIN_GAP
        val high = if (index == points.lastIndex) MAX.toInt() else points[index + 1].input - MIN_GAP
        val point = CurvePoint(to.input.coerceIn(low, high), to.output.coerceIn(0, MAX.toInt()))
        return Curve(points.toMutableList().also { it[index] = point })
    }

    /** The two ends always stay. */
    fun canRemove(index: Int): Boolean = index in 1 until points.lastIndex

    fun remove(index: Int): Curve = if (canRemove(index)) Curve(points - points[index]) else this

    internal fun encode(): String = points.joinToString(" ") { "${it.input},${it.output}" }

    companion object {
        const val MIN_GAP = 6
        const val MAX_POINTS = 12
        private const val MAX = 255f
        private val Straight = listOf(CurvePoint(0, 0), CurvePoint(255, 255))

        internal fun decode(text: String): Curve? {
            val points = text.split(' ').map { pair ->
                val input = pair.substringBefore(',').toIntOrNull() ?: return null
                val output = pair.substringAfter(',').toIntOrNull() ?: return null
                if (input !in 0..255 || output !in 0..255) return null
                CurvePoint(input, output)
            }
            return if (points.size in 2..MAX_POINTS && points.zipWithNext().all { (a, b) -> a.input < b.input }) {
                Curve(points)
            } else {
                null
            }
        }
    }
}

/** The curve for brightness and one for each colour, applied after it. */
data class Curves(
    val all: Curve = Curve(),
    val red: Curve = Curve(),
    val green: Curve = Curve(),
    val blue: Curve = Curve(),
) {
    val isStraight: Boolean get() = this == Curves()

    operator fun get(channel: CurveChannel): Curve = when (channel) {
        CurveChannel.ALL -> all
        CurveChannel.RED -> red
        CurveChannel.GREEN -> green
        CurveChannel.BLUE -> blue
    }

    fun with(channel: CurveChannel, curve: Curve): Curves = when (channel) {
        CurveChannel.ALL -> copy(all = curve)
        CurveChannel.RED -> copy(red = curve)
        CurveChannel.GREEN -> copy(green = curve)
        CurveChannel.BLUE -> copy(blue = curve)
    }
}
