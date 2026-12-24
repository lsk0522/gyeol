package io.github.lsk0522.gyeol.core.auto

import io.github.lsk0522.gyeol.core.edit.Edits

/**
 * How the user wants automatic corrections to work.
 *
 * @property usesAi whether the image models may look at photos. Without them, light and colour are still measured.
 * @property appliesAtOnce whether a photo is corrected and saved without choosing between the three styles
 * @property style the one used then, or null for the one that suits the photo and the user's taste
 * @property learns whether what the user saves is remembered in [taste]
 */
data class AutoSettings(
    val usesAi: Boolean = true,
    val appliesAtOnce: Boolean = false,
    val style: Style? = null,
    val learns: Boolean = true,
    val taste: Taste = Taste(),
    val correctsNew: Boolean = false,
) {
    /** What to go by when nothing was chosen. A taste that is no longer kept up is not used either. */
    val currentTaste: Taste get() = if (learns) taste else Taste()

    fun learned(subject: Subject, style: Style, strength: Int): AutoSettings =
        if (learns) copy(taste = taste.learned(subject, style, strength)) else this
}

/** What the user decided about one photo. Whatever is null is left to the app. */
data class Choice(
    val subject: Subject? = null,
    val style: Style? = null,
    val strength: Int? = null,
    val keep: Keep = Keep(),
) {
    /** One line of text that [decode] reads back. */
    fun encode(): String = listOfNotNull(
        subject?.let { "subject=${it.id}" }, style?.let { "style=${it.id}" }, strength?.let { "strength=$it" },
        "keep=light".takeIf { keep.light }, "keep=tilt".takeIf { keep.tilt },
    ).joinToString(";")

    companion object {
        fun decode(text: String): Choice = text.split(';').fold(Choice()) { choice, part ->
            val value = part.substringAfter('=', "")
            when (part.substringBefore('=')) {
                "subject" -> choice.copy(subject = Subject.entries.find { it.id == value })
                "style" -> choice.copy(style = Style.entries.find { it.id == value })
                "strength" -> choice.copy(strength = value.toIntOrNull()?.coerceIn(0, 100))
                "keep" -> choice.copy(
                    keep = Keep(choice.keep.light || value == "light", choice.keep.tilt || value == "tilt"),
                )
                else -> choice
            }
        }
    }
}

/**
 * What the app found out about one photo. It stays the same whatever the user chooses.
 *
 * @property width the size of the full photo
 * @property guess null when no model has looked at the photo
 */
class PhotoFacts(
    val width: Int,
    val height: Int,
    val measures: Measures,
    val shot: Shot = Shot(),
    val guess: Guess? = null,
    val faces: List<Face> = emptyList(),
) {
    fun plan(choice: Choice, settings: AutoSettings): Plan {
        val seen = Reading.subjectOf(guess, faces)
        val reading = Reading.of(choice.subject ?: seen, measures, shot, wasSeen = choice.subject == null && guess != null)
        val style = choice.style ?: settings.currentTaste.styleFor(reading)
        return Plan(this, reading, style, choice.strength ?: settings.currentTaste.strengthFor(style), choice.keep)
    }
}

/** One photo's correction, with nothing left open. */
class Plan(
    private val facts: PhotoFacts,
    val reading: Reading,
    val style: Style,
    val strength: Int,
    val keep: Keep,
) {
    val edits: Edits by lazy { edits(style, strength) }

    fun edits(style: Style, strength: Int): Edits =
        reading.correction(style, facts.width, facts.height, keep).weakened(strength, facts.width, facts.height)

    /** The problems that this correction does something about. */
    val answered: List<Problem>
        get() = reading.findings.map { it.problem }.filter {
            when (it) {
                Problem.TILTED -> edits.crop.angle != 0
                in LightProblems if keep.light -> false
                else -> edits.answerTo(it) != null
            }
        }
}
