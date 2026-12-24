package io.github.lsk0522.gyeol.core.edit

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Which places a mask means, lying over the whole photo.
 *
 * @property lines four numbers for each place, to be read as in [edgeLines]
 */
class MaskMap(val width: Int, val height: Int, val lines: FloatArray)

/**
 * Works out masks on a small copy of one photo.
 *
 * @param found what an image model found, on a grid like [picture], or null while it is not known
 */
class MaskMaker(private val picture: Picture, private val found: (Shape) -> Cover?) {
    /** A smaller copy for while a finger moves. */
    private val quickPicture by lazy {
        val shrink = minOf(1f, QUICK_EDGE / maxOf(picture.width, picture.height))
        picture.shrunk(
            (picture.width * shrink).roundToInt().coerceAtLeast(1), (picture.height * shrink).roundToInt().coerceAtLeast(1),
        )
    }

    /** What was painted before the line that is being drawn right now. */
    private var painted: Triple<List<Stroke>, Int, Cover>? = null

    /** Null while an image model is still needed for it. */
    fun map(mask: Mask, isQuick: Boolean = false): MaskMap? {
        val on = if (isQuick) quickPicture else picture
        val cover = cover(mask, on) ?: return null
        val followsEdges = mask.parts.any { it.shape.followsEdges }
        val lines = if (followsEdges) {
            on.edgeLines(cover, maxOf(1, longest(on) / 500), FLAT)
        } else {
            FloatArray(cover.values.size * 4) { if (it % 4 == 3) cover.values[it / 4] else 0f }
        }
        return MaskMap(on.width, on.height, lines)
    }

    /** The mask itself, on a grid like the photo's small copy. */
    fun cover(mask: Mask): Cover? = cover(mask, picture)

    private fun cover(mask: Mask, on: Picture): Cover? {
        var all = Cover(on.width, on.height)
        for (part in mask.parts) {
            val shape = shape(part.shape, on) ?: return null
            val cover = if (part.inverted) shape.map { 1 - it } else shape
            all = when (part.join) {
                Join.ADD -> all.with(cover) { before, now -> maxOf(before, now) }
                Join.SUBTRACT -> all.with(cover) { before, now -> minOf(before, 1 - now) }
                Join.OVERLAP -> all.with(cover) { before, now -> minOf(before, now) }
            }
        }
        if (mask.edge != 0) {
            val by = mask.edge / 100f * longest(on) * MOST_GROWN
            all = all.grown(by.roundToInt()).blurred(abs(by) / 4)
        }
        if (mask.feather > 0) all = all.blurred(mask.feather / 100f * longest(on) * MOST_FEATHER)
        return if (mask.inverted) all.map { 1 - it } else all
    }

    private fun shape(shape: Shape, on: Picture): Cover? = when (shape) {
        is Shape.Painted -> painted(shape.strokes, on)
        is Shape.Linear -> linear(shape, on)
        is Shape.Radial -> radial(shape, on)
        is Shape.Colors -> on.lookingLike(shape)
        is Shape.Brightness -> between(shape.from, shape.to, shape.softness).let { inside ->
            Cover(on.width, on.height, FloatArray(on.pixels.size) { inside(on.brightnessAt(it)) })
        }
        is Shape.Depth -> found(shape)?.resized(on.width, on.height)?.map(between(shape.from, shape.to, shape.softness))
        is Shape.Found, is Shape.Person, is Shape.Touched -> found(shape)?.resized(on.width, on.height)
    }

    private fun painted(strokes: List<Stroke>, on: Picture): Cover {
        val before = strokes.dropLast(1)
        val start = painted?.takeIf { it.first == before && it.second == on.width }?.third
            ?: before.fold(Cover(on.width, on.height)) { cover, stroke -> cover.painted(stroke, on) }
        painted = Triple(before, on.width, start)
        return strokes.lastOrNull()?.let { start.painted(it, on) } ?: start
    }

    private fun linear(shape: Shape.Linear, on: Picture): Cover {
        val startX = shape.from.x * on.width
        val startY = shape.from.y * on.height
        val wayX = shape.to.x * on.width - startX
        val wayY = shape.to.y * on.height - startY
        val square = (wayX * wayX + wayY * wayY).coerceAtLeast(1f)
        return cover(on) { x, y -> 1 - smooth(0f, 1f, ((x - startX) * wayX + (y - startY) * wayY) / square) }
    }

    private fun radial(shape: Shape.Radial, on: Picture): Cover {
        val middleX = shape.middle.x * on.width
        val middleY = shape.middle.y * on.height
        val width = (shape.width / SIZE_STEPS * longest(on)).coerceAtLeast(0.5f)
        val height = (shape.height / SIZE_STEPS * longest(on)).coerceAtLeast(0.5f)
        val angle = shape.angle * PI.toFloat() / 180
        val cos = cos(angle)
        val sin = sin(angle)
        // At least one pixel of softness, or the rim would have steps.
        val start = minOf(1 - shape.feather / 100f, 1 - 1.5f / minOf(width, height)).coerceAtLeast(0f)
        return cover(on) { x, y ->
            val across = ((x - middleX) * cos + (y - middleY) * sin) / width
            val down = ((y - middleY) * cos - (x - middleX) * sin) / height
            1 - smooth(start, 1f, sqrt(across * across + down * down))
        }
    }

    private inline fun cover(on: Picture, value: (Float, Float) -> Float) = Cover(
        on.width, on.height, FloatArray(on.pixels.size) { value(it % on.width + 0.5f, it / on.width + 0.5f) },
    )

    companion object {
        private const val QUICK_EDGE = 448f

        /** Of the longer side, for sliders at their end. */
        private const val MOST_FEATHER = 0.04f
        private const val MOST_GROWN = 0.03f

        /** How much variation in colour is not an edge, squared. */
        private const val FLAT = 0.0004f

        private fun longest(on: Picture) = maxOf(on.width, on.height)

        private val Shape.followsEdges
            get() = when (this) {
                is Shape.Painted -> strokes.any { it.snaps }
                is Shape.Linear, is Shape.Radial -> false
                else -> true
            }

        /** 1 from [from] to [to] out of 100, and less beyond. */
        internal fun between(from: Int, to: Int, softness: Int): (Float) -> Float {
            val low = minOf(from, to) / 100f
            val high = maxOf(from, to) / 100f
            val soft = 0.01f + softness / 100f * 0.5f
            return { value ->
                // The ends of the scale stay in, however soft it is.
                val above = if (low <= 0f) 1f else smooth(low - soft, low, value)
                val below = if (high >= 1f) 1f else 1 - smooth(high, high + soft, value)
                minOf(above, below)
            }
        }
    }
}

internal fun Picture.brightnessAt(place: Int): Float {
    val pixel = pixels[place]
    return (RED_WEIGHT * (pixel shr 16 and 0xFF) + GREEN_WEIGHT * (pixel shr 8 and 0xFF) + BLUE_WEIGHT * (pixel and 0xFF)) / 255f
}

/** The colours in a form in which equal distances look equally different. */
private object Seen {
    private val lights = FloatArray(256) { toLight(it / 255f) }

    fun of(pixel: Int) = Oklab.ofLight(lights[pixel shr 16 and 0xFF], lights[pixel shr 8 and 0xFF], lights[pixel and 0xFF])
}

private fun Picture.lookingLike(shape: Shape.Colors): Cover {
    val wanted = shape.colors.map(Seen::of)
    val reach = 0.02f + 0.0016f * shape.range
    return Cover(width, height, FloatArray(pixels.size) { i ->
        val seen = Seen.of(pixels[i])
        val nearest = wanted.minOf { color ->
            val light = (seen.brightness - color.brightness) * 0.45f
            val a = seen.a - color.a
            val b = seen.b - color.b
            // Tells greys from colours, and one hue from the next.
            sqrt(light * light + a * a + b * b)
        }
        1 - smooth(reach * 0.6f, reach * 1.4f, nearest)
    })
}

/** With one more line of paint, or of the eraser, on top. */
private fun Cover.painted(stroke: Stroke, on: Picture): Cover {
    val radius = maxOf(stroke.radius / SIZE_STEPS * maxOf(width, height), 0.6f)
    val fresh = FloatArray(values.size)
    // Where the brush is strongest. Its rim is never sharper than a pixel.
    val hard = minOf(1 - stroke.feather / 100f, 1 - 1 / (radius + 1))
    val places = stroke.points.map { it.x * width to it.y * height }

    fun fill(fromX: Float, fromY: Float, toX: Float, toY: Float, color: Int) {
        val wayX = toX - fromX
        val wayY = toY - fromY
        val square = wayX * wayX + wayY * wayY
        val left = (minOf(fromX, toX) - radius).toInt().coerceIn(0, width)
        val right = (maxOf(fromX, toX) + radius + 1).toInt().coerceIn(0, width)
        val top = (minOf(fromY, toY) - radius).toInt().coerceIn(0, height)
        val bottom = (maxOf(fromY, toY) + radius + 1).toInt().coerceIn(0, height)
        for (y in top until bottom) for (x in left until right) {
            val dx = x + 0.5f - fromX
            val dy = y + 0.5f - fromY
            val along = if (square == 0f) 0f else ((dx * wayX + dy * wayY) / square).coerceIn(0f, 1f)
            val awayX = dx - along * wayX
            val awayY = dy - along * wayY
            val away = sqrt(awayX * awayX + awayY * awayY) / radius
            if (away >= 1) continue
            var amount = 1 - smooth(hard, 1f, away)
            val at = y * width + x
            if (stroke.snaps) amount *= likeness(on.pixels[at], color)
            if (amount > fresh[at]) fresh[at] = amount
        }
    }

    places.forEachIndexed { i, (x, y) ->
        val (fromX, fromY) = places[maxOf(0, i - 1)]
        if (stroke.snaps) {
            // Compared with what is under the middle all along the way.
            val steps = ((sqrt((x - fromX) * (x - fromX) + (y - fromY) * (y - fromY)) / (radius / 3)).toInt() + 1)
            for (step in 1..steps) {
                val hereX = fromX + (x - fromX) * step / steps
                val hereY = fromY + (y - fromY) * step / steps
                fill(hereX, hereY, hereX, hereY, on.averageAround(hereX, hereY))
            }
        } else if (i > 0 || places.size == 1) {
            fill(fromX, fromY, x, y, 0)
        }
    }
    val flow = stroke.flow / 100f
    return Cover(width, height, FloatArray(values.size) {
        val before = values[it]
        if (stroke.erases) before * (1 - flow * fresh[it]) else before + (1 - before) * flow * fresh[it]
    })
}

private fun likeness(one: Int, other: Int): Float {
    val r = ((one shr 16 and 0xFF) - (other shr 16 and 0xFF)) / 255f
    val g = ((one shr 8 and 0xFF) - (other shr 8 and 0xFF)) / 255f
    val b = ((one and 0xFF) - (other and 0xFF)) / 255f
    val away = (r * r + g * g + b * b) / (0.13f * 0.13f)
    return if (away > 6) 0f else exp(-away * away)
}

private fun Picture.averageAround(x: Float, y: Float): Int {
    var red = 0
    var green = 0
    var blue = 0
    var count = 0
    for (row in y.toInt() - 1..y.toInt() + 1) for (column in x.toInt() - 1..x.toInt() + 1) {
        if (row !in 0 until height || column !in 0 until width) continue
        val pixel = pixels[row * width + column]
        red += pixel shr 16 and 0xFF
        green += pixel shr 8 and 0xFF
        blue += pixel and 0xFF
        count++
    }
    if (count == 0) return 0
    return (red / count shl 16) or (green / count shl 8) or (blue / count)
}
