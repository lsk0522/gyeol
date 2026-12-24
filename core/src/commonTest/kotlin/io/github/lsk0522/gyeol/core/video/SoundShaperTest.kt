package io.github.lsk0522.gyeol.core.video

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SoundShaperTest {
    private val rate = 48_000
    private fun tone(hertz: Int, loud: Float, seconds: Int = 2) =
        FloatArray(rate * seconds) { (sin(2 * PI * hertz * it / rate) * loud).toFloat() }

    private fun FloatArray.shaped(loudness: Loudness) = copyOf().also { SoundShaper(rate, 1).shape(it) { loudness } }

    /** The loudness of the second half, when everything has settled. */
    private fun FloatArray.level(): Float = sqrt(drop(size / 2).sumOf { (it * it).toDouble() } / (size / 2)).toFloat()

    @Test
    fun soundThatIsLeftAloneStaysTheSame() {
        val sound = tone(440, 0.8f)
        assertTrue(sound.contentEquals(sound.shaped(Loudness(1f, 0f))))
    }

    @Test
    fun loudSoundIsBentAndNotCut() {
        val loud = tone(440, 0.7f).shaped(Loudness(2f, 0f))
        assertTrue(loud.all { abs(it) < 1f })
        assertTrue(loud.max() > 0.95f)
        assertEquals(tone(440, 0.4f).level(), tone(440, 0.2f).shaped(Loudness(2f, 0f)).level(), 0.01f)
    }

    @Test
    fun windGoesAndVoicesStay() {
        val rumble = tone(45, 0.5f)
        val voice = tone(700, 0.05f)
        val both = FloatArray(rumble.size) { rumble[it] + voice[it] }.shaped(Loudness(1f, 1f))
        assertTrue(rumble.shaped(Loudness(1f, 1f)).level() < rumble.level() * 0.15f)
        assertTrue(both.level() < rumble.level() * 0.35f, "${both.level()} of ${rumble.level()}")
        assertTrue(both.level() > voice.level() * 0.9f)
        // A voice with its own low notes is not wind.
        val song = FloatArray(rumble.size) { rumble[it] * 0.2f + 6 * voice[it] }
        assertEquals(song.level(), song.shaped(Loudness(1f, 1f)).level(), song.level() * 0.03f)
    }

    @Test
    fun nothingClicks() {
        val sound = tone(100, 0.5f, 1)
        val step = sound.toList().zipWithNext { a, b -> abs(a - b) }.max()
        SoundShaper(rate, 1).shape(sound) { if (it < rate / 2) Loudness(1f, 0f) else Loudness(0f, 0f) }
        // Without gliding, the sound would jump by up to 0.5.
        assertTrue(sound.toList().zipWithNext { a, b -> abs(a - b) }.max() < step + 0.5f / 60)
        assertEquals(0f, abs(sound.last()))
    }

    @Test
    fun fadesFollowTheClipAndNotTheFile() {
        val source = Source("a", 100, 100, 10 * SECOND)
        val edits = VideoEdits(source).split(4 * SECOND)
            .withSound(0, ClipSound(fadeOut = 10)).withSound(1, ClipSound(fadeIn = 20))
        fun gain(time: Long) = edits.loudnessAt(edits.runs[0], time).gain
        assertEquals(1f, gain(0))
        assertEquals(0.25f, gain(4 * SECOND - SECOND / 2), 0.001f)
        assertEquals(0f, gain(4 * SECOND), 0.001f)
        assertEquals(0.25f, gain(5 * SECOND), 0.001f)
        assertEquals(1f, gain(9 * SECOND))
        assertTrue(edits.changesSound)
        assertEquals(0f, edits.withSound(1, ClipSound(isMuted = true)).let { it.loudnessAt(it.runs[0], 9 * SECOND) }.gain)
    }
}
