package io.github.lsk0522.gyeol.core.auto

import io.github.lsk0522.gyeol.core.edit.Adjustment
import io.github.lsk0522.gyeol.core.edit.Adjustment.*
import io.github.lsk0522.gyeol.core.edit.Crop
import io.github.lsk0522.gyeol.core.edit.Curve
import io.github.lsk0522.gyeol.core.edit.CurveChannel
import io.github.lsk0522.gyeol.core.edit.CurvePoint
import io.github.lsk0522.gyeol.core.edit.Curves
import io.github.lsk0522.gyeol.core.edit.Edits
import io.github.lsk0522.gyeol.core.edit.Exposure
import io.github.lsk0522.gyeol.core.edit.ToneTable
import io.github.lsk0522.gyeol.core.edit.toLight
import io.github.lsk0522.gyeol.core.edit.toValue
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * The three results the user chooses from.
 *
 * @property id written into settings, so it must never change
 */
enum class Style(val id: String) {
    /** Only repairs, close to what the eye saw. */
    NATURAL("natural"),

    /** Repairs, and more contrast, colour and detail. */
    VIVID("vivid"),

    /** Repairs, and colours that suit the subject. */
    MOOD("mood"),
}

/**
 * What the user can take back when the app misread the photo.
 *
 * @property light leaves the brightness as it was taken
 * @property tilt leaves the photo as it was held
 */
data class Keep(val light: Boolean = false, val tilt: Boolean = false)

private val LightValues = listOf(EXPOSURE, HIGHLIGHTS, SHADOWS, WHITES, BLACKS)

/** The full correction. [Edits.weakened] turns it down to the strength the user wants. */
fun Reading.correction(style: Style, width: Int, height: Int, keep: Keep = Keep()): Edits {
    var edits = lightCorrection()
    if (keep.light) edits = edits.reset(LightValues)
    edits = edits + colorCorrection() + detailCorrection()
    edits += when (style) {
        Style.NATURAL -> emptyMap()
        Style.VIVID -> vivid()
        Style.MOOD -> mood()
    }
    if (style == Style.MOOD) edits = edits.with(moodCurves())
    val tilt = findings.find { it.problem == Problem.TILTED }?.measured
    if (tilt != null && !keep.tilt) edits = edits.with(Crop().straightened(tilt, width, height))
    return edits
}

private operator fun Edits.plus(more: Map<Adjustment, Int>): Edits =
    more.entries.fold(this) { edits, (adjustment, value) -> edits.with(adjustment, edits[adjustment] + value) }

/** The brightness the middle of a photo of this subject usually has. */
private val Subject.usualMiddle: Float
    get() = when (this) {
        Subject.PORTRAIT -> 0.5f
        Subject.LANDSCAPE -> 0.46f
        Subject.NIGHT -> 0.17f
        Subject.FOOD -> 0.54f
        Subject.ANIMAL -> 0.45f
        Subject.INDOOR -> 0.52f
        Subject.DOCUMENT -> 0.8f
        Subject.OTHER -> 0.47f
    }

private const val USUAL_FACE = 0.56f

/** Follows the renderer for a large even place of this brightness. */
internal fun Edits.brightnessOf(value: Float, table: ToneTable = ToneTable(this)): Float {
    val at = { v: Float -> (v.coerceIn(0f, 1f) * (ToneTable.SIZE - 1)).roundToInt() * 4 }
    val light = Exposure(this[EXPOSURE])(toLight(value)) * table.values[at(value) + 3]
    return table.values[at(toValue(light)) + 1]
}

private fun Measures.after(edits: Edits): Measures {
    val table = ToneTable(edits)
    return mapped { edits.brightnessOf(it, table) }
}

/**
 * Exposure first, for the middle of the photo. Then the bright and dark ends, each judged by what the steps before
 * made of the photo.
 */
private fun Reading.lightCorrection(): Edits {
    val isNight = subject == Subject.NIGHT
    val isDocument = subject == Subject.DOCUMENT
    var edits = Edits()

    // Only a little when nothing is wrong, because the photographer may have meant it.
    val isWrong = has(Problem.DARK) || has(Problem.LOW_LIGHT) || has(Problem.BRIGHT)
    val backlit = has(Problem.BACKLIT)
    val face = measures.face?.takeIf { subject == Subject.PORTRAIT }
    val now = face ?: measures.brightnessAt(0.5f)
    val usual = if (face != null) USUAL_FACE else subject.usualMiddle
    val pull = if (isWrong) 0.7f else if (backlit) 0.45f else 0.3f
    val wanted = now + (usual - now) * pull
    if (!isNight || now < usual) {
        val limits = when {
            isDocument -> 0f..1.8f
            // Places that are burnt out stay white: darkening them only makes them grey.
            isWrong && !isNight -> (if (measures.partBelow(0.97f) < 0.95f) -0.2f else -0.8f)..1.8f
            backlit || isNight -> 0f..0.7f
            else -> -0.12f..0.5f
        }
        val stops = exposureFrom(now, wanted).coerceIn(limits)
        edits = edits.with(EXPOSURE, withoutBurning(stops))
    }

    var m = measures.after(edits)
    val bright = 1 - m.partBelow(0.86f)
    val hold = when {
        isDocument -> 0f
        has(Problem.BRIGHT) -> 45 + 40 * bright
        else -> 90 * (bright - 0.04f).coerceIn(0f, 0.6f)
    }
    val dark = m.partBelow(0.2f)
    val lift = when {
        isDocument -> 0f
        isNight -> 14f
        backlit -> 42 + 40 * dark
        else -> 75 * (dark - 0.12f).coerceIn(0f, 0.6f)
    }
    edits = edits.with(HIGHLIGHTS, -hold.roundToInt().coerceAtMost(75)).with(SHADOWS, lift.roundToInt().coerceAtMost(70))

    // Reach for white and black, but only so far: fog and evenings have neither.
    m = measures.after(edits)
    val high = m.brightnessAt(if (isDocument) 0.6f else 0.99f)
    val low = m.brightnessAt(0.01f)
    if (!isNight && high < 0.95f && high > 0.3f) {
        edits = edits.with(WHITES, ((0.96f - high) / (0.2f * high.pow(3)) * 70).roundToInt().coerceIn(0, 60))
    }
    if (low > 0.03f) {
        edits = edits.with(BLACKS, -((low - 0.03f) / (0.12f * (1 - low).pow(3)) * 70).roundToInt().coerceIn(0, 60))
    }
    if (has(Problem.FLAT) || has(Problem.HAZY)) {
        val spread = measures.brightnessAt(0.95f) - measures.brightnessAt(0.05f)
        edits = edits.with(CONTRAST, (60 * (0.65f - spread)).roundToInt().coerceIn(8, 30))
    }
    return edits
}

/** Stops of light between two brightnesses. */
private fun exposureFrom(now: Float, wanted: Float): Float {
    val from = toLight(now.coerceAtLeast(0.02f))
    // Brightening rolls off towards white, so the right amount is found by trying.
    var low = -3f
    var high = 3f
    repeat(16) {
        val middle = (low + high) / 2
        if (toValue(Exposure((middle * 100).roundToInt())(from)) < wanted) low = middle else high = middle
    }
    return low
}

/** Turns brightening down until it washes out hardly more of the photo than before. */
private fun Reading.withoutBurning(stops: Float): Int {
    val allowed = 1 - measures.partBelow(0.95f) + 0.05f
    var hundredths = (stops * 100).roundToInt()
    while (hundredths > 0 && 1 - measures.after(Edits().with(EXPOSURE, hundredths)).partBelow(0.95f) > allowed) {
        hundredths -= 5
    }
    return hundredths
}

private fun Reading.colorCorrection(): Map<Adjustment, Int> = buildMap {
    val casts = setOf(Problem.WARM_CAST, Problem.COOL_CAST, Problem.GREEN_CAST, Problem.PINK_CAST)
    if (findings.any { it.problem in casts }) {
        put(TEMPERATURE, (measures.cast.temperature * subject.castTrust).roundToInt())
        put(TINT, (measures.cast.tint * subject.castTrust).roundToInt())
    }
    // A black and white photo stays that way.
    if (measures.color > 0.02f && subject != Subject.DOCUMENT) {
        val lack = ((0.22f - measures.color) / 0.22f).coerceIn(0f, 1f)
        put(VIBRANCE, (45 * lack * if (subject == Subject.PORTRAIT) 0.5f else 1f).roundToInt())
    }
    if (has(Problem.GARISH)) put(SATURATION, -12)
    if (has(Problem.HAZY)) put(DEHAZE, 28)
}

private fun Reading.detailCorrection(): Map<Adjustment, Int> = buildMap {
    val noise = measures.noise
    if (has(Problem.NOISY)) {
        put(NOISE, (noise / 0.16f * 250).roundToInt().coerceIn(12, 60))
        put(COLOR_NOISE, (noise / 0.16f * 400).roundToInt().coerceIn(25, 80))
    }
    val sharpen = if (has(Problem.BLURRED)) 45 else 20
    put(SHARPEN, if (has(Problem.NOISY)) sharpen / 2 else sharpen)
    // Leaves skin, sky and what is left of the noise alone.
    put(SHARPEN_MASK, if (has(Problem.NOISY) || subject == Subject.PORTRAIT) 60 else 30)
    if (has(Problem.BLURRED)) put(TEXTURE, 12)
}

private fun Reading.vivid(): Map<Adjustment, Int> {
    val isSoft = subject == Subject.PORTRAIT
    // Photos that already have it get less.
    val room = ((0.4f - measures.color) / 0.25f).coerceIn(0.25f, 1f)
    val color = if (measures.color > 0.02f && subject != Subject.DOCUMENT) room else 0f
    return mapOf(
        CONTRAST to if (isSoft) 12 else 20,
        CLARITY to if (isSoft) 6 else 20,
        TEXTURE to if (isSoft) 0 else 10,
        VIBRANCE to ((if (isSoft) 18 else 34) * color).roundToInt(),
        SATURATION to ((if (isSoft) 3 else 9) * color).roundToInt(),
        DEHAZE to if (subject == Subject.LANDSCAPE) 10 else 0,
        SHARPEN to if (has(Problem.NOISY)) 5 else 15,
    )
}

private fun Reading.mood(): Map<Adjustment, Int> = when (subject) {
    Subject.PORTRAIT -> mapOf(CONTRAST to -6, CLARITY to -14, HIGHLIGHTS to -10, TEMPERATURE to 6, VIBRANCE to -6)
    Subject.NIGHT -> mapOf(CONTRAST to 16, BLACKS to -14, TEMPERATURE to -10, TINT to 5, CLARITY to 10, VIBRANCE to 16)
    Subject.LANDSCAPE -> mapOf(CONTRAST to 8, HIGHLIGHTS to -14, TEMPERATURE to 9, VIBRANCE to 14, CLARITY to 8)
    Subject.FOOD -> mapOf(CONTRAST to 6, TEMPERATURE to 9, VIBRANCE to 14, SHADOWS to 8)
    Subject.DOCUMENT -> mapOf(TEMPERATURE to 10, CONTRAST to -6)
    else -> mapOf(CONTRAST to 4, TEMPERATURE to 7, SATURATION to -10, HIGHLIGHTS to -10)
}

/** Like film: black is not quite black, shadows lean to blue and bright places to yellow. */
private fun Reading.moodCurves(): Curves {
    val isNight = subject == Subject.NIGHT
    // A black and white photo gets the fade but no colour.
    val tone = if (measures.color > 0.02f) 1 else 0
    val fade = if (isNight) 4 else 16
    fun line(shadows: Int, highlights: Int) = Curve(
        listOf(
            CurvePoint(0, 0), CurvePoint(64, 64 + shadows * tone),
            CurvePoint(190, 190 + highlights * tone), CurvePoint(255, 255),
        ),
    )
    return Curves(
        all = Curve(listOf(CurvePoint(0, fade), CurvePoint(128, 128 + fade / 5), CurvePoint(255, 250))),
        red = line(-4, 4),
        green = line(0, 1),
        blue = line(if (isNight) 8 else 5, -7),
    )
}

/** The same correction at [percent] of its strength. At zero the photo is as it was. */
fun Edits.weakened(percent: Int, width: Int, height: Int): Edits {
    fun part(from: Int, to: Int) = from + ((to - from) * percent / 100f).roundToInt()
    var result = changed.fold(Edits()) { edits, adjustment ->
        edits.with(adjustment, part(adjustment.default, this[adjustment]))
    }
    for (channel in CurveChannel.entries) {
        val curve = curves[channel]
        if (curve.isStraight) continue
        val points = curve.points.map { CurvePoint(it.input, part(it.input, it.output)) }
        // Points on the straight line do nothing, so at zero it is the curve every photo starts with.
        if (points.any { it.input != it.output }) result = result.with(result.curves.with(channel, Curve(points)))
    }
    if (crop.angle != 0) result = result.with(Crop().straightened(part(0, crop.angle), width, height))
    return result
}

/** The value that answers a problem, to show next to it. Null when this correction leaves it as it is. */
fun Edits.answerTo(problem: Problem): Adjustment? = when (problem) {
    Problem.BACKLIT, Problem.DEEP_SHADOWS -> listOf(SHADOWS, EXPOSURE)
    Problem.DARK, Problem.LOW_LIGHT -> listOf(EXPOSURE, SHADOWS)
    Problem.BRIGHT -> listOf(HIGHLIGHTS, EXPOSURE)
    Problem.STRONG_HIGHLIGHTS -> listOf(HIGHLIGHTS)
    Problem.FLAT -> listOf(CONTRAST, BLACKS, WHITES)
    Problem.HAZY -> listOf(DEHAZE)
    Problem.WARM_CAST, Problem.COOL_CAST -> listOf(TEMPERATURE)
    Problem.GREEN_CAST, Problem.PINK_CAST -> listOf(TINT)
    Problem.DULL -> listOf(VIBRANCE)
    Problem.GARISH -> listOf(SATURATION)
    Problem.NOISY -> listOf(NOISE, COLOR_NOISE)
    Problem.BLURRED -> listOf(SHARPEN)
    Problem.TILTED -> emptyList()
}.find { this[it] != it.default }
