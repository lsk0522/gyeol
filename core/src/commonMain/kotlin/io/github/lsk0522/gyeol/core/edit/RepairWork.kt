package io.github.lsk0522.gyeol.core.edit

import io.github.lsk0522.gyeol.core.auto.Face
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** The pixels of a photo that is being repaired. Only parts are held in memory twice. */
interface Pixels {
    val width: Int
    val height: Int

    /** The part must lie inside. */
    fun read(left: Int, top: Int, width: Int, height: Int): Picture

    fun write(picture: Picture, left: Int, top: Int)
}

/** A rectangle of whole pixels. */
data class PixelBox(val left: Int, val top: Int, val width: Int, val height: Int) {
    fun inside(width: Int, height: Int): PixelBox {
        val x = left.coerceIn(0, width - 1)
        val y = top.coerceIn(0, height - 1)
        return PixelBox(x, y, (left + this.width).coerceIn(x + 1, width) - x, (top + this.height).coerceIn(y + 1, height) - y)
    }

    fun grown(by: Int) = PixelBox(left - by, top - by, width + 2 * by, height + 2 * by)
}

private val Pixels.longest get() = maxOf(width, height)

/** How many pixels are held in memory at a time while a large part of a photo changes. */
private const val AT_ONCE = 1_000_000

/** [box] cut into pieces from top to bottom that are small enough to work on. */
private fun piecesOf(box: PixelBox): List<PixelBox> {
    val rows = maxOf(1, AT_ONCE / box.width)
    return (0 until box.height step rows).map { PixelBox(box.left, box.top + it, box.width, minOf(rows, box.height - it)) }
}

private fun Pixels.read(box: PixelBox) = read(box.left, box.top, box.width, box.height)

/** Like [Picture.shrunk], without ever holding all of [box] in memory. */
private fun Pixels.shrunk(box: PixelBox, width: Int, height: Int): Picture {
    if (width == box.width && height == box.height) return read(box)
    val pixels = IntArray(width * height)
    for (y in 0 until height) {
        val top = y * box.height / height
        val bottom = ((y + 1) * box.height / height).coerceAtLeast(top + 1)
        read(box.left, box.top + top, box.width, bottom - top).shrunk(width, 1).pixels.copyInto(pixels, y * width)
    }
    return Picture(width, height, pixels)
}

/**
 * Changes the pixels of [box] a piece at a time.
 *
 * @param layers small grids that lie over all of [over], given to [change] as their values at the pixel
 */
private inline fun Pixels.change(box: PixelBox, layers: List<Cover>, over: PixelBox, change: (pixel: Int, values: FloatArray) -> Int) {
    val (small) = layers
    val columns = FloatArray(box.width) {
        ((box.left - over.left + it + 0.5f) / over.width * small.width - 0.5f).coerceIn(0f, small.width - 1f)
    }
    val values = FloatArray(layers.size)
    for (piece in piecesOf(box)) {
        val part = read(piece)
        for (y in 0 until part.height) {
            val row = ((piece.top - over.top + y + 0.5f) / over.height * small.height - 0.5f).coerceIn(0f, small.height - 1f)
            val upper = row.toInt() * small.width
            val lower = minOf(row.toInt() + 1, small.height - 1) * small.width
            val down = row - row.toInt()
            for (x in 0 until part.width) {
                val column = columns[x].toInt()
                val next = minOf(column + 1, small.width - 1)
                val across = columns[x] - column
                for (layer in values.indices) {
                    val from = layers[layer].values
                    val above = from[upper + column] + (from[upper + next] - from[upper + column]) * across
                    val below = from[lower + column] + (from[lower + next] - from[lower + column]) * across
                    values[layer] = above + (below - above) * down
                }
                val i = y * part.width + x
                part.pixels[i] = change(part.pixels[i], values)
            }
        }
        write(part, piece.left, piece.top)
    }
}

private inline fun Int.withChannels(change: (value: Int, channel: Int) -> Float): Int {
    var pixel = this and (0xFF shl 24)
    for (channel in 0..2) {
        val bits = 16 - 8 * channel
        pixel = pixel or ((change(this shr bits and 0xFF, channel) + 0.5f).toInt().coerceIn(0, 255) shl bits)
    }
    return pixel
}

/** The pixels that some lines of paint can reach. */
private fun Pixels.boxOf(strokes: List<Stroke>): PixelBox {
    var left = Float.MAX_VALUE
    var top = Float.MAX_VALUE
    var right = -Float.MAX_VALUE
    var bottom = -Float.MAX_VALUE
    for (stroke in strokes) {
        val radius = stroke.radius / SIZE_STEPS * longest + 1
        for (point in stroke.points) {
            left = minOf(left, point.x * width - radius)
            right = maxOf(right, point.x * width + radius)
            top = minOf(top, point.y * height - radius)
            bottom = maxOf(bottom, point.y * height + radius)
        }
    }
    return PixelBox(left.toInt(), top.toInt(), ceil(right - left).toInt() + 1, ceil(bottom - top).toInt() + 1).inside(width, height)
}

/** How strongly each place of [box] is painted, on a grid of [across] by [down] places. */
private fun Pixels.painted(strokes: List<Stroke>, box: PixelBox, across: Int = box.width, down: Int = box.height): Cover {
    val cover = Cover(across, down)
    val scaleX = across.toFloat() / box.width
    val scaleY = down.toFloat() / box.height
    for (stroke in strokes) {
        val radius = maxOf(stroke.radius / SIZE_STEPS * longest * scaleX, 0.7f)
        val hard = minOf(1 - stroke.feather / 100f, 1 - 1 / (radius + 1))
        val fresh = FloatArray(cover.values.size)
        stroke.points.forEachIndexed { i, point ->
            val before = stroke.points[maxOf(0, i - 1)]
            val fromX = (before.x * width - box.left) * scaleX
            val fromY = (before.y * height - box.top) * scaleY
            val wayX = (point.x * width - box.left) * scaleX - fromX
            val wayY = (point.y * height - box.top) * scaleY - fromY
            val square = wayX * wayX + wayY * wayY
            for (y in (minOf(fromY, fromY + wayY) - radius).toInt().coerceAtLeast(0)..
                (maxOf(fromY, fromY + wayY) + radius).toInt().coerceAtMost(down - 1)) {
                for (x in (minOf(fromX, fromX + wayX) - radius).toInt().coerceAtLeast(0)..
                    (maxOf(fromX, fromX + wayX) + radius).toInt().coerceAtMost(across - 1)) {
                    val dx = x + 0.5f - fromX
                    val dy = y + 0.5f - fromY
                    val along = if (square == 0f) 0f else ((dx * wayX + dy * wayY) / square).coerceIn(0f, 1f)
                    val awayX = dx - along * wayX
                    val awayY = dy - along * wayY
                    val amount = 1 - smooth(hard, 1f, sqrt(awayX * awayX + awayY * awayY) / radius)
                    val at = y * across + x
                    if (amount > fresh[at]) fresh[at] = amount
                }
            }
        }
        val flow = stroke.flow / 100f
        for (i in fresh.indices) cover.values[i] = maxOf(cover.values[i], fresh[i] * flow)
    }
    return cover
}

/** Covers one place with another, with colours that fit in when it [heals][Repair.Patch.heals]. */
fun Pixels.patch(patch: Repair.Patch) {
    val painted = boxOf(listOf(patch.stroke))
    // Healing goes by the colours around the paint.
    val rim = maxOf(3, (patch.stroke.radius / SIZE_STEPS * longest * 0.35f).roundToInt())
    val box = painted.grown(rim).inside(width, height)
    val across = (patch.across / 4095f * width).roundToInt()
    val down = (patch.down / 4095f * height).roundToInt()
    val strokes = listOf(patch.stroke)
    val shift = if (patch.heals) differences(box, across, down, strokes) else null
    // From the side that the other place is on, so that nothing is taken from where paint already is.
    val pieces = piecesOf(box).let { if (down < 0) it.reversed() else it }
    for (piece in pieces) {
        val cover = painted(strokes, piece)
        val here = read(piece)
        val there = cut(piece.left + across, piece.top + down, piece.width, piece.height)
        for (i in here.pixels.indices) {
            val part = cover.values[i] * patch.opacity / 100f
            if (part <= 0f) continue
            val x = (i % piece.width + 0.5f) / box.width
            val y = (piece.top - box.top + i / piece.width + 0.5f) / box.height
            here.pixels[i] = here.pixels[i].withChannels { mine, channel ->
                val theirs = (there.pixels[i] shr 16 - 8 * channel and 0xFF) + (shift?.get(channel)?.at(x, y) ?: 0f)
                mine + (theirs - mine) * part
            }
        }
        write(here, piece.left, piece.top)
    }
}

/** Like [Picture.cut], from the full photo. */
private fun Pixels.cut(left: Int, top: Int, width: Int, height: Int): Picture {
    val x = left.coerceIn(0, this.width - 1)
    val y = top.coerceIn(0, this.height - 1)
    val right = (left + width).coerceIn(x + 1, this.width)
    val bottom = (top + height).coerceIn(y + 1, this.height)
    val inside = read(x, y, right - x, bottom - y)
    return if (inside.width == width && inside.height == height) inside else inside.cut(left - x, top - y, width, height)
}

/**
 * How much [box] differs from the place that is [across] and [down] from it, around the paint of [strokes] and carried on
 * smoothly into it.
 *
 * Added to the other place, it keeps its texture but gets the colours of this one (as in Perez, Gangnet and Blake,
 * "Poisson Image Editing").
 */
private fun Pixels.differences(box: PixelBox, across: Int, down: Int, strokes: List<Stroke>): List<Cover> {
    val shrink = minOf(1f, HEALING_EDGE / maxOf(box.width, box.height))
    val width = (box.width * shrink).roundToInt().coerceAtLeast(1)
    val height = (box.height * shrink).roundToInt().coerceAtLeast(1)
    val apart = List(3) { Cover(width, height) }
    val known = Cover(width, height)
    val counts = IntArray(width * height)
    for (piece in piecesOf(box)) {
        val cover = painted(strokes, piece)
        val here = read(piece)
        val there = cut(piece.left + across, piece.top + down, piece.width, piece.height)
        for (i in here.pixels.indices) {
            val at = (piece.top - box.top + i / piece.width) * height / box.height * width + i % piece.width * width / box.width
            counts[at]++
            if (cover.values[i] >= 0.02f) continue
            known.values[at]++
            for (channel in 0..2) {
                val bits = 16 - 8 * channel
                apart[channel].values[at] += ((here.pixels[i] shr bits and 0xFF) - (there.pixels[i] shr bits and 0xFF)).toFloat()
            }
        }
    }
    for (cover in apart + known) for (i in counts.indices) cover.values[i] /= counts[i].toFloat()
    return apart.map { carriedOn(it, known) }
}

/** This picture with the places of [hole] in the colours around them. */
fun Picture.filledPlainly(hole: BooleanArray): Picture {
    val shrink = minOf(1f, HEALING_EDGE / maxOf(width, height))
    val smallWidth = (width * shrink).roundToInt().coerceAtLeast(1)
    val smallHeight = (height * shrink).roundToInt().coerceAtLeast(1)
    val known = Cover(width, height, FloatArray(hole.size) { if (hole[it]) 0f else 1f })
    val weights = known.resized(smallWidth, smallHeight)
    val colors = (0..2).map { channel ->
        val level = Cover(width, height, FloatArray(pixels.size) { known.values[it] * (pixels[it] shr 16 - 8 * channel and 0xFF) })
        carriedOn(level.resized(smallWidth, smallHeight), weights)
    }
    return Picture(width, height, IntArray(pixels.size) { i ->
        if (!hole[i]) return@IntArray pixels[i]
        val x = (i % width + 0.5f) / width
        val y = (i / width + 0.5f) / height
        pixels[i].withChannels { _, channel -> colors[channel].at(x, y) }
    })
}

internal const val HEALING_EDGE = 160f

/**
 * Fills the places without weight from those around them, coarse first and then finer.
 *
 * @param values already multiplied by [weights]
 */
internal fun carriedOn(values: Cover, weights: Cover): Cover {
    if (values.width <= 2 && values.height <= 2) {
        val total = weights.values.sum()
        val mean = if (total <= 0f) 0f else values.values.sum() / total
        return Cover(values.width, values.height, FloatArray(values.values.size) { mean })
    }
    val width = (values.width + 1) / 2
    val height = (values.height + 1) / 2
    val coarse = carriedOn(values.resized(width, height), weights.resized(width, height)).resized(values.width, values.height)
    var now = Cover(values.width, values.height, FloatArray(values.values.size) {
        val weight = weights.values[it]
        // Known places are kept, unknown ones come from the coarser picture.
        if (weight >= 0.999f) values.values[it] else values.values[it] + (1 - weight) * coarse.values[it]
    })
    // A few rounds of averaging take the steps of the coarser picture out.
    repeat(4) {
        val near = averages(now.values, now.width, now.height, 1)
        now = Cover(now.width, now.height, FloatArray(near.size) { i ->
            val weight = weights.values[i]
            if (weight >= 0.999f) now.values[i] else now.values[i] * weight + near[i] * (1 - weight)
        })
    }
    return now
}

/**
 * Looks for a place that can cover what [stroke] paints, as the way to it in steps of [Point].
 *
 * @param without places that were tried before
 */
fun Picture.placeToCover(stroke: Stroke, without: List<Pair<Int, Int>> = emptyList()): Pair<Int, Int> {
    val all = object : Pixels {
        override val width = this@placeToCover.width
        override val height = this@placeToCover.height
        override fun read(left: Int, top: Int, width: Int, height: Int) = cut(left, top, width, height)
        override fun write(picture: Picture, left: Int, top: Int) = Unit
    }
    val painted = all.boxOf(listOf(stroke))
    val radius = maxOf(2f, stroke.radius / SIZE_STEPS * maxOf(width, height))
    val box = painted.grown(maxOf(2, (radius * 0.6f).roundToInt())).inside(width, height)
    val cover = all.painted(listOf(stroke), box)
    val step = maxOf(1, maxOf(box.width, box.height) / 40)
    val rim = ArrayList<Pair<Int, Int>>()
    val middle = ArrayList<Pair<Int, Int>>()
    for (y in 0 until box.height step step) for (x in 0 until box.width step step) {
        (if (cover.values[y * box.width + x] < 0.02f) rim else middle) += box.left + x to box.top + y
    }
    fun part(x: Int, y: Int, bits: Int) = pixels[y * width + x] shr bits and 0xFF

    var best = 0 to 0
    var lowest = Float.MAX_VALUE
    val reach = maxOf(box.width, box.height)
    for (ring in 0..4) for (direction in 0 until 20) {
        val angle = (direction + ring * 0.5f) * 2 * PI.toFloat() / 20
        val away = when (ring) {
            0 -> 0.75f
            1 -> 1.05f
            2 -> 1.5f
            3 -> 2.2f
            else -> 3.2f
        } * reach
        val across = (cos(angle) * away).roundToInt()
        val down = (sin(angle) * away).roundToInt()
        if (box.left + across < 0 || box.top + down < 0) continue
        if (box.left + box.width + across > width || box.top + box.height + down > height) continue
        // What is painted must not cover itself.
        val isFree = middle.none { (x, y) ->
            val column = x + across - box.left
            val row = y + down - box.top
            column in 0 until box.width && row in 0 until box.height && cover.values[row * box.width + column] >= 0.02f
        }
        if (!isFree) continue
        val way = (across * 4095f / width).roundToInt() to (down * 4095f / height).roundToInt()
        if (without.any { abs(it.first - way.first) * width + abs(it.second - way.second) * height < radius * 4095 }) continue
        var apart = 0f
        for ((x, y) in rim) for (bits in intArrayOf(16, 8, 0)) {
            val difference = (part(x, y, bits) - part(x + across, y + down, bits)).toFloat()
            apart += difference * difference
        }
        apart /= maxOf(1, rim.size)
        // Calm places are safer than busy ones, and near ones safer than far ones.
        var sum = 0f
        var squares = 0f
        for ((x, y) in middle) {
            val value = part(x + across, y + down, 8).toFloat()
            sum += value
            squares += value * value
        }
        val count = maxOf(1, middle.size)
        val busy = squares / count - (sum / count) * (sum / count)
        val score = apart + 0.8f * busy + 40 * away / reach
        if (score < lowest) {
            lowest = score
            best = way
        }
    }
    return best
}

/**
 * What [Repair.Erase] needs: a square around the hole and the hole in it.
 *
 * The hole is known on a grid of at most [HOLE_EDGE] places each way. The model that fills it sees less than that, and
 * the pixels of a large photo would not fit into the memory of a small phone.
 *
 * @property soft how far the filling goes over into the photo around it, 0 to 1
 */
class Hole(val box: PixelBox, val isGone: BooleanArray, val soft: Cover) {
    val width get() = soft.width
    val height get() = soft.height
}

private const val HOLE_EDGE = 1024f

/** What is in the photo around [hole], as fine as the hole is known. */
fun Pixels.around(hole: Hole): Picture = shrunk(hole.box, hole.width, hole.height)

/** @param found what a model found where the user touched, over the whole photo */
fun Pixels.hole(erase: Repair.Erase, found: Cover?): Hole? {
    // A little more than what is meant, because its shadow and blurred rim should go too.
    val margin = maxOf(2, longest / 400)
    var inner = if (erase.strokes.isEmpty()) null else boxOf(erase.strokes)
    found?.let { cover ->
        val places = cover.values.indices.filter { cover.values[it] > 0.5f }
        if (places.isNotEmpty()) {
            val left = places.minOf { it % cover.width } * width / cover.width
            val right = (places.maxOf { it % cover.width } + 1) * width / cover.width
            val top = places.minOf { it / cover.width } * height / cover.height
            val bottom = (places.maxOf { it / cover.width } + 1) * height / cover.height
            val box = PixelBox(left, top, right - left, bottom - top)
            inner = inner?.let { it.around(box) } ?: box
        }
    }
    val middle = (inner ?: return null).grown(margin * 5).inside(width, height)
    // Twice as wide as the hole, so that the model sees enough of what is around.
    val edge = maxOf(maxOf(middle.width, middle.height) * 2, minOf(256, longest / 4))
    val boxWidth = minOf(edge, width)
    val boxHeight = minOf(edge, height)
    val box = PixelBox(
        (middle.left + middle.width / 2 - boxWidth / 2).coerceIn(0, width - boxWidth),
        (middle.top + middle.height / 2 - boxHeight / 2).coerceIn(0, height - boxHeight), boxWidth, boxHeight,
    )
    val shrink = minOf(1f, HOLE_EDGE / maxOf(box.width, box.height))
    val small = Cover((box.width * shrink).roundToInt().coerceAtLeast(1), (box.height * shrink).roundToInt().coerceAtLeast(1))
    val painted = painted(erase.strokes.map { it.copy(feather = 0, flow = 100) }, box, small.width, small.height)
    val marked = Cover(small.width, small.height, FloatArray(small.values.size) { i ->
        val x = (box.left + (i % small.width + 0.5f) / small.width * box.width) / width
        val y = (box.top + (i / small.width + 0.5f) / small.height * box.height) / height
        if (painted.values[i] > 0.3f || found != null && found.at(x, y) > 0.15f) 1f else 0f
    })
    val grow = maxOf(1, (margin * (if (found != null) 3 else 1) * shrink).roundToInt())
    val grown = marked.grown(grow)
    val isGone = BooleanArray(grown.values.size) { grown.values[it] > 0.5f }
    val soft = grown.blurred(maxOf(1f, grow / 2f))
    // Blurred inwards and outwards, but outwards there is nothing made up.
    return Hole(box, isGone, Cover(soft.width, soft.height, FloatArray(isGone.size) { if (isGone[it]) smooth(0.35f, 0.75f, soft.values[it]) else 0f }))
}

private fun PixelBox.around(other: PixelBox): PixelBox {
    val x = minOf(left, other.left)
    val y = minOf(top, other.top)
    return PixelBox(x, y, maxOf(left + width, other.left + other.width) - x, maxOf(top + height, other.top + other.height) - y)
}

/** Puts what was made up for [hole] into the photo. */
fun Pixels.fill(hole: Hole, filled: Picture) {
    val colors = (0..2).map { channel ->
        Cover(filled.width, filled.height, FloatArray(filled.pixels.size) { (filled.pixels[it] shr 16 - 8 * channel and 0xFF).toFloat() })
    }
    change(hole.box, colors + hole.soft, hole.box) { pixel, values ->
        if (values[3] <= 0f) pixel else pixel.withChannels { mine, channel -> mine + (values[channel] - mine) * values[3] }
    }
}

/**
 * Takes the red out of an eye.
 *
 * @param size how much of the eye is meant, and [dark] how dark the pupil gets, both 0 to 1 with 0.5 as usual
 */
fun Pixels.calmRedEye(eye: Repair.RedEye, size: Float, dark: Float) {
    val radius = maxOf(1.5f, eye.radius / SIZE_STEPS * longest * (0.5f + size))
    val middleX = eye.middle.x * width
    val middleY = eye.middle.y * height
    val box = PixelBox(
        (middleX - radius - 1).toInt(), (middleY - radius - 1).toInt(), (2 * radius + 3).toInt(), (2 * radius + 3).toInt(),
    ).inside(width, height)
    val here = read(box.left, box.top, box.width, box.height)
    val isRed = Cover(box.width, box.height, FloatArray(here.pixels.size) { here.pixels[it].redness })
    // The glint in a pupil is not red itself, but it belongs to it.
    val soft = isRed.grown(maxOf(1, (radius * 0.12f).roundToInt())).blurred(maxOf(1f, radius * 0.08f))
    val pixels = IntArray(here.pixels.size) { i ->
        val x = box.left + i % box.width + 0.5f - middleX
        val y = box.top + i / box.width + 0.5f - middleY
        val part = soft.values[i] * (1 - smooth(0.8f, 1f, sqrt(x * x + y * y) / radius))
        val pixel = here.pixels[i]
        if (part <= 0f) return@IntArray pixel
        val red = pixel shr 16 and 0xFF
        val green = pixel shr 8 and 0xFF
        val blue = pixel and 0xFF
        // Without the flash, the pupil is as dark as green and blue say it is.
        val grey = minOf((green + blue) / 2f, red.toFloat())
        // White glints stay.
        val glint = smooth(140f, 220f, minOf(green, blue).toFloat())
        val wanted = grey * (1 - 0.85f * dark * (1 - glint))
        fun mixed(value: Int) = (value + (wanted - value) * part + 0.5f).toInt().coerceIn(0, 255)
        (pixel and (0xFF shl 24)) or (mixed(red) shl 16) or (mixed(green) shl 8) or mixed(blue)
    }
    write(Picture(box.width, box.height, pixels), box.left, box.top)
}

/** How surely this is the red of a lit up eye and not of skin, 0 to 1. */
private val Int.redness: Float
    get() {
        val red = this shr 16 and 0xFF
        val other = maxOf(this shr 8 and 0xFF, this and 0xFF)
        return if (red < 60) 0f else smooth(1.5f, 2.1f, red / (other + 1f))
    }

/** Looks for eyes that shine red in the faces of a photo. */
fun Pixels.redEyes(faces: List<Face>): List<Repair.RedEye> = faces.flatMap { face ->
    val marks = face.marks ?: return@flatMap emptyList()
    val size = (face.right - face.left) * width
    listOf(marks.eye, marks.otherEye).mapNotNull { (x, y) ->
        val reach = maxOf(3, (size * 0.12f).roundToInt())
        val box = PixelBox((x * width).roundToInt() - reach, (y * height).roundToInt() - reach, 2 * reach, 2 * reach).inside(width, height)
        redEyeIn(read(box.left, box.top, box.width, box.height), box, smallest = size * 0.012f)
    }
}

/** The eye that was touched at [place], or a usual one there when nothing red is near. */
fun Pixels.redEyeAt(place: Point): Repair.RedEye {
    val reach = maxOf(4, longest / 40)
    val box = PixelBox((place.x * width).roundToInt() - reach, (place.y * height).roundToInt() - reach, 2 * reach, 2 * reach)
        .inside(width, height)
    return redEyeIn(read(box.left, box.top, box.width, box.height), box, smallest = 1f) ?: Repair.RedEye(place, 100)
}

private fun Pixels.redEyeIn(part: Picture, box: PixelBox, smallest: Float): Repair.RedEye? {
    var sumX = 0f
    var sumY = 0f
    var total = 0f
    part.pixels.forEachIndexed { i, pixel ->
        val red = pixel.redness
        sumX += red * (i % part.width + 0.5f)
        sumY += red * (i / part.width + 0.5f)
        total += red
    }
    val radius = sqrt(total / PI.toFloat())
    // Red all over is a red thing and not an eye.
    if (radius < smallest || total > 0.5f * part.pixels.size) return null
    return Repair.RedEye(
        Point.at((box.left + sumX / total) / width, (box.top + sumY / total) / height),
        (radius * 1.5f / longest * SIZE_STEPS).roundToInt().coerceAtLeast(5),
    )
}

/**
 * Finds spots on the skin of a face.
 *
 * @param skin where the skin of faces is, over the whole photo
 * @param strength 0 to 1. The higher it is, the fainter the spots that count.
 */
fun Pixels.blemishes(face: Face, skin: Cover, strength: Float): List<Stroke> {
    val box = PixelBox(
        (face.left * width).roundToInt(), (face.top * height - 0.25f * (face.bottom - face.top) * height).roundToInt(),
        ((face.right - face.left) * width).roundToInt(), ((face.bottom - face.top) * 1.3f * height).roundToInt(),
    ).inside(width, height)
    // Spots are looked for on a face of always the same size.
    val shrink = minOf(1f, FACE_EDGE / maxOf(box.width, box.height))
    val small = shrunk(box, (box.width * shrink).roundToInt().coerceAtLeast(1), (box.height * shrink).roundToInt().coerceAtLeast(1))
    val edge = maxOf(small.width, small.height)
    if (edge < SMALLEST_FACE) return emptyList()

    fun placeX(x: Int) = (box.left + (x + 0.5f) / shrink) / width
    fun placeY(y: Int) = (box.top + (y + 0.5f) / shrink) / height
    val faceWidth = face.right - face.left
    val faceHeight = face.bottom - face.top
    val isSkin = BooleanArray(small.pixels.size) { i ->
        val x = placeX(i % small.width)
        val y = placeY(i / small.width)
        fun near(mark: Pair<Float, Float>, across: Float, up: Float, down: Float): Boolean {
            val dx = (x - mark.first) / faceWidth / across
            val dy = (y - mark.second) / faceHeight / (if (y < mark.second) up else down)
            return dx * dx + dy * dy < 1
        }
        // Eyes with their brows, nostrils and lips have dark places of their own.
        val marks = face.marks
        skin.at(x, y) > 0.8f && (marks == null || !near(marks.eye, 0.2f, 0.24f, 0.13f) &&
            !near(marks.otherEye, 0.2f, 0.24f, 0.13f) && !near(marks.nose, 0.17f, 0.06f, 0.12f) &&
            !near(marks.mouth, 0.3f, 0.12f, 0.14f))
    }
    // Spots are darker or redder than what is around, which shows best in green.
    val level = Cover(small.width, small.height, FloatArray(small.pixels.size) { i ->
        val pixel = small.pixels[i]
        (0.75f * (pixel shr 8 and 0xFF) + 0.25f * (pixel and 0xFF)) / 255f
    })
    val limit = 0.075f - 0.055f * strength
    val spots = mutableListOf<Triple<Int, Int, Int>>()
    for (size in listOf(4, 3, 2)) {
        val radius = maxOf(1, (edge * size * 0.0035f).roundToInt())
        val inner = level.blurred(radius * 0.6f)
        val outer = level.blurred(radius * 2.2f)
        val depth = inner.with(outer) { near, far -> (far - near) / maxOf(far, 0.15f) }
        val highest = depth.grown(radius)
        for (y in radius until small.height - radius) for (x in radius until small.width - radius) {
            val i = y * small.width + x
            if (depth.values[i] < limit || depth.values[i] < highest.values[i] || !isSkin[i]) continue
            // Hair and folds are long, spots are not: all around it has to get lighter.
            val isRound = (0 until 8).all { way ->
                val angle = way * PI.toFloat() / 4
                val toX = (x + cos(angle) * radius * 2.2f).roundToInt()
                val toY = (y + sin(angle) * radius * 2.2f).roundToInt()
                toX in 0 until small.width && toY in 0 until small.height &&
                    depth.values[toY * small.width + toX] < depth.values[i] * 0.5f && isSkin[toY * small.width + toX]
            }
            if (!isRound) continue
            if (spots.any { (otherX, otherY, other) -> abs(otherX - x) + abs(otherY - y) < 2 * (other + radius) }) continue
            spots += Triple(x, y, radius)
        }
    }
    return spots.take(MOST_SPOTS).map { (x, y, radius) ->
        val size = radius * 2.1f / shrink / longest * SIZE_STEPS
        Stroke(listOf(Point.at(placeX(x), placeY(y))), size.roundToInt().coerceAtLeast(3), feather = 45)
    }
}

private const val FACE_EDGE = 700f
private const val SMALLEST_FACE = 90
private const val MOST_SPOTS = 150

/**
 * What to add to a photo to even its skin out, on a small copy of it. Fine texture stays, because it is too small to
 * be seen here.
 *
 * @param skin where skin is
 * @param faceSize the larger side of the largest face, in pixels of this picture
 * @return red, green and blue for each place, from -1 to 1
 */
fun Picture.skinEvening(skin: Cover, faceSize: Float): List<Cover> {
    val fine = maxOf(0.6f, faceSize / 160)
    val wide = maxOf(2f, faceSize / 20)
    // Edges of a face are much stronger than its unevenness.
    val evened = (0..2).map { channel ->
        val bits = 16 - 8 * channel
        Cover(width, height, FloatArray(pixels.size) { (pixels[it] shr bits and 0xFF) / 255f })
    }
    val inside = skin.map { smooth(0.4f, 0.9f, it) }
    return evened.map { level ->
        val near = level.blurred(fine)
        val radius = wide.roundToInt()
        val mean = averages(near.values, width, height, radius)
        val squares = averages(FloatArray(near.values.size) { near.values[it] * near.values[it] }, width, height, radius)
        val slope = FloatArray(mean.size) {
            val spread = (squares[it] - mean[it] * mean[it]).coerceAtLeast(0f)
            spread / (spread + SKIN_FLAT)
        }
        val a = averages(slope, width, height, radius)
        val b = averages(FloatArray(mean.size) { mean[it] * (1 - slope[it]) }, width, height, radius)
        Cover(width, height, FloatArray(mean.size) { inside.values[it] * (a[it] * near.values[it] + b[it] - near.values[it]) })
    }
}

private const val SKIN_FLAT = 0.008f

/** Adds [evening] to the photo, [strength] times. */
fun Pixels.even(evening: List<Cover>, strength: Float) {
    val (small) = evening
    val changed = small.values.indices.filter { i -> evening.any { it.values[i] != 0f } }
    if (changed.isEmpty() || strength == 0f) return
    // A little more than the changed places, because values between them count too.
    val left = ((changed.minOf { it % small.width } - 1f) / small.width * width).toInt().coerceIn(0, width - 1)
    val right = ((changed.maxOf { it % small.width } + 2f) / small.width * width).toInt().coerceIn(left + 1, width)
    val from = ((changed.first() / small.width - 1f) / small.height * height).toInt().coerceIn(0, height - 1)
    val to = ((changed.last() / small.width + 2f) / small.height * height).toInt().coerceIn(from + 1, height)

    change(PixelBox(left, from, right - left, to - from), evening, PixelBox(0, 0, width, height)) { pixel, values ->
        pixel.withChannels { value, channel -> value + values[channel] * strength * 255 }
    }
}

/**
 * Which places of what was made up for [hole] have colours that are nowhere around it, with a rim around them.
 *
 * An image model sometimes makes up a whole new thing where one was taken out.
 *
 * @return null when hardly any do
 */
fun Picture.strangeIn(filled: Picture, hole: BooleanArray): BooleanArray? {
    fun binOf(pixel: Int) = (pixel shr 20 and 0xF shl 8) or (pixel shr 12 and 0xF shl 4) or (pixel shr 4 and 0xF)
    val colors = IntArray(16 * 16 * 16)
    for (i in hole.indices) if (!hole[i]) colors[binOf(pixels[i])]++
    val size = hole.count { it }
    // A colour counts as known when it and its neighbours make up a small part of the surroundings.
    val isKnown = BooleanArray(colors.size) { bin ->
        var count = 0
        for (r in -1..1) for (g in -1..1) for (b in -1..1) {
            val red = (bin shr 8) + r
            val green = (bin shr 4 and 0xF) + g
            val blue = (bin and 0xF) + b
            if (red in 0..15 && green in 0..15 && blue in 0..15) count += colors[red shl 8 or (green shl 4) or blue]
        }
        count > (hole.size - size) / 1000
    }
    val strange = Cover(width, height, FloatArray(hole.size) { if (hole[it] && !isKnown[binOf(filled.pixels[it])]) 1f else 0f })
    if (strange.values.sum() < size * 0.005f) return null
    // On a coarser grid, because the rim is wide.
    val shrink = minOf(1f, 256f / maxOf(width, height))
    val small = strange.resized((width * shrink).roundToInt().coerceAtLeast(1), (height * shrink).roundToInt().coerceAtLeast(1))
    val rim = (sqrt(size.toFloat()) * shrink * 0.12f).roundToInt().coerceAtLeast(1)
    val grown = small.map { if (it > 0.1f) 1f else 0f }.grown(rim).resized(width, height)
    return BooleanArray(hole.size) { hole[it] && grown.values[it] > 0.5f }
}
