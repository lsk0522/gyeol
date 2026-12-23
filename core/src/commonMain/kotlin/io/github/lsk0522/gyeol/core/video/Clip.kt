package io.github.lsk0522.gyeol.core.video

import io.github.lsk0522.gyeol.core.edit.Edits
import kotlin.math.abs

/** Every time is in microseconds, as the video players count it. */
const val SECOND = 1_000_000L

/**
 * A video on the phone. It is never changed.
 *
 * @property width the size as it is watched, with a video that was filmed upright already turned
 * @property frameRate frames in a second, or zero when the file does not tell
 * @property isHdr whether it was filmed with more brightness than ordinary videos can hold
 */
data class Source(
    val uri: String,
    val width: Int,
    val height: Int,
    val length: Long,
    val frameRate: Float = 0f,
    val hasSound: Boolean = true,
    val isHdr: Boolean = false,
)

/**
 * What is done to the sound of a clip.
 *
 * @property volume in percent of how it was recorded
 * @property wind how much of the low rumble of wind is taken out, in percent
 * @property fadeIn how long the sound takes to come up, in tenths of a second. The same for [fadeOut] at the end.
 */
data class ClipSound(
    val volume: Int = 100,
    val isMuted: Boolean = false,
    val wind: Int = 0,
    val fadeIn: Int = 0,
    val fadeOut: Int = 0,
) {
    val isUnchanged: Boolean get() = this == ClipSound()

    internal fun encode() = listOf(volume, if (isMuted) 1 else 0, wind, fadeIn, fadeOut).joinToString(",")

    companion object {
        const val MAX_VOLUME = 200
        const val MAX_FADE = 50

        internal fun decode(text: String): ClipSound? {
            val numbers = text.split(',').map { it.toIntOrNull() ?: return null }
            if (numbers.size < 5) return null
            return ClipSound(
                numbers[0].coerceIn(0, MAX_VOLUME), numbers[1] == 1, numbers[2].coerceIn(0, 100),
                numbers[3].coerceIn(0, MAX_FADE), numbers[4].coerceIn(0, MAX_FADE),
            )
        }
    }
}

/** How the picture looks at one moment. In between, it changes smoothly. @property at a time in the source */
data class Key(val at: Long, val edits: Edits)

/**
 * A piece of a source.
 *
 * @property source its place in [VideoEdits.sources]
 * @property from the first moment of the source that is shown. [to] is the first that no longer is.
 * @property edits how it looks as long as there are no [keys]
 * @property keys in order of time. Those outside of the piece come back into play when it is made longer.
 * @property speed in percent. 50 is slow motion.
 */
data class Clip(
    val source: Int,
    val from: Long,
    val to: Long,
    val edits: Edits = Edits(),
    val keys: List<Key> = emptyList(),
    val speed: Int = 100,
    val sound: ClipSound = ClipSound(),
) {
    /** How long it is watched. */
    val length: Long get() = (to - from) * 100 / speed

    /** The look at a moment of the source. */
    fun editsAt(time: Long): Edits {
        if (keys.isEmpty()) return edits
        val next = keys.indexOfFirst { it.at > time }
        if (next == 0) return keys.first().edits
        if (next < 0) return keys.last().edits
        val before = keys[next - 1]
        val after = keys[next]
        return blend(before.edits, after.edits, (time - before.at).toFloat() / (after.at - before.at))
    }

    /** The key that a finger at [time] means. */
    fun keyNear(time: Long): Key? = keys.minByOrNull { abs(it.at - time) }?.takeIf { abs(it.at - time) <= KEY_REACH }

    fun withKey(key: Key): Clip {
        val there = keyNear(key.at)
        return copy(keys = (keys - listOfNotNull(there).toSet() + key.copy(at = there?.at ?: key.at)).sortedBy { it.at })
    }

    /** Taking the last key away leaves the look it had. */
    fun withoutKey(key: Key): Clip {
        val rest = keys - key
        return copy(keys = rest, edits = if (rest.isEmpty()) key.edits else edits)
    }

    internal fun mapEdits(change: (Edits) -> Edits): Clip =
        copy(edits = change(edits), keys = keys.map { it.copy(edits = change(it.edits)) })

    companion object {
        /** Shorter pieces cannot be seen, and some phones cannot cut them. */
        const val SHORTEST = 100_000L

        /** About one frame. */
        private const val KEY_REACH = 40_000L

        val Speeds = 25..400
    }
}
