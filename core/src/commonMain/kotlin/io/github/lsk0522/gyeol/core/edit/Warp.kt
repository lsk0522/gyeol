package io.github.lsk0522.gyeol.core.edit

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tan

/** Three rows of three. Maps places on a plane seen at an angle. */
internal class Homography(private val m: DoubleArray) {
    operator fun times(first: Homography) = Homography(
        DoubleArray(9) { at -> (0..2).sumOf { m[at / 3 * 3 + it] * first.m[it * 3 + at % 3] } },
    )

    fun inverse(): Homography {
        val (a, b, c, d, e) = m
        val (f, g, h, i) = m.drop(5)
        val size = a * (e * i - f * h) - b * (d * i - f * g) + c * (d * h - e * g)
        return Homography(
            doubleArrayOf(
                e * i - f * h, c * h - b * i, b * f - c * e,
                f * g - d * i, a * i - c * g, c * d - a * f,
                d * h - e * g, b * g - a * h, a * e - b * d,
            ).also { all -> for (at in all.indices) all[at] /= size },
        )
    }

    /** Below or near 0 the place lies behind the viewer. */
    fun depth(x: Double, y: Double) = m[6] * x + m[7] * y + m[8]
    fun x(x: Double, y: Double) = (m[0] * x + m[1] * y + m[2]) / depth(x, y)
    fun y(x: Double, y: Double) = (m[3] * x + m[4] * y + m[5]) / depth(x, y)

    fun toPlacement(bend: Float, aspect: Float): Placement {
        val n = FloatArray(9) { (m[it] / m[8]).toFloat() }
        return Placement(n[0], n[1], n[2], n[3], n[4], n[5], n[6], n[7], bend, aspect)
    }

    companion object {
        fun of(p: Placement) = Homography(
            doubleArrayOf(p.a, p.b, p.c, p.d, p.e, p.f, p.g, p.h, 1f),
        )

        private fun doubleArrayOf(vararg values: Float) = DoubleArray(values.size) { values[it].toDouble() }

        /** From places measured from the middle in pixels to places from 0 to 1. */
        fun fromPixels(width: Int, height: Int) =
            Homography(doubleArrayOf(1.0 / width, 0.0, 0.5, 0.0, 1.0 / height, 0.5, 0.0, 0.0, 1.0))
    }
}

private operator fun DoubleArray.component5() = this[4]

/** Where each place in the result comes from, with the crop, perspective and lens taken into account. */
fun Edits.placement(photoWidth: Int, photoHeight: Int): Placement =
    warped(crop.placement(photoWidth, photoHeight), photoWidth, photoHeight)

/** Like [placement] for all of the photo, to show what is around the crop too. */
fun Edits.placementOfAll(photoWidth: Int, photoHeight: Int): Placement =
    warped(crop.placementOfAll(photoWidth, photoHeight), photoWidth, photoHeight)

private val WarpValues = Adjustment.WARP_VERTICAL..Adjustment.WARP_Y

/** Whether the picture is bent, tilted or moved by more than the crop. */
val Edits.isWarped: Boolean get() = bend != 0f || changed.any { it in WarpValues }

private fun Edits.warped(cut: Placement, photoWidth: Int, photoHeight: Int): Placement {
    if (!isWarped) return cut
    // The sliders mean what is seen, so the photo is tilted between the straightening and the quarter turns.
    val turns = crop.turnsOnly(photoWidth, photoHeight)
    val (width, height) = crop.turnedSize(photoWidth, photoHeight)
    return (turns * warp(width, height) * turns.inverse() * Homography.of(cut))
        .toPlacement(bend, photoWidth.toFloat() / photoHeight)
}

internal fun Crop.turnsOnly(photoWidth: Int, photoHeight: Int): Homography = Homography.of(
    Crop(turns = turns, mirrored = mirrored, upsideDown = upsideDown).placement(photoWidth, photoHeight),
)

internal val Edits.bend: Float
    get() = -0.18f * amount(Adjustment.WARP_DISTORTION) +
        if (this[Adjustment.LENS_PROFILE] == 0) 0f else amount(Adjustment.LENS_DISTORTION) * this[Adjustment.LENS_BEND] / 10_000

/** From the result to the photo, both 0 to 1, for a photo that is seen as [width] x [height]. */
private fun Edits.warp(width: Int, height: Int): Homography {
    if (this[Adjustment.WARP_FILL] == 0) return plainWarp(width, height, move = 1.0)
    val lens = Placement(1f, 0f, 0f, 0f, 1f, 0f, bend = bend, aspect = width.toFloat() / height)
    fun fits(warp: Homography, zoom: Double) = Rim.all { (x, y) ->
        val u = 0.5 + x / zoom
        val v = 0.5 + y / zoom
        val px = warp.x(u, v).toFloat()
        val py = warp.y(u, v).toFloat()
        warp.depth(u, v) > 0.05 && lens.x(px, py) in -EDGE..1 + EDGE && lens.y(px, py) in -EDGE..1 + EDGE
    }
    // Moving the photo aside needs a larger one. There is an end to that, and then it does not move any further.
    val most = 2 * smallest(1.0, MAX_ZOOM) { fits(plainWarp(width, height, move = 0.0), it) }
    val kept = smallest(0.0, 1.0) { fits(plainWarp(width, height, move = 1 - it), most) }
    val warp = plainWarp(width, height, move = 1 - kept)
    val zoom = smallest(1.0, most) { fits(warp, it) }
    return warp * Homography(doubleArrayOf(1 / zoom, 0.0, 0.5 - 0.5 / zoom, 0.0, 1 / zoom, 0.5 - 0.5 / zoom, 0.0, 0.0, 1.0))
}

/** The smallest number that is [enough], when everything above it is too. */
private inline fun smallest(from: Double, to: Double, enough: (Double) -> Boolean): Double {
    if (enough(from)) return from
    var low = from
    var high = to
    repeat(16) {
        val middle = (low + high) / 2
        if (enough(middle)) high = middle else low = middle
    }
    return high
}

private const val EDGE = 1e-4f
private const val MAX_ZOOM = 6.0

/** Places along the edge of the picture, from its middle. */
private val Rim: List<Pair<Double, Double>> = (0..8).flatMap {
    val at = it / 8.0 - 0.5
    listOf(at to -0.5, at to 0.5, -0.5 to at, 0.5 to at)
}

/** @param move how much of the shift to the side is done */
private fun Edits.plainWarp(width: Int, height: Int, move: Double): Homography {
    val scale = 100.0 / this[Adjustment.WARP_SCALE]
    val stretch = 2.0.pow(amount(Adjustment.WARP_ASPECT) / 2.0)
    val moved = Homography(
        doubleArrayOf(
            scale / stretch, 0.0, -scale / stretch * move * width * amount(Adjustment.WARP_X) / 2,
            0.0, scale * stretch, -scale * stretch * move * height * amount(Adjustment.WARP_Y) / 2,
            0.0, 0.0, 1.0,
        ),
    )
    val tilted = tilt(
        this[Adjustment.WARP_ROTATE].toDouble(), this[Adjustment.WARP_VERTICAL].toDouble(),
        this[Adjustment.WARP_HORIZONTAL].toDouble(), width, height,
    )
    val pixels = Homography.fromPixels(width, height)
    return pixels * tilted * moved * pixels.inverse()
}

/**
 * Looks at the photo as if the camera had pointed elsewhere, in pixels from the middle. The middle stays in place.
 *
 * @param rotate in tenths of a degree
 * @param vertical and [horizontal] are the values of the sliders
 */
internal fun tilt(rotate: Double, vertical: Double, horizontal: Double, width: Int, height: Int): Homography {
    val roll = rotate / 10 * PI / 180
    val turn = Homography(doubleArrayOf(cos(roll), sin(roll), 0.0, -sin(roll), cos(roll), 0.0, 0.0, 0.0, 1.0))
    val size = hypot(vertical, horizontal)
    if (size == 0.0) return turn
    val angle = size / 100 * MAX_TILT * PI / 180
    // Everything happens along one direction; across it, nothing but the depth changes.
    val nx = horizontal / size
    val ny = vertical / size
    val far = FAR * maxOf(width, height)
    val shrink = cos(angle) - 1
    val around = Homography(
        doubleArrayOf(
            1 + nx * nx * shrink, nx * ny * shrink, -nx * far * sin(angle),
            nx * ny * shrink, 1 + ny * ny * shrink, -ny * far * sin(angle),
            nx * sin(angle) / far, ny * sin(angle) / far, cos(angle),
        ),
    )
    val back = far * tan(angle)
    // Sizes in the middle stay the same.
    val closer = 1 / cos(angle)
    return around * Homography(doubleArrayOf(closer, 0.0, nx * back, 0.0, closer, ny * back, 0.0, 0.0, 1.0)) * turn
}

/** Degrees at the end of the sliders. */
private const val MAX_TILT = 35.0

/** How far away a phone's camera sees its picture, against the longer side of it. */
private const val FAR = 0.75

/** Turns what is seen by a quarter. The perspective turns with it. */
fun Edits.turned(right: Boolean): Edits {
    val side = if (right) 1 else -1
    return with(crop.turned(right)).with(
        Adjustment.WARP_VERTICAL to side * this[Adjustment.WARP_HORIZONTAL],
        Adjustment.WARP_HORIZONTAL to -side * this[Adjustment.WARP_VERTICAL],
        Adjustment.WARP_ASPECT to -this[Adjustment.WARP_ASPECT],
        Adjustment.WARP_X to -side * this[Adjustment.WARP_Y],
        Adjustment.WARP_Y to side * this[Adjustment.WARP_X],
    )
}

fun Edits.mirroredSideways(): Edits =
    with(crop.mirroredSideways()).negated(Adjustment.WARP_HORIZONTAL, Adjustment.WARP_ROTATE, Adjustment.WARP_X)

fun Edits.mirroredUpDown(): Edits =
    with(crop.mirroredUpDown()).negated(Adjustment.WARP_VERTICAL, Adjustment.WARP_ROTATE, Adjustment.WARP_Y)

private fun Edits.negated(vararg values: Adjustment) = values.fold(this) { edits, value -> edits.with(value, -this[value]) }
