package io.github.lsk0522.gyeol.video

import android.graphics.Color
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

private const val RATE = 48_000

/** How much later than it should Android's own encoder puts the sound, in samples. Nothing in the file says so. */
private val EncoderDelay = if (Build.VERSION.SDK_INT < 29) 2048 else 1600

/** One frame of a video as numbers: its time in microseconds and the average colour of the middle. */
class SeenFrame(val time: Long, val color: Int) {
    val brightness: Int get() = (Color.red(color) * 3 + Color.green(color) * 6 + Color.blue(color)) / 10
}

/** Films that tests make themselves, and ways to look at what came out. */
object TestVideo {
    /**
     * Writes a film.
     *
     * @param frames how many frames, of which each is filled by [color]
     * @param sound the loudness of a tone at a time in seconds, or null for a silent film
     */
    fun write(
        file: File, width: Int = 320, height: Int = 240, rate: Int = 30, frames: Int = 90, turn: Int = 0,
        sound: ((Double) -> Float)? = { 0.3f }, color: (Int) -> Int,
    ) {
        val pictures = encodePictures(width, height, rate, frames, color)
        val tones = sound?.let { encodeSound(frames.toDouble() / rate, it) }
        val muxer = MediaMuxer(file.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        muxer.setOrientationHint(turn)
        val tracks = listOfNotNull(pictures, tones).map { muxer.addTrack(it.format) to it }
        muxer.start()
        for ((track, encoded) in tracks) for ((data, info) in encoded.pieces) muxer.writeSampleData(track, ByteBuffer.wrap(data), info)
        muxer.stop()
        muxer.release()
    }

    private class Encoded(val format: MediaFormat, val pieces: List<Pair<ByteArray, MediaCodec.BufferInfo>>)

    private fun encodePictures(width: Int, height: Int, rate: Int, frames: Int, color: (Int) -> Int): Encoded {
        val format = MediaFormat.createVideoFormat("video/avc", width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            setInteger(MediaFormat.KEY_BIT_RATE, 4_000_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, rate)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        var frame = 0
        return encode(format) { codec, input ->
            if (frame == frames) return@encode null
            codec.getInputImage(input)!!.fill(color(frame))
            (width * height * 3 / 2) to frame++ * 1_000_000L / rate
        }
    }

    private fun encodeSound(seconds: Double, loudness: (Double) -> Float): Encoded {
        val format = MediaFormat.createAudioFormat("audio/mp4a-latm", RATE, 1).apply {
            setInteger(MediaFormat.KEY_BIT_RATE, 128_000)
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
        }
        val total = (seconds * RATE).toInt()
        var done = 0
        val pieces = encode(format) { codec, input ->
            if (done == total) return@encode null
            val buffer = codec.getInputBuffer(input)!!.order(ByteOrder.nativeOrder())
            val count = minOf(buffer.remaining() / 2, 1024, total - done)
            val time = done * 1_000_000L / RATE
            repeat(count) {
                val at = (done + it + EncoderDelay).toDouble() / RATE
                buffer.putShort((loudness(at) * sin(2 * PI * 1000 * at) * 32767).roundToInt().toShort())
            }
            done += count
            count * 2 to time
        }.pieces
        // Android 7 gives the setup data in a much larger buffer, which its own muxer cannot take. This is the same data.
        val written = MediaFormat.createAudioFormat("audio/mp4a-latm", RATE, 1).apply {
            setByteBuffer("csd-0", ByteBuffer.wrap(byteArrayOf(0x11, 0x88.toByte())))
        }
        return Encoded(written, pieces)
    }

    /** @param feed fills an input buffer and returns its size and time, or null at the end */
    private fun encode(format: MediaFormat, feed: (MediaCodec, Int) -> Pair<Int, Long>?): Encoded {
        val codec = MediaCodec.createEncoderByType(format.getString(MediaFormat.KEY_MIME)!!)
        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        codec.start()
        val pieces = mutableListOf<Pair<ByteArray, MediaCodec.BufferInfo>>()
        run(codec, { input ->
            feed(codec, input)?.let { (size, time) -> codec.queueInputBuffer(input, 0, size, time, 0); true } ?: false
        }) { output, info ->
            if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                val data = ByteArray(info.size)
                codec.getOutputBuffer(output)!!.apply { position(info.offset) }.get(data)
                pieces += data to MediaCodec.BufferInfo().apply { set(0, info.size, info.presentationTimeUs, info.flags) }
            }
        }
        val made = codec.outputFormat
        codec.release()
        return Encoded(made, pieces)
    }

    private fun run(codec: MediaCodec, feed: (Int) -> Boolean, take: (Int, MediaCodec.BufferInfo) -> Unit) {
        val info = MediaCodec.BufferInfo()
        var isFed = false
        while (true) {
            if (!isFed) {
                val input = codec.dequeueInputBuffer(5_000)
                if (input >= 0 && !feed(input)) {
                    isFed = true
                    codec.queueInputBuffer(input, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                }
            }
            val output = codec.dequeueOutputBuffer(info, 5_000)
            if (output < 0) continue
            take(output, info)
            codec.releaseOutputBuffer(output, false)
            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
        }
    }

    private fun Image.fill(color: Int) {
        val r = Color.red(color)
        val g = Color.green(color)
        val b = Color.blue(color)
        val values = intArrayOf(
            16 + ((66 * r + 129 * g + 25 * b + 128) shr 8),
            128 + ((-38 * r - 74 * g + 112 * b + 128) shr 8), 128 + ((112 * r - 94 * g - 18 * b + 128) shr 8),
        )
        planes.forEachIndexed { i, plane ->
            val across = if (i == 0) width else width / 2
            val down = if (i == 0) height else height / 2
            for (y in 0 until down) for (x in 0 until across) {
                plane.buffer.put(y * plane.rowStride + x * plane.pixelStride, values[i].toByte())
            }
        }
    }

    fun formats(file: File): List<MediaFormat> = MediaExtractor().run {
        setDataSource(file.path)
        (0 until trackCount).map(::getTrackFormat).also { release() }
    }

    /** All frames in the order in which they are shown. */
    fun frames(file: File): List<SeenFrame> = buildList {
        decode(file, "video/") { codec, output, info ->
            if (info.size > 0) codec.getOutputImage(output)?.use { add(SeenFrame(info.presentationTimeUs, it.middle())) }
        }
    }

    private fun Image.middle(): Int {
        fun average(plane: Int, part: Int): Double {
            val from = planes[plane]
            var sum = 0
            for (y in -4 until 4) for (x in -4 until 4) {
                val row = cropRect.centerY() / part + y
                val column = cropRect.centerX() / part + x
                sum += from.buffer.get(row * from.rowStride + column * from.pixelStride).toInt() and 0xFF
            }
            return sum / 64.0
        }
        val y = 1.164 * (average(0, 1) - 16)
        val u = average(1, 2) - 128
        val v = average(2, 2) - 128
        fun level(value: Double) = value.roundToInt().coerceIn(0, 255)
        return Color.rgb(level(y + 1.596 * v), level(y - 0.392 * u - 0.813 * v), level(y + 2.017 * u))
    }

    /** The loudest sample of each millisecond. */
    fun loudness(file: File): FloatArray {
        val result = mutableListOf<Float>()
        decode(file, "audio/") { codec, output, info ->
            val rate = codec.outputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val channels = codec.outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val samples = codec.getOutputBuffer(output)!!.order(ByteOrder.nativeOrder()).asShortBuffer()
            for (i in 0 until info.size / 2 / channels) {
                val place = ((info.presentationTimeUs + i * 1_000_000L / rate) / 1000).toInt()
                if (place < 0) continue
                while (result.size <= place) result += 0f
                result[place] = maxOf(result[place], abs(samples[i * channels] / 32768f))
            }
        }
        return result.toFloatArray()
    }

    private fun decode(file: File, kind: String, take: (MediaCodec, Int, MediaCodec.BufferInfo) -> Unit) {
        val extractor = MediaExtractor()
        extractor.setDataSource(file.path)
        val track = (0 until extractor.trackCount).first {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)!!.startsWith(kind)
        }
        extractor.selectTrack(track)
        val format = extractor.getTrackFormat(track)
        if (kind == "video/") {
            format.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
        }
        val codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
        codec.configure(format, null, null, 0)
        codec.start()
        run(codec, { input ->
            val size = extractor.readSampleData(codec.getInputBuffer(input)!!, 0)
            if (size >= 0) codec.queueInputBuffer(input, 0, size, extractor.sampleTime, 0)
            extractor.advance()
            size >= 0
        }) { output, info -> take(codec, output, info) }
        codec.release()
        extractor.release()
    }
}
