package io.github.lsk0522.gyeol.core.edit

import kotlin.math.roundToInt

/** Which sides of a photo get more room. */
enum class MarginShape(val ratio: Float? = null) {
    AROUND, SIDES, ENDS, SQUARE(1f), PORTRAIT(4 / 5f), WIDE(16 / 9f);

    /** Whether there is something to choose about how much it is. */
    val hasAmount: Boolean get() = ratio == null
}

/** How many pixels are added at each side. */
data class Margins(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val isEmpty: Boolean get() = left + top + right + bottom == 0

    fun widthOf(width: Int) = left + width + right
    fun heightOf(height: Int) = top + height + bottom

    companion object {
        /** How much of each side can be added, in hundredths. More than that cannot be made up well. */
        const val MOST = 15

        /** The same for both sides together where the shape is given. */
        private const val MOST_FOR_RATIO = 0.4f

        /**
         * @param amount for the shapes that have one, in hundredths of the photo for each side
         * @return null when the photo is too far from that shape
         */
        fun of(shape: MarginShape, amount: Int, width: Int, height: Int): Margins? {
            val across = (width * amount / 100f).roundToInt()
            val down = (height * amount / 100f).roundToInt()
            val ratio = shape.ratio
            return when {
                shape == MarginShape.AROUND -> Margins(across, down, across, down)
                shape == MarginShape.SIDES -> Margins(across, 0, across, 0)
                shape == MarginShape.ENDS || ratio == null -> Margins(0, down, 0, down)
                width < height * ratio -> {
                    val more = (height * ratio).roundToInt() - width
                    if (more > width * MOST_FOR_RATIO) null else Margins(more / 2, 0, more - more / 2, 0)
                }
                else -> {
                    val more = (width / ratio).roundToInt() - height
                    if (more > height * MOST_FOR_RATIO) null else Margins(0, more / 2, 0, more - more / 2)
                }
            }
        }
    }
}

/** The larger side of the picture in which a margin is filled. The model does not see more than this anyway. */
private const val SHEET = 1024

/**
 * Makes up what could be in the margins around a photo, which lies in the middle of these pixels already.
 *
 * Models are bad at going on beyond a photo, but good at closing gaps. So each margin becomes a gap between the photo
 * and its mirror image, where whatever reaches the rim reaches both sides of the gap.
 *
 * @param fill makes up the pixels that are true, and leaves the others as they are
 */
suspend fun Pixels.fillMargins(margins: Margins, onProgress: (Float) -> Unit, fill: suspend (Picture, BooleanArray) -> Picture) {
    val sides = listOf(
        Side(margins.left, isAcross = true, isFirst = true), Side(margins.right, isAcross = true, isFirst = false),
        // These come last and take the corners with them.
        Side(margins.top, isAcross = false, isFirst = true), Side(margins.bottom, isAcross = false, isFirst = false),
    ).filter { it.margin > 0 }
    sides.forEachIndexed { index, side ->
        fillSide(side, margins, fill)
        onProgress((index + 1f) / sides.size)
    }
}

private class Side(val margin: Int, val isAcross: Boolean, val isFirst: Boolean)

private suspend fun Pixels.fillSide(side: Side, margins: Margins, fill: suspend (Picture, BooleanArray) -> Picture) {
    val start = if (side.isAcross) margins.top else 0
    val along = if (side.isAcross) height - margins.top - margins.bottom else width
    val room = if (side.isAcross) width - margins.left - margins.right else height - margins.top - margins.bottom
    // As much of the photo on both sides as makes it a square.
    val seen = ((along - side.margin) / 2).coerceIn(minOf(side.margin, room), room)
    val end = if (side.isAcross) width else height

    /** Lying strips are turned, so that the margin is always at the left or right. */
    fun box(from: Int, size: Int) = if (side.isAcross) PixelBox(from, start, size, along) else PixelBox(start, from, along, size)
    val known = box(if (side.isFirst) side.margin else end - side.margin - seen, seen)
        .let { read(it.left, it.top, it.width, it.height) }.let { if (side.isAcross) it else it.turnedOver() }
    val shrink = minOf(1f, SHEET / maxOf(along, 2 * seen + side.margin).toFloat())
    fun small(length: Int) = (length * shrink).roundToInt().coerceAtLeast(1)
    val part = known.shrunk(small(seen), small(along))
    val gap = small(side.margin)
    val sheetWidth = 2 * part.width + gap
    val hole = BooleanArray(sheetWidth * part.height) { it % sheetWidth in part.width until part.width + gap }
    val sheet = Picture(sheetWidth, part.height, IntArray(sheetWidth * part.height) { i ->
        val x = i % sheetWidth
        val row = i / sheetWidth * part.width
        when {
            hole[i] -> 0xFF shl 24
            // The photo comes after its margin or before it, and its mirror image on the other side.
            x < part.width -> part.pixels[row + if (side.isFirst) part.width - 1 - x else x]
            else -> (x - part.width - gap).let { part.pixels[row + if (side.isFirst) it else part.width - 1 - it] }
        }
    })
    val made = fill(sheet, hole).cut(part.width, 0, gap, part.height).stretched(side.margin, along)
    val place = box(if (side.isFirst) 0 else end - side.margin, side.margin)
    write(if (side.isAcross) made else made.turnedOver(), place.left, place.top)
}

/** Rows become columns. */
private fun Picture.turnedOver() = Picture(height, width, IntArray(pixels.size) { pixels[it % height * width + it / height] })
