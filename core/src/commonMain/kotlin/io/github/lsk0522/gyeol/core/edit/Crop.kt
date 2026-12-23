package io.github.lsk0522.gyeol.core.edit

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Maps a place in the result to a place in the photo, both from 0 to 1 with the origin at the top left:
 * `x' = (a x + b y + c) / (g x + h y + 1)`, `y' = (d x + e y + f) / (g x + h y + 1)`.
 *
 * @property bend how much the lens bent straight lines, applied last. See [bent].
 * @property aspect width of the photo divided by its height, for [bend]
 */
data class Placement(
    val a: Float, val b: Float, val c: Float, val d: Float, val e: Float, val f: Float,
    val g: Float = 0f, val h: Float = 0f, val bend: Float = 0f, val aspect: Float = 1f,
) {
    /** Whether straight lines and sizes stay in proportion, so it can be drawn as a plain cut and turn. */
    val isFlat: Boolean get() = g == 0f && h == 0f && bend == 0f

    fun x(x: Float, y: Float): Float = straightX(x, y).let { bent(it, straightY(x, y), it) }
    fun y(x: Float, y: Float): Float = straightY(x, y).let { bent(straightX(x, y), it, it) }

    private fun straightX(x: Float, y: Float) = (a * x + b * y + c) / (g * x + h * y + 1)
    private fun straightY(x: Float, y: Float) = (d * x + e * y + f) / (g * x + h * y + 1)

    /** Moves [value], which is [x] or [y], away from the middle by the square of its distance. Corners are 1 away. */
    private fun bent(x: Float, y: Float, value: Float): Float {
        if (bend == 0f) return value
        val across = (x - 0.5f) * aspect
        val down = y - 0.5f
        val distance = (across * across + down * down) * 4 / (aspect * aspect + 1)
        return 0.5f + (value - 0.5f) * (1 + bend * distance)
    }

    /** The other way: where in the result the place ([x], [y]) of the photo is. */
    fun inResult(x: Float, y: Float): Pair<Float, Float> {
        // How far the bend moved a place depends on where it was before, so that is found by getting closer to it.
        var straightX = x
        var straightY = y
        if (bend != 0f) repeat(UNBENDING_STEPS) {
            val across = (straightX - 0.5f) * aspect
            val down = straightY - 0.5f
            val by = (1 + bend * (across * across + down * down) * 4 / (aspect * aspect + 1)).coerceAtLeast(0.1f)
            straightX = 0.5f + (x - 0.5f) / by
            straightY = 0.5f + (y - 0.5f) / by
        }
        val m = a - straightX * g
        val n = b - straightX * h
        val o = d - straightY * g
        val p = e - straightY * h
        val size = (m * p - n * o).let { if (abs(it) < 1e-9f) 1e-9f else it }
        val right = straightX - c
        val below = straightY - f
        return (right * p - n * below) / size to (m * below - right * o) / size
    }

    private companion object {
        const val UNBENDING_STEPS = 12
    }
}

/** A corner or side of the crop frame: -1 is left or top, 1 is right or bottom, 0 is neither. */
data class FrameHandle(val x: Int, val y: Int)

/**
 * The part of the photo that is kept.
 *
 * The photo is turned by [turns] quarters to the right, then mirrored, then straightened by [angle] around its middle.
 * The frame lies level on top of that. Its place and size are measured against the turned photo's own width and height,
 * from the middle, so (0, 0, 1, 1) is all of it.
 *
 * Sizes in pixels passed to the functions are always those of the upright photo before any of this.
 *
 * @property angle in tenths of a degree, turning the photo to the right
 */
data class Crop(
    val x: Float = 0f,
    val y: Float = 0f,
    val width: Float = 1f,
    val height: Float = 1f,
    val angle: Int = 0,
    val turns: Int = 0,
    val mirrored: Boolean = false,
    val upsideDown: Boolean = false,
    val ratio: CropRatio = CropRatio.FREE,
) {
    private val isSideways get() = turns % 2 == 1

    /** Width and height of the photo once turned. */
    fun turnedSize(photoWidth: Int, photoHeight: Int): Pair<Int, Int> =
        if (isSideways) photoHeight to photoWidth else photoWidth to photoHeight

    /** The size of the result in pixels of the photo. */
    fun resultSize(photoWidth: Int, photoHeight: Int): Pair<Int, Int> {
        val (w, h) = turnedSize(photoWidth, photoHeight)
        return (w * width).roundToInt().coerceAtLeast(1) to (h * height).roundToInt().coerceAtLeast(1)
    }

    /** Where each place in the result comes from. */
    fun placement(photoWidth: Int, photoHeight: Int): Placement = place(photoWidth, photoHeight, x, y, width, height)

    /** Like [placement] for a frame that is as large as the turned photo, to show what is around the crop too. */
    fun placementOfAll(photoWidth: Int, photoHeight: Int): Placement = place(photoWidth, photoHeight, 0f, 0f, 1f, 1f)

    private fun place(photoWidth: Int, photoHeight: Int, x: Float, y: Float, width: Float, height: Float): Placement {
        val (w, h) = turnedSize(photoWidth, photoHeight)
        val cos = cos(radians)
        val sin = sin(radians)
        // From the result to the straightened photo, still measured from its middle.
        val flipX = if (mirrored) -1 else 1
        val flipY = if (upsideDown) -1 else 1
        val ax = flipX * cos * width
        val bx = flipX * sin * height * h / w
        val cx = flipX * (cos * (x - width / 2) + sin * (y - height / 2) * h / w)
        val ay = flipY * -sin * width * w / h
        val by = flipY * cos * height
        val cy = flipY * (-sin * (x - width / 2) * w / h + cos * (y - height / 2))
        // Then the quarter turns back, and the origin to the corner.
        return when (turns) {
            0 -> Placement(ax, bx, cx + .5f, ay, by, cy + .5f)
            1 -> Placement(ay, by, cy + .5f, -ax, -bx, -cx + .5f)
            2 -> Placement(-ax, -bx, -cx + .5f, -ay, -by, -cy + .5f)
            else -> Placement(-ay, -by, -cy + .5f, ax, bx, cx + .5f)
        }
    }

    private val radians get() = (angle / 10.0 * PI / 180).toFloat()

    /** Turns what is seen by a quarter to the right, or to the left. The frame turns with it. */
    fun turned(right: Boolean): Crop = copy(
        x = if (right) -y else y,
        y = if (right) x else -x,
        width = height,
        height = width,
        turns = (turns + if (right) 1 else 3) % 4,
        mirrored = upsideDown,
        upsideDown = mirrored,
        ratio = ratio.turned,
    )

    fun mirroredSideways(): Crop = copy(x = -x, angle = -angle, mirrored = !mirrored)

    fun mirroredUpDown(): Crop = copy(y = -y, angle = -angle, upsideDown = !upsideDown)

    /** Straightens to [angle]. The frame shrinks to stay inside the photo, and grows back when there is room again. */
    fun straightened(angle: Int, photoWidth: Int, photoHeight: Int): Crop {
        val touched = largestScale(photoWidth, photoHeight) < 1.001f
        val next = copy(angle = angle.coerceIn(-MAX_ANGLE, MAX_ANGLE))
        // Growing from the middle can leave more room, so an untouched frame goes back there.
        val middle = if (isCentered) next.copy(x = 0f, y = 0f) else next
        val scale = middle.largestScale(photoWidth, photoHeight)
        return middle.scaled(if (touched) scale else minOf(1f, scale))
    }

    private val isCentered get() = abs(x) < 1e-4f && abs(y) < 1e-4f

    /** The same crop for a photo of another shape, as far as it fits there. */
    fun fittedTo(photoWidth: Int, photoHeight: Int): Crop {
        val (width, height) = resultSize(photoWidth, photoHeight)
        val (turnedWidth, turnedHeight) = turnedSize(photoWidth, photoHeight)
        val keepsShape = ratio == CropRatio.FREE ||
            abs(width / (height * ratio.of(turnedWidth, turnedHeight)) - 1) < 0.02f
        if (!keepsShape) return withRatio(ratio, photoWidth, photoHeight)
        if (largestScale(photoWidth, photoHeight) > 0.999f) return this
        val middle = copy(x = 0f, y = 0f)
        return middle.scaled(minOf(1f, middle.largestScale(photoWidth, photoHeight)))
    }

    /** The largest frame with this ratio, in the middle. */
    fun withRatio(ratio: CropRatio, photoWidth: Int, photoHeight: Int): Crop {
        if (ratio == CropRatio.FREE) return copy(ratio = ratio)
        val (w, h) = turnedSize(photoWidth, photoHeight)
        val wanted = ratio.of(w, h)
        val shape = wanted * h / w
        val frame = copy(
            x = 0f, y = 0f,
            width = minOf(1f, shape), height = minOf(1f, 1 / shape),
            ratio = ratio,
        )
        return frame.scaled(frame.largestScale(photoWidth, photoHeight))
    }

    /** Moves the photo under the frame, as far as the photo goes. */
    fun moved(dx: Float, dy: Float, photoWidth: Int, photoHeight: Int): Crop =
        toward(copy(x = x + dx, y = y + dy), photoWidth, photoHeight)
            .let { it.toward(it.copy(x = x + dx), photoWidth, photoHeight) }
            .let { it.toward(it.copy(y = y + dy), photoWidth, photoHeight) }

    /**
     * Drags one side or corner by ([dx], [dy]) while the opposite one stays.
     *
     * With a fixed [ratio], the other direction follows.
     */
    fun resized(handle: FrameHandle, dx: Float, dy: Float, photoWidth: Int, photoHeight: Int): Crop {
        val (w, h) = turnedSize(photoWidth, photoHeight)
        val smallest = minOf(MIN_PIXELS / minOf(w, h), minOf(width, height))
        var newWidth = (width + handle.x * dx).coerceAtLeast(smallest)
        var newHeight = (height + handle.y * dy).coerceAtLeast(smallest)
        if (ratio != CropRatio.FREE) {
            val shape = width / height
            val followsWidth = handle.y == 0 || handle.x != 0 && abs(newWidth - width) >= abs(newHeight - height) * shape
            if (followsWidth) newHeight = newWidth / shape else newWidth = newHeight * shape
        }
        fun to(newWidth: Float, newHeight: Float) = copy(
            x = x + handle.x * (newWidth - width) / 2,
            y = y + handle.y * (newHeight - height) / 2,
            width = newWidth,
            height = newHeight,
        )
        val all = toward(to(newWidth, newHeight), photoWidth, photoHeight)
        if (ratio != CropRatio.FREE) return all
        // Slides along an edge of the photo instead of getting stuck on it.
        return all
            .let { it.toward(to(newWidth, it.height), photoWidth, photoHeight) }
            .let { it.toward(to(it.width, newHeight), photoWidth, photoHeight) }
    }

    private fun scaled(by: Float) = copy(width = width * by, height = height * by)

    /** How many times larger the frame can get around its middle before a corner leaves the photo. */
    private fun largestScale(photoWidth: Int, photoHeight: Int): Float = room(photoWidth, photoHeight) { sx, sy ->
        Offsets(x, y, sx * width / 2, sy * height / 2)
    }

    /** Goes as far to [other] as every corner stays inside the photo. */
    private fun toward(other: Crop, photoWidth: Int, photoHeight: Int): Crop {
        val part = room(photoWidth, photoHeight) { sx, sy ->
            val fromX = x + sx * width / 2
            val fromY = y + sy * height / 2
            Offsets(fromX, fromY, other.x + sx * other.width / 2 - fromX, other.y + sy * other.height / 2 - fromY)
        }.coerceIn(0f, 1f)
        return if (part == 1f) other else copy(
            x = x + (other.x - x) * part,
            y = y + (other.y - y) * part,
            width = width + (other.width - width) * part,
            height = height + (other.height - height) * part,
        )
    }

    private class Offsets(val fromX: Float, val fromY: Float, val stepX: Float, val stepY: Float)

    /** The smallest number of steps after which one of the four corners reaches an edge of the photo. */
    private inline fun room(photoWidth: Int, photoHeight: Int, corner: (Int, Int) -> Offsets): Float {
        val (w, h) = turnedSize(photoWidth, photoHeight)
        val cos = cos(radians)
        val sin = sin(radians)
        var room = Float.MAX_VALUE
        for (sx in intArrayOf(-1, 1)) for (sy in intArrayOf(-1, 1)) {
            val at = corner(sx, sy)
            // Along the photo's own directions, in pixels.
            val fromX = cos * at.fromX * w + sin * at.fromY * h
            val fromY = -sin * at.fromX * w + cos * at.fromY * h
            val stepX = cos * at.stepX * w + sin * at.stepY * h
            val stepY = -sin * at.stepX * w + cos * at.stepY * h
            room = minOf(room, stepsTo(w / 2f, fromX, stepX), stepsTo(h / 2f, fromY, stepY))
        }
        return room.coerceAtLeast(0f)
    }

    private fun stepsTo(edge: Float, from: Float, step: Float): Float = when {
        step > 1e-4f -> (edge - from) / step
        step < -1e-4f -> (-edge - from) / step
        else -> Float.MAX_VALUE
    }

    internal fun encode(): String =
        listOf(x, y, width, height, angle, turns, if (mirrored) 1 else 0, if (upsideDown) 1 else 0, ratio.id)
            .joinToString(",")

    companion object {
        /** 45 degrees each way; quarter turns cover the rest. */
        const val MAX_ANGLE = 450
        private const val MIN_PIXELS = 64f

        internal fun decode(text: String): Crop? {
            val parts = text.split(',')
            if (parts.size < 9) return null
            val frame = parts.take(4).map { it.toFloatOrNull()?.takeIf(Float::isFinite) ?: return null }
            val (angle, turns, mirrored, upsideDown) = parts.subList(4, 8).map { it.toIntOrNull() ?: return null }
            if (frame[2] !in 0.0001f..1.5f || frame[3] !in 0.0001f..1.5f) return null
            if (angle !in -MAX_ANGLE..MAX_ANGLE || turns !in 0..3) return null
            return Crop(
                frame[0], frame[1], frame[2], frame[3], angle, turns, mirrored == 1, upsideDown == 1,
                CropRatio.entries.find { it.id == parts[8] } ?: CropRatio.FREE,
            )
        }
    }
}

/**
 * The shapes a crop can be held to.
 *
 * @property id written into saved edits, so it must never change
 */
enum class CropRatio(val id: String, private val ratio: Float?) {
    FREE("free", null),
    ORIGINAL("original", null),
    SQUARE("1:1", 1f),
    FOUR_FIVE("4:5", 4f / 5),
    FIVE_FOUR("5:4", 5f / 4),
    THREE_FOUR("3:4", 3f / 4),
    FOUR_THREE("4:3", 4f / 3),
    SIXTEEN_NINE("16:9", 16f / 9),
    NINE_SIXTEEN("9:16", 9f / 16),
    ;

    /** Width divided by height, for a photo of this size. */
    internal fun of(width: Int, height: Int): Float = ratio ?: (width.toFloat() / height)

    /** The same shape lying on its side. */
    val turned: CropRatio
        get() = when (this) {
            FREE, ORIGINAL, SQUARE -> this
            FOUR_FIVE -> FIVE_FOUR
            FIVE_FOUR -> FOUR_FIVE
            THREE_FOUR -> FOUR_THREE
            FOUR_THREE -> THREE_FOUR
            SIXTEEN_NINE -> NINE_SIXTEEN
            NINE_SIXTEEN -> SIXTEEN_NINE
        }
}
