package io.github.lsk0522.gyeol.video

import android.content.Context
import android.graphics.Bitmap
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.util.Log
import android.util.LruCache
import androidx.core.net.toUri
import io.github.lsk0522.gyeol.core.video.SECOND
import io.github.lsk0522.gyeol.core.video.Source
import java.io.IOException
import kotlin.math.abs
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Small frames and the loudness of videos, to find one's way in them. */
class Filmstrips(private val context: Context, private val files: VideoFiles) {
    private val frames = LruCache<Pair<String, Long>, Bitmap>(REMEMBERED)
    private val waves = LruCache<String, FloatArray>(8)
    private val framesLock = Mutex()
    private val wavesLock = Mutex()
    private var reader: Pair<String, FrameReader>? = null

    /** A small frame near [time]. The same one for all times close to each other. */
    suspend fun frame(source: Source, time: Long): Bitmap? {
        val key = source.uri to time / STEP * STEP
        frames[key]?.let { return it }
        // One after the other: phones have only a few decoders, and the player needs one of them.
        return framesLock.withLock {
            frames[key] ?: withContext(Dispatchers.IO) {
                try {
                    val open = reader?.takeIf { it.first == source.uri }?.second ?: files.look(source.uri).also {
                        reader?.second?.close()
                        reader = source.uri to it
                    }
                    open.frame(source, key.second.coerceAtMost(source.length - 1), EDGE, isExact = false)
                } catch (e: IOException) {
                    Log.w("Gyeol", "No small frames of ${source.uri}", e)
                    null
                }
            }?.also { frames.put(key, it) }
        }
    }

    /** Lets go of the file that was looked at last. */
    suspend fun rest() = framesLock.withLock {
        reader?.second?.close()
        reader = null
    }

    /** How loud each [WAVE_STEP] of a file is, from 0 to 1. Empty when it has no sound. */
    suspend fun wave(source: Source): FloatArray {
        if (!source.hasSound) return FloatArray(0)
        waves[source.uri]?.let { return it }
        return wavesLock.withLock {
            waves[source.uri] ?: withContext(Dispatchers.IO) {
                try {
                    listen(source)
                } catch (e: IOException) {
                    Log.w("Gyeol", "Could not listen to ${source.uri}", e)
                    FloatArray(0)
                } catch (e: IllegalStateException) {
                    // The decoder gave up. Only the drawing of the sound is missing then.
                    Log.w("Gyeol", "Could not listen to ${source.uri}", e)
                    FloatArray(0)
                }
            }.also { waves.put(source.uri, it) }
        }
    }

    private suspend fun listen(source: Source): FloatArray {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, source.uri.toUri(), null)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/")
            } ?: return FloatArray(0)
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            codec = MediaCodec.createDecoderByType(requireNotNull(format.getString(MediaFormat.KEY_MIME)))
            codec.configure(format, null, null, 0)
            codec.start()
            val sums = DoubleArray((source.length / WAVE_STEP).toInt() + 1)
            val counts = IntArray(sums.size)
            decode(extractor, codec) { time, value ->
                val place = (time / WAVE_STEP).toInt()
                if (place in sums.indices) {
                    sums[place] += value * value.toDouble()
                    counts[place]++
                }
            }
            val loud = FloatArray(sums.size) { if (counts[it] == 0) 0f else sqrt(sums[it] / counts[it]).toFloat() }
            // Quiet recordings are drawn as large as loud ones, or there would be nothing to see.
            val most = maxOf(loud.max(), QUIET)
            return FloatArray(loud.size) { loud[it] / most }
        } finally {
            codec?.release()
            extractor.release()
        }
    }

    /** @param hear gets the time and value of some of the samples. All of them would take long and show no more. */
    private suspend fun decode(extractor: MediaExtractor, codec: MediaCodec, hear: (Long, Float) -> Unit) {
        val info = MediaCodec.BufferInfo()
        var isAtEnd = false
        var idle = 0
        while (idle < MOST_IDLE) {
            currentCoroutineContext().ensureActive()
            if (!isAtEnd) {
                val input = codec.dequeueInputBuffer(TIMEOUT)
                if (input >= 0) {
                    val size = extractor.readSampleData(requireNotNull(codec.getInputBuffer(input)), 0)
                    isAtEnd = size < 0
                    codec.queueInputBuffer(
                        input, 0, size.coerceAtLeast(0), extractor.sampleTime.coerceAtLeast(0),
                        if (isAtEnd) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0,
                    )
                    extractor.advance()
                }
            }
            val output = codec.dequeueOutputBuffer(info, TIMEOUT)
            if (output < 0) {
                if (isAtEnd) idle++
                continue
            }
            idle = 0
            val format = codec.outputFormat
            val rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val isShort = !format.containsKey(MediaFormat.KEY_PCM_ENCODING) ||
                format.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_16BIT
            val samples = codec.getOutputBuffer(output)
            if (samples != null && isShort) {
                val values = samples.asShortBuffer()
                for (i in 0 until info.size / 2 step channels * SKIP) {
                    hear(info.presentationTimeUs + i / channels * SECOND / rate, abs(values[i] / 32768f))
                }
            }
            codec.releaseOutputBuffer(output, false)
            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
        }
    }

    companion object {
        /** How long one bar of the wave stands for. */
        const val WAVE_STEP = 50_000L
        private const val STEP = SECOND / 2
        private const val EDGE = 192
        private const val REMEMBERED = 240
        private const val QUIET = 0.02f
        private const val SKIP = 8
        private const val TIMEOUT = 10_000L
        private const val MOST_IDLE = 100
    }
}
