package io.github.lsk0522.gyeol.core.auto

import kotlin.math.roundToInt

/**
 * What the user tends to choose, so it can be offered first. It never leaves the phone.
 *
 * @property picks how often each style was saved for each subject
 * @property strengths the strength usually chosen with each style
 */
data class Taste(
    private val picks: Map<Pair<Subject, Style>, Float> = emptyMap(),
    private val strengths: Map<Style, Float> = emptyMap(),
    val count: Int = 0,
) {
    /** After the user saved a photo of [subject] this way. */
    fun learned(subject: Subject, style: Style, strength: Int): Taste {
        // Older choices fade, so a change of mind shows after a few photos.
        val faded = picks.mapValues { (key, value) -> if (key.first == subject) value * FADE else value }
        val before = strengths[style] ?: DEFAULT_STRENGTH.toFloat()
        return Taste(
            faded + ((subject to style) to (faded[subject to style] ?: 0f) + 1),
            strengths + (style to before + (strength - before) * 0.3f),
            count + 1,
        )
    }

    /** The style to offer first. Until there is something to go by, that depends on the photo. */
    fun styleFor(reading: Reading): Style = Style.entries.maxBy { style ->
        val here = picks[reading.subject to style] ?: 0f
        val elsewhere = picks.entries.filter { it.key.second == style }.sumOf { it.value.toDouble() }.toFloat()
        here + 0.25f * minOf(elsewhere, 8f) + style.fits(reading)
    }

    fun strengthFor(style: Style): Int = (strengths[style] ?: DEFAULT_STRENGTH.toFloat()).roundToInt().coerceIn(0, 100)

    /** One line of text that [decode] reads back. */
    fun encode(): String = (
        listOf("count=$count") +
            picks.map { (key, value) -> "${key.first.id}.${key.second.id}=$value" } +
            strengths.map { (style, value) -> "${style.id}=$value" }
        ).joinToString(";")

    companion object {
        const val DEFAULT_STRENGTH = 80
        private const val FADE = 0.85f

        fun decode(text: String): Taste = text.split(';').fold(Taste()) { taste, part ->
            val name = part.substringBefore('=')
            val value = part.substringAfter('=', "").toFloatOrNull()?.takeIf { it.isFinite() && it >= 0 }
                ?: return@fold taste
            val subject = Subject.entries.find { it.id == name.substringBefore('.') }
            val style = Style.entries.find { it.id == name.substringAfter('.') }
            when {
                name == "count" -> taste.copy(count = value.toInt())
                style == null -> taste
                '.' !in name -> taste.copy(strengths = taste.strengths + (style to value))
                subject != null -> taste.copy(picks = taste.picks + ((subject to style) to value))
                else -> taste
            }
        }

        /** Lively photos are liked for food and for dull views. Otherwise the plain one is the safe choice. */
        private fun Style.fits(reading: Reading): Float = when (this) {
            Style.NATURAL -> 1.5f
            Style.VIVID -> {
                val isDullView = reading.subject == Subject.LANDSCAPE &&
                    (reading.has(Problem.DULL) || reading.has(Problem.FLAT) || reading.has(Problem.HAZY))
                if (isDullView || reading.subject == Subject.FOOD) 2f else 0.5f
            }
            Style.MOOD -> 0.5f
        }
    }
}
