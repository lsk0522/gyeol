package io.github.lsk0522.gyeol.core.video

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/** How the sound is treated at one moment. @property wind from 0 to 1 */
data class Loudness(val gain: Float, val wind: Float)

/** What the clip that is heard at [time] asks for. Speed is already behind us here: [time] is that of the result. */
fun VideoEdits.loudnessAt(run: Run, time: Long): Loudness {
    val index = at(run, time).clip
    val sound = clips[index].sound
    if (sound.isMuted) return Loudness(0f, 0f)
    val fadeIn = sound.fadeIn * SECOND / 10
    val fadeOut = sound.fadeOut * SECOND / 10
    val up = if (fadeIn == 0L) 1f else (time - starts[index]).toFloat() / fadeIn
    val down = if (fadeOut == 0L) 1f else (endOf(index) - time).toFloat() / fadeOut
    val part = minOf(up, down).coerceIn(0f, 1f)
    // Loudness is felt in steps of equal ratio, so a straight line would seem to jump at its quiet end.
    return Loudness(sound.volume / 100f * part * part, sound.wind / 100f)
}

/** Whether [SoundShaper] has anything to do. */
val VideoEdits.changesSound: Boolean get() = clips.any { !it.sound.isUnchanged }

/**
 * Makes sound louder or quieter, fades it and takes the rumble of wind out.
 *
 * Wind is loud below about 200 Hz, where little else is. That part is turned down only while it drowns out the rest, so
 * music and voices keep their low notes. Everything glides, because a jump would be heard as a click.
 */
class SoundShaper(private val rate: Int, private val channels: Int) {
    private val splits = List(channels) { Split(rate, WIND_BELOW) }
    private var gain = Float.NaN
    private var lowGain = 1f
    private var lowLevel = 0f
    private var highLevel = 0f
    private val levelStep = 1 - exp(-1f / (rate * 0.05f))

    /**
     * Changes [samples] in place, channel by channel for each moment, from -1 to 1.
     *
     * @param at the treatment for the first of them, counted from 0. Asked for every [BLOCK] moments.
     */
    fun shape(samples: FloatArray, count: Int = samples.size / channels, at: (Int) -> Loudness) {
        var start = 0
        while (start < count) {
            val end = minOf(start + BLOCK, count)
            val wanted = at(start)
            if (gain.isNaN()) gain = wanted.gain
            val gainStep = (wanted.gain - gain) / BLOCK
            for (i in start until end) {
                gain += gainStep
                val from = i * channels
                if (wanted.wind > 0 || lowGain < 0.999f) calm(samples, from, wanted.wind)
                for (c in from until from + channels) samples[c] = limited(samples[c] * gain)
            }
            start = end
        }
    }

    private fun calm(samples: FloatArray, from: Int, wind: Float) {
        var low = 0f
        var high = 0f
        for (c in 0 until channels) {
            splits[c].next(samples[from + c])
            low += abs(splits[c].low)
            high += abs(splits[c].high)
        }
        lowLevel += (low - lowLevel) * levelStep
        highLevel += (high - highLevel) * levelStep
        // Up to one and a half times as much below as above is what voices and music have.
        val drowned = (1.5f * highLevel + 1e-5f) / (lowLevel + 1e-5f)
        val wanted = 1 - wind * sqrt(1 - minOf(1f, drowned))
        lowGain += (wanted - lowGain) * levelStep
        for (c in 0 until channels) samples[from + c] = splits[c].high + (samples[from + c] - splits[c].high) * lowGain
    }

    /** Bends the loudest parts instead of cutting them off, which would crackle. */
    private fun limited(value: Float): Float {
        val size = abs(value)
        if (size <= KNEE) return value
        val bent = KNEE + (1 - KNEE) * tanh((size - KNEE) / (1 - KNEE))
        return if (value < 0) -bent else bent
    }

    /** What is lower and what is higher than [cutoff], by second order filters after the cookbook of R. Bristow-Johnson. */
    private class Split(rate: Int, cutoff: Float) {
        private val lowPart: Float
        private val highPart: Float
        private val a1: Float
        private val a2: Float
        private var x1 = 0f
        private var x2 = 0f
        private var low1 = 0f
        private var low2 = 0f
        private var high1 = 0f
        private var high2 = 0f
        val low: Float get() = low1
        val high: Float get() = high1

        init {
            val turn = 2 * PI * cutoff / rate
            val alpha = sin(turn) / sqrt(2.0)
            lowPart = ((1 - cos(turn)) / 2 / (1 + alpha)).toFloat()
            highPart = ((1 + cos(turn)) / 2 / (1 + alpha)).toFloat()
            a1 = (-2 * cos(turn) / (1 + alpha)).toFloat()
            a2 = ((1 - alpha) / (1 + alpha)).toFloat()
        }

        fun next(x: Float) {
            val nextLow = lowPart * (x + 2 * x1 + x2) - a1 * low1 - a2 * low2
            val nextHigh = highPart * (x - 2 * x1 + x2) - a1 * high1 - a2 * high2
            x2 = x1
            x1 = x
            low2 = low1
            low1 = nextLow
            high2 = high1
            high1 = nextHigh
        }
    }

    companion object {
        /** About a millisecond, so that a fade has no steps. */
        const val BLOCK = 64
        private const val WIND_BELOW = 200f
        private const val KNEE = 0.89f
    }
}
