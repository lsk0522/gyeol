package io.github.lsk0522.gyeol.core.edit

import kotlin.math.abs
import kotlin.math.log2

/** How several photos that were picked together were most likely meant. */
object Brackets {
    /** How much light a camera let in, in steps of twice as much. Null when it does not say. */
    fun light(seconds: Float?, opening: Float?, sensitivity: Float?): Float? {
        if (seconds == null || seconds <= 0 || sensitivity == null || sensitivity <= 0) return null
        return log2(seconds * sensitivity / (opening ?: 1f).let { it * it })
    }

    /** Whether some of them are clearly darker or brighter than others. */
    fun differ(light: List<Float?>): Boolean {
        val known = light.filterNotNull()
        return known.size == light.size && known.size > 1 && known.max() - known.min() > STEP
    }

    /**
     * How many in a row show the same with different light, before the camera was turned. 1 when each is on its own.
     *
     * @param light of each photo, in the order in which they were taken
     */
    fun together(light: List<Float?>): Int {
        if (!differ(light)) return 1
        val all = light.filterNotNull()
        return (2..7).firstOrNull { size ->
            if (all.size % size != 0 || all.size / size < 2) return@firstOrNull false
            val first = all.take(size)
            // Every photo of a row is different, and each row changes in the same way.
            first.sorted().zipWithNext().all { (a, b) -> b - a > STEP } && all.chunked(size).all { row ->
                row.indices.all { abs(row[it] - row[0] - (first[it] - first[0])) < 0.4f }
            }
        } ?: 1
    }

    private const val STEP = 0.6f
}
