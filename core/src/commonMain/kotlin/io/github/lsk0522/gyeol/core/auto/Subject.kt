package io.github.lsk0522.gyeol.core.auto

import io.github.lsk0522.gyeol.core.Scene
import kotlin.math.exp

/**
 * What a photo is of.
 *
 * The order is that of the numbers in the model, see [SubjectHead].
 *
 * @property id written into settings, so it must never change
 * @property scene whose colour the screen takes on
 */
enum class Subject(val id: String, val scene: Scene) {
    PORTRAIT("portrait", Scene.PORTRAIT),
    LANDSCAPE("landscape", Scene.LANDSCAPE),
    NIGHT("night", Scene.NIGHT),
    FOOD("food", Scene.OTHER),
    ANIMAL("animal", Scene.OTHER),
    INDOOR("indoor", Scene.OTHER),
    DOCUMENT("document", Scene.OTHER),
    OTHER("other", Scene.OTHER),
}

/** How sure the model is of a subject, from 0 to 1. */
data class Guess(val subject: Subject, val confidence: Float)

/**
 * The last step from what the image model saw to a [Subject].
 *
 * @param numbers for each subject, one weight for each number the model gives and then one to add
 */
class SubjectHead(private val numbers: FloatArray) {
    private val inputs = numbers.size / Subject.entries.size - 1

    init {
        require(numbers.size == Subject.entries.size * (inputs + 1)) { "${numbers.size} numbers do not fit" }
    }

    fun guess(seen: FloatArray): Guess {
        require(seen.size == inputs) { "Expected $inputs numbers, got ${seen.size}" }
        val scores = FloatArray(Subject.entries.size) { row ->
            val start = row * (inputs + 1)
            var sum = numbers[start + inputs]
            for (i in 0 until inputs) sum += numbers[start + i] * seen[i]
            sum
        }
        val best = scores.indices.maxBy { scores[it] }
        val total = scores.sumOf { exp((it - scores[best]).toDouble()) }
        return Guess(Subject.entries[best], (1 / total).toFloat())
    }
}
