package io.github.lsk0522.gyeol.core.auto

import io.github.lsk0522.gyeol.core.Scene
import kotlin.math.abs
import kotlin.math.roundToInt

/** Something about a photo that could be better. In the order it is told. */
enum class Problem {
    BACKLIT, LOW_LIGHT, DARK, BRIGHT, FLAT, HAZY, DEEP_SHADOWS, STRONG_HIGHLIGHTS,
    WARM_CAST, COOL_CAST, GREEN_CAST, PINK_CAST, DULL, GARISH, NOISY, BLURRED, TILTED,
}

/** Those that [Keep.light] leaves alone. */
val LightProblems = setOf(
    Problem.BACKLIT, Problem.LOW_LIGHT, Problem.DARK, Problem.BRIGHT, Problem.DEEP_SHADOWS, Problem.STRONG_HIGHLIGHTS,
)

/** @property measured the number behind it, for the explanation: percent, or tenths of a degree for a tilt */
data class Finding(val problem: Problem, val measured: Int)

/** Everything the app found out about a photo. */
data class Reading(
    val subject: Subject,
    val measures: Measures,
    val findings: List<Finding>,
    /** Whether the subject comes from the image model, and not from the user or from nobody. */
    val subjectWasSeen: Boolean = false,
) {
    fun has(problem: Problem): Boolean = findings.any { it.problem == problem }

    /** The colour the screen takes on. Light decides when the subject has no colour of its own. */
    val scene: Scene
        get() = when {
            subject.scene != Scene.OTHER -> subject.scene
            has(Problem.LOW_LIGHT) -> Scene.LOW_LIGHT
            has(Problem.BRIGHT) -> Scene.OVEREXPOSED
            else -> Scene.OTHER
        }

    companion object {
        /** Below this the model is wrong too often to be believed: about every second time. */
        private const val BELIEVED = 0.45f

        /** A face this large, as a part of the photo, makes it a portrait whatever else is in it. */
        private const val PORTRAIT_FACE = 0.03f

        /** @param guess null when AI is off */
        fun subjectOf(guess: Guess?, faces: List<Face>): Subject {
            if (guess == null) return Subject.OTHER
            val seen = if (guess.confidence >= BELIEVED) guess.subject else Subject.OTHER
            val sure = guess.confidence >= 0.8f && seen in setOf(Subject.FOOD, Subject.ANIMAL, Subject.DOCUMENT)
            return if (!sure && faces.sumOf { it.area.toDouble() } >= PORTRAIT_FACE) Subject.PORTRAIT else seen
        }

        fun of(subject: Subject, measures: Measures, shot: Shot = Shot(), wasSeen: Boolean = false): Reading =
            Reading(subject, measures, findings(subject, measures, shot), wasSeen)

        private fun findings(subject: Subject, m: Measures, shot: Shot): List<Finding> = buildList {
            fun add(problem: Problem, measured: Float) = add(Finding(problem, (measured * 100).roundToInt()))
            val middle = m.brightnessAt(0.5f)
            val spread = m.brightnessAt(0.95f) - m.brightnessAt(0.05f)
            val burnt = 1 - m.partBelow(0.97f)
            val black = m.partBelow(0.06f)
            val isNight = subject == Subject.NIGHT
            val isDocument = subject == Subject.DOCUMENT

            // Light. A bright background with a dark subject needs something else than a dark photo.
            val brightPart = 1 - m.partBelow(0.75f)
            val darkPart = m.partBelow(0.22f)
            val face = m.face
            val brightest = m.brightnessAt(0.99f)
            // A photo without any bright place is underexposed even when its middle is not that dark.
            val hasNoLight = middle < 0.42f && brightest < 0.72f
            val isDark = middle < (if (isNight) 0.07f else if (isDocument) 0.5f else 0.3f) || !isNight && hasNoLight
            when {
                !isNight && face != null && face < 0.38f && brightPart > 0.12f -> add(Problem.BACKLIT, face)
                !isNight && darkPart > 0.4f && brightPart > 0.15f -> add(Problem.BACKLIT, darkPart)
                isDark && !isNight && isLowLight(shot, m) -> add(Problem.LOW_LIGHT, middle)
                isDark -> add(Problem.DARK, middle)
                // A white sky or snow is meant to be bright. Too bright is when it has also lost its detail.
                !isDocument && middle > 0.62f && (burnt > 0.12f || m.brightnessAt(0.05f) > 0.35f && brightest > 0.97f) ->
                    add(Problem.BRIGHT, middle)
            }
            val isLight = any { it.problem == Problem.BACKLIT || it.problem == Problem.BRIGHT }
            if (spread < 0.5f && !isNight) {
                val isHazy = subject == Subject.LANDSCAPE && m.brightnessAt(0.05f) > 0.25f
                add(if (isHazy) Problem.HAZY else Problem.FLAT, spread)
            }
            if (!isNight && black > 0.12f && none { it.problem == Problem.BACKLIT }) add(Problem.DEEP_SHADOWS, black)
            if (!isDocument && !isLight && burnt > 0.06f) add(Problem.STRONG_HIGHLIGHTS, burnt)

            // Colour. The warm light of an evening or a candle belongs to the photo.
            val hasColor = m.color > 0.02f
            val trust = subject.castTrust
            val temperature = m.cast.temperature * trust
            val tint = m.cast.tint * trust
            if (hasColor) when {
                abs(temperature) >= 9 && abs(temperature) >= abs(tint) / 2 ->
                    add(Finding(if (temperature < 0) Problem.WARM_CAST else Problem.COOL_CAST, abs(m.cast.temperature)))
                abs(tint) >= 14 -> add(Finding(if (tint > 0) Problem.GREEN_CAST else Problem.PINK_CAST, abs(m.cast.tint)))
            }
            if (!isDocument && m.color in 0.02f..0.085f) add(Problem.DULL, m.color)
            // Sunsets and city lights may glow.
            if (m.color > if (isNight || subject == Subject.LANDSCAPE) 0.6f else 0.42f) add(Problem.GARISH, m.color)

            if (m.noise > NOISE_SEEN) add(Problem.NOISY, m.noise * 10)
            if (m.blur > 0.5f) add(Problem.BLURRED, m.blur)
            // Rooms and streets are full of lines that lean only because of where the camera stood.
            if (abs(m.tilt) >= 8 && subject == Subject.LANDSCAPE) add(Finding(Problem.TILTED, m.tilt))
        }

        /** Noise below this disappears on a phone's screen. */
        internal const val NOISE_SEEN = 0.012f

        private fun isLowLight(shot: Shot, m: Measures): Boolean =
            (shot.iso ?: 0) >= 800 || (shot.seconds ?: 0f) >= 1 / 20f || m.noise > NOISE_SEEN
    }
}

/** How much of a colour cast is the light's fault, and not part of the picture. */
internal val Subject.castTrust: Float
    get() = when (this) {
        Subject.NIGHT, Subject.LANDSCAPE -> 0.2f
        Subject.PORTRAIT, Subject.ANIMAL, Subject.OTHER -> 0.45f
        Subject.FOOD -> 0.6f
        Subject.INDOOR -> 0.7f
        Subject.DOCUMENT -> 1f
    }
