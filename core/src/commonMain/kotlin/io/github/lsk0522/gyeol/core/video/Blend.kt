package io.github.lsk0522.gyeol.core.video

import io.github.lsk0522.gyeol.core.edit.Adjustment
import io.github.lsk0522.gyeol.core.edit.Curve
import io.github.lsk0522.gyeol.core.edit.CurveChannel
import io.github.lsk0522.gyeol.core.edit.CurvePoint
import io.github.lsk0522.gyeol.core.edit.Edits
import io.github.lsk0522.gyeol.core.edit.LookChoice
import kotlin.math.roundToInt

/**
 * The look on the way from [a] to [b], [part] going from 0 to 1.
 *
 * What cannot be half there, such as black and white, changes in the middle. The crop is that of [a].
 */
fun blend(a: Edits, b: Edits, part: Float): Edits {
    if (part <= 0 || a == b) return a
    if (part >= 1) return b.with(a.crop)
    val nearer = if (part < 0.5f) a else b
    var result = nearer.with(a.crop)
    for (adjustment in (a.changed + b.changed).distinct()) result = result.with(adjustment, blend(adjustment, a, b, part))
    if (a.curves != b.curves) {
        result = result.with(
            CurveChannel.entries.fold(a.curves) { curves, it -> curves.with(it, blend(a.curves[it], b.curves[it], part)) },
        )
    }
    return result.withFilter(blend(a.filter, b.filter, part)).withProfile(blend(a.profile, b.profile, part))
}

private fun blend(adjustment: Adjustment, a: Edits, b: Edits, part: Float): Int {
    val from = a[adjustment]
    val to = b[adjustment]
    val range = adjustment.range
    if (range.last - range.first < 10) return if (part < 0.5f) from else to
    HueStrengths[adjustment]?.let { strength ->
        // A colour with no strength has no hue of its own yet.
        if (a[strength] == 0) return to
        if (b[strength] == 0) return from
        // The shorter way around the wheel.
        val turn = ((to - from) % 360 + 540) % 360 - 180
        return ((from + turn * part).roundToInt() + 360) % 360
    }
    return (from + (to - from) * part).roundToInt()
}

private val HueStrengths = mapOf(
    Adjustment.GRADE_SHADOWS_HUE to Adjustment.GRADE_SHADOWS_STRENGTH,
    Adjustment.GRADE_MIDDLE_HUE to Adjustment.GRADE_MIDDLE_STRENGTH,
    Adjustment.GRADE_HIGHLIGHTS_HUE to Adjustment.GRADE_HIGHLIGHTS_STRENGTH,
    Adjustment.GRADE_ALL_HUE to Adjustment.GRADE_ALL_STRENGTH,
)

private fun blend(a: Curve, b: Curve, part: Float): Curve {
    if (a == b) return a
    val own = (a.points + b.points).map { it.input }.distinct().sorted()
    val inputs = if (own.size <= Curve.MAX_POINTS) own else List(Curve.MAX_POINTS) { it * 255 / (Curve.MAX_POINTS - 1) }
    return Curve(inputs.map { CurvePoint(it, ((a(it / 255f) * (1 - part) + b(it / 255f) * part) * 255).roundToInt()) })
}

private fun blend(a: LookChoice?, b: LookChoice?, part: Float): LookChoice? = when {
    a == b -> a
    a == null -> b!!.copy(strength = (b.strength * part).roundToInt())
    b == null -> a.copy(strength = (a.strength * (1 - part)).roundToInt())
    a.id == b.id -> a.copy(strength = (a.strength + (b.strength - a.strength) * part).roundToInt())
    else -> if (part < 0.5f) a else b
}
