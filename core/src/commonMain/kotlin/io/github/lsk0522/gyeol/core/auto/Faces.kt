package io.github.lsk0522.gyeol.core.auto

import kotlin.math.exp

/**
 * A face, measured against the photo's width and height: 0 is left or top, 1 is right or bottom.
 *
 * @property marks where the eyes, the nose and the mouth are, or null when nobody said
 */
data class Face(
    val left: Float, val top: Float, val right: Float, val bottom: Float, val confidence: Float, val marks: FaceMarks? = null,
) {
    val area: Float get() = (right - left).coerceAtLeast(0f) * (bottom - top).coerceAtLeast(0f)

    internal fun overlap(other: Face): Float {
        val width = minOf(right, other.right) - maxOf(left, other.left)
        val height = minOf(bottom, other.bottom) - maxOf(top, other.top)
        if (width <= 0 || height <= 0) return 0f
        return width * height / (area + other.area - width * height)
    }
}

/** Places on a face, each as its distance from the left and from the top. */
data class FaceMarks(
    val eye: Pair<Float, Float>, val otherEye: Pair<Float, Float>, val nose: Pair<Float, Float>, val mouth: Pair<Float, Float>,
)

/**
 * Reads the answer of the face model, BlazeFace for near faces.
 *
 * The model looks at 896 fixed places of a square picture. For each it gives a score, and where a face there would be.
 */
object FaceReader {
    /** The side of the square picture the model takes. */
    const val EDGE = 128
    const val PLACES = 896
    const val NUMBERS_PER_PLACE = 16
    private const val SURE = 0.6f

    /** The middle of each place: two for each square of a 16 x 16 grid, then six for each of an 8 x 8 grid. */
    private val middles: FloatArray = buildList {
        for ((grid, each) in listOf(16 to 2, 8 to 6)) {
            for (y in 0 until grid) for (x in 0 until grid) repeat(each) {
                add((x + 0.5f) / grid)
                add((y + 0.5f) / grid)
            }
        }
    }.toFloatArray()

    /**
     * @param boxes the middle and size of each face in pixels of the square, then the eyes, the nose, the mouth and the ears
     * @param width the part of the square's width that the photo fills, from the left. The rest is empty.
     */
    fun read(boxes: FloatArray, scores: FloatArray, width: Float = 1f, height: Float = 1f): List<Face> {
        val found = (0 until PLACES).mapNotNull { i ->
            val sure = 1 / (1 + exp(-scores[i].coerceIn(-80f, 80f)))
            if (sure < SURE) return@mapNotNull null
            val at = i * NUMBERS_PER_PLACE
            val x = boxes[at] / EDGE + middles[i * 2]
            val y = boxes[at + 1] / EDGE + middles[i * 2 + 1]
            val halfWidth = boxes[at + 2] / EDGE / 2
            val halfHeight = boxes[at + 3] / EDGE / 2
            fun mark(number: Int) = (boxes[at + 4 + 2 * number] / EDGE + middles[i * 2]) / width to
                (boxes[at + 5 + 2 * number] / EDGE + middles[i * 2 + 1]) / height
            Face(
                ((x - halfWidth) / width).coerceIn(0f, 1f), ((y - halfHeight) / height).coerceIn(0f, 1f),
                ((x + halfWidth) / width).coerceIn(0f, 1f), ((y + halfHeight) / height).coerceIn(0f, 1f), sure,
                FaceMarks(mark(0), mark(1), mark(2), mark(3)),
            )
        }
        // Neighbouring places find the same face.
        return found.withoutDoubles()
    }
}

/** Only the surest of each face that was found several times. */
fun List<Face>.withoutDoubles(): List<Face> {
    val kept = mutableListOf<Face>()
    for (face in sortedByDescending { it.confidence }) {
        if (face.area > 0 && kept.none { it.overlap(face) > 0.3f }) kept += face
    }
    return kept
}

/** The same face when what it was found in is only a part of the photo. */
fun Face.within(left: Float, top: Float, width: Float, height: Float): Face {
    fun x(value: Float) = left + value * width
    fun y(value: Float) = top + value * height
    fun Pair<Float, Float>.moved() = x(first) to y(second)
    return Face(
        x(this.left), y(this.top), x(right), y(bottom), confidence,
        marks?.let { FaceMarks(it.eye.moved(), it.otherEye.moved(), it.nose.moved(), it.mouth.moved()) },
    )
}
