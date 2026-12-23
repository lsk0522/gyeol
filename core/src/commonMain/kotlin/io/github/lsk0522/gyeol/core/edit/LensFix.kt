package io.github.lsk0522.gyeol.core.edit

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * What a lens does to photos at one focal length.
 *
 * Distances are measured from the middle of the photo, where 1 is a corner.
 *
 * @property bend a place at the distance r belongs to where the lens put `r * (1 + bend * r^2)`
 * @property shade light at the distance r lacks a factor of `1 + shade * r^2 + shadeFar * r^4`
 */
data class LensFix(val bend: Float, val shade: Float, val shadeFar: Float)

/**
 * A lens that was measured by others.
 *
 * @property crop how many times smaller than film the sensor was that it was measured on
 */
class LensData(
    val maker: String, val name: String, val mount: String, val crop: Float,
    private val bends: List<Bend>, private val shades: List<Shade>,
) {
    /** What stands for this lens in saved edits. */
    val number: Int = "$maker|$name|$crop".fold(17) { sum, letter -> (sum * 31 + letter.code) and 0xFFFFFF }.coerceAtLeast(1)

    data class Bend(val focal: Float, val bend: Float)

    data class Shade(val focal: Float, val opening: Float, val shade: Float, val shadeFar: Float)

    /** For photos that do not say how far the lens was zoomed in. */
    val usualFocal: Float? get() = (bends.map { it.focal } + shades.map { it.focal }).minOrNull()

    val fullName: String get() = if (name.startsWith(maker, ignoreCase = true)) name else "$maker $name"

    /**
     * What it does at [focal] millimetres with an [opening] of f/that, on a sensor [crop] times smaller than film.
     *
     * Null when nothing was measured near that.
     */
    fun fix(focal: Float, opening: Float?, crop: Float = this.crop): LensFix? {
        val near = bends.sortedBy { it.focal }
        val bend = near.zipWithNext().firstOrNull { (a, b) -> focal in a.focal..b.focal }?.let { (a, b) ->
            val part = if (b.focal > a.focal) (focal - a.focal) / (b.focal - a.focal) else 0f
            a.bend + (b.bend - a.bend) * part
        } ?: near.minByOrNull { abs(it.focal - focal) }?.bend
        val shade = shades.minByOrNull { abs(it.focal - focal) / focal + 0.2f * abs(it.opening - (opening ?: it.opening)) / it.opening }
        if (bend == null && shade == null) return null
        // A smaller sensor sees only the middle of what the lens draws.
        val part = (this.crop / crop).coerceAtMost(1f).let { it * it }
        return LensFix((bend ?: 0f) * part, (shade?.shade ?: 0f) * part, (shade?.shadeFar ?: 0f) * part * part)
    }

    companion object {
        /**
         * Reads the list that tools/lenses makes: a line for each lens, then its measurements in the lines after it.
         */
        fun read(lines: Sequence<String>): List<LensData> {
            val all = ArrayList<LensData>()
            var head: List<String>? = null
            var bends = ArrayList<Bend>()
            var shades = ArrayList<Shade>()
            fun finish() {
                val (maker, name, mount, crop) = head ?: return
                all += LensData(maker, name, mount, crop.toFloat(), bends, shades)
                bends = ArrayList()
                shades = ArrayList()
            }
            for (line in lines) {
                if (line.startsWith("d ")) {
                    line.split(' ').let { bends += Bend(it[1].toFloat(), it[2].toFloat()) }
                } else if (line.startsWith("v ")) {
                    line.split(' ').let { shades += Shade(it[1].toFloat(), it[2].toFloat(), it[3].toFloat(), it[4].toFloat()) }
                } else if (line.isNotBlank() && !line.startsWith("#")) {
                    finish()
                    head = line.split('\t')
                }
            }
            finish()
            return all
        }

        /**
         * The lens that a camera calls [name], or null when none is alike enough.
         *
         * Cameras, their makers and those who measure lenses all write the same name a little differently.
         */
        fun find(all: List<LensData>, name: String, crop: Float?): LensData? {
            val wanted = words(name)
            if (wanted.isEmpty()) return null
            val numbers = wanted.filter { it.first().isDigit() }.toSet()
            if (numbers.isEmpty()) return null
            return all.map { lens -> lens to words(lens.fullName) }
                .filter { (_, words) -> words.filter { it.first().isDigit() }.toSet().let { numbers.containsAll(it) && it.isNotEmpty() } }
                .map { (lens, words) ->
                    val same = words.toSet().intersect(wanted.toSet()).size.toFloat()
                    val alike = 2 * same / (words.toSet().size + wanted.toSet().size)
                    // Measured on a larger sensor is fine, on a smaller one says nothing about the corners.
                    val fits = if (crop == null || lens.crop <= crop * 1.1f) 0f else 0.15f
                    lens to alike - fits
                }
                .filter { it.second >= 0.55f }.maxByOrNull { it.second }?.first
        }

        private fun words(name: String): List<String> = Regex("[a-z]+|[0-9]+(?:\\.[0-9]+)?").findAll(name.lowercase())
            .map { it.value.removeSuffix(".0") }.filter { it !in Filler }.toList()

        private val Filler = setOf("mm", "f", "lens", "with")
    }
}

/** These edits with what [lens] does undone, or as before when nothing is known for these settings. */
fun Edits.withLens(lens: LensData, focal: Float, opening: Float?, crop: Float?): Edits {
    val fix = lens.fix(focal, opening, crop ?: lens.crop) ?: return this
    fun whole(value: Float) = (value * 10_000).roundToInt()
    return with(
        Adjustment.LENS_PROFILE to 1, Adjustment.LENS to lens.number, Adjustment.LENS_BEND to whole(fix.bend),
        Adjustment.LENS_SHADE to whole(fix.shade), Adjustment.LENS_SHADE_FAR to whole(fix.shadeFar),
    )
}

/** How much light the corners lack, as [LensFix.shade] and [LensFix.shadeFar]. */
val Edits.shade: Pair<Float, Float>
    get() {
        if (this[Adjustment.LENS_PROFILE] == 0) return 0f to 0f
        val amount = amount(Adjustment.LENS_VIGNETTE) / 10_000
        return this[Adjustment.LENS_SHADE] * amount to this[Adjustment.LENS_SHADE_FAR] * amount
    }
