@file:OptIn(UnstableApi::class)

package io.github.lsk0522.gyeol.video

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Timeline
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.StreamMetadata
import androidx.media3.common.audio.AudioProcessor.UnhandledAudioFormatException
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import io.github.lsk0522.gyeol.core.video.Loudness
import io.github.lsk0522.gyeol.core.video.Run
import io.github.lsk0522.gyeol.core.video.SECOND
import io.github.lsk0522.gyeol.core.video.SoundShaper
import io.github.lsk0522.gyeol.core.video.VideoEdits
import io.github.lsk0522.gyeol.core.video.loudnessAt
import java.nio.ByteBuffer
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** Tells how loud each moment of a stream of sound should be. */
interface SoundGuide {
    /** The stream starts anew. */
    fun start(at: StreamMetadata)

    /** @param passed how much has been heard since then, in microseconds */
    fun loudness(passed: Long): Loudness

    /** How much of the stream may be heard at most since it started, in microseconds. */
    val limit: Long? get() = null
}

/** Changes the sound between the decoder and the speaker or the saved file. */
class SoundProcessor(private val guide: SoundGuide) : BaseAudioProcessor() {
    private var shaper: SoundShaper? = null
    private var passed = 0L
    private var samples = FloatArray(0)

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) throw UnhandledAudioFormatException(inputAudioFormat)
        return inputAudioFormat
    }

    override fun onFlush(streamMetadata: StreamMetadata) {
        shaper = SoundShaper(inputAudioFormat.sampleRate, inputAudioFormat.channelCount)
        passed = 0
        guide.start(streamMetadata)
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val rate = inputAudioFormat.sampleRate
        val channels = inputAudioFormat.channelCount
        val count = inputBuffer.remaining() / inputAudioFormat.bytesPerFrame
        if (count == 0) return
        // A little too much sound at each cut would add up, until it no longer fits the picture.
        val left = guide.limit?.let { (it * rate / SECOND.toDouble()).roundToLong() - passed } ?: Long.MAX_VALUE
        val kept = minOf(count.toLong(), left).toInt().coerceAtLeast(0)
        if (samples.size < kept * channels) samples = FloatArray(kept * channels)
        for (i in 0 until kept * channels) samples[i] = inputBuffer.short / 32768f
        inputBuffer.position(inputBuffer.limit())
        if (kept == 0) return
        shaper!!.shape(samples, kept) { guide.loudness((passed + it) * SECOND / rate) }
        val output = replaceOutputBuffer(kept * inputAudioFormat.bytesPerFrame)
        for (i in 0 until kept * channels) output.putShort((samples[i] * 32768f).roundToInt().coerceIn(-32768, 32767).toShort())
        output.flip()
        passed += kept
    }

    override fun onReset() {
        shaper = null
    }
}

/** While playing, the sound still has its own speed here, and one file follows the other without a new start. */
class PlayedSound(private val edits: () -> VideoEdits) : SoundGuide {
    private var run = 0
    private var from = 0L

    override fun start(at: StreamMetadata) {
        val period = at.periodUid?.let { at.timeline.getIndexOfPeriod(it) } ?: C.INDEX_UNSET
        run = if (period == C.INDEX_UNSET) 0
        else at.timeline.getPeriod(period, Timeline.Period()).windowIndex
        from = at.positionOffsetUs
    }

    override fun loudness(passed: Long): Loudness {
        val edits = edits()
        var run = edits.runs.getOrNull(run) ?: return Loudness(1f, 0f)
        var inside = from + passed
        while (inside >= run.to - run.from) {
            val next = edits.runs.getOrNull(this.run + 1) ?: break
            inside -= run.to - run.from
            from -= run.to - run.from
            this.run++
            run = next
        }
        return edits.loudnessAt(run, run.start + inside * 100 / run.speed)
    }
}

/** In a saved video each run has its own stream, which already has the speed of the result. */
class SavedSound(private val edits: VideoEdits, private val run: Run) : SoundGuide {
    private var from = 0L
    override val limit: Long get() = run.length - from

    override fun start(at: StreamMetadata) {
        from = at.positionOffsetUs
    }

    override fun loudness(passed: Long): Loudness = edits.loudnessAt(run, run.start + from + passed)
}
