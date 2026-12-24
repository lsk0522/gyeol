package io.github.lsk0522.gyeol.video

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.core.graphics.createBitmap
import androidx.media3.common.util.UnstableApi
import androidx.media3.inspector.MediaExtractorCompat
import java.io.Closeable
import java.io.IOException
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Gets single frames out of a video with a decoder of its own.
 *
 * Android has a class for that, but the one of Android 7 always gives a frame that stands for itself instead of the one
 * asked for, in some videos the first for every time. Its way to read files does not always find a time either.
 * Newer ones give up on large frames that build on many others.
 */
@OptIn(UnstableApi::class)
class FrameDecoder(context: Context, uri: Uri) : Closeable {
    private val extractor = MediaExtractorCompat(context)
    private val codec: MediaCodec
    private val turn: Int

    /** How long one frame is shown, about. */
    private val step: Long

    /** The time of the frame that came out last, while the ones after it can still follow. */
    private var last: Long? = null
    private var isFed = false

    /** Whether the decoder has got anything. Emptied before that, a newer one forgets how the video is packed. */
    private var hasBegun = false

    /** Whether frames that stand for themselves, which are found quickly, are far apart. */
    private var isSparse = false

    init {
        var made: MediaCodec? = null
        try {
            extractor.setDataSource(uri, 0)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("video/")
            } ?: throw IOException("No picture in $uri")
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            turn = format.number(MediaFormat.KEY_ROTATION) ?: 0
            step = 1_000_000L / (format.number(MediaFormat.KEY_FRAME_RATE)?.takeIf { it > 0 } ?: 30)
            format.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            made = MediaCodec.createDecoderByType(requireNotNull(format.getString(MediaFormat.KEY_MIME)))
            made.configure(format, null, null, 0)
            made.start()
            codec = made
        } catch (e: Exception) {
            made?.release()
            extractor.release()
            throw if (e is IOException) e else IOException("Could not open $uri", e)
        }
    }

    /**
     * The upright frame at [time], with both sides at least as long as asked for unless the video is smaller.
     *
     * @param isExact otherwise a frame nearby will do, which is found much faster
     */
    fun frame(time: Long, width: Int, height: Int, isExact: Boolean): Bitmap? {
        if (!isExact && !isSparse) {
            seek(time, MediaExtractorCompat.SEEK_TO_CLOSEST_SYNC)
            isSparse = abs(extractor.sampleTime - time) > NEARBY
        }
        val goal = if (isExact || isSparse) startNear(time) else Long.MIN_VALUE
        val info = MediaCodec.BufferInfo()
        var idle = 0
        while (idle < MOST_IDLE) {
            feed()
            val output = codec.dequeueOutputBuffer(info, TIMEOUT)
            if (output < 0) {
                if (output == MediaCodec.INFO_TRY_AGAIN_LATER) idle++
                continue
            }
            idle = 0
            val isEnd = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
            if (info.size > 0) last = info.presentationTimeUs
            // At the end, the last frame has been let go already, so it is looked for from its own time.
            if (info.size > 0 && info.presentationTimeUs + step * 3 / 4 > goal) {
                val bitmap = codec.getOutputImage(output)?.use { it.toBitmap(codec.getOutputFormat(output), width, height) }
                codec.releaseOutputBuffer(output, false)
                if (isEnd) last = null
                if (bitmap == null) Log.w("Gyeol", "The frame at $time cannot be read as ${codec.outputFormat}")
                return bitmap?.turned()
            }
            codec.releaseOutputBuffer(output, false)
            if (isEnd) {
                val end = last ?: return null
                last = null
                return if (end < time) frame(end, width, height, isExact = true) else null
            }
        }
        Log.w("Gyeol", "The decoder does not get to $time, only to $last")
        last = null
        return null
    }

    /** Goes on from the last frame if that is shorter than beginning at the next frame that stands for itself. */
    private fun startNear(time: Long): Long {
        val last = last
        if (last == null || time <= last || time - last > WORTH_GOING_ON) seek(time, MediaExtractorCompat.SEEK_TO_PREVIOUS_SYNC)
        return time
    }

    private fun seek(time: Long, mode: Int) {
        extractor.seekTo(time, mode)
        if (hasBegun) codec.flush()
        isFed = false
        last = null
    }

    private fun feed() {
        while (!isFed) {
            val input = codec.dequeueInputBuffer(0)
            if (input < 0) return
            val size = extractor.readSampleData(requireNotNull(codec.getInputBuffer(input)), 0)
            isFed = size < 0
            codec.queueInputBuffer(
                input, 0, size.coerceAtLeast(0), extractor.sampleTime.coerceAtLeast(0),
                if (isFed) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0,
            )
            hasBegun = true
            extractor.advance()
        }
    }

    private fun Bitmap.turned(): Bitmap =
        if (turn == 0) this else Bitmap.createBitmap(this, 0, 0, width, height, Matrix().apply { setRotate(turn.toFloat()) }, false)

    /** Takes every second, third or later pixel where fewer are enough. */
    private fun Image.toBitmap(format: MediaFormat, wantedWidth: Int, wantedHeight: Int): Bitmap? {
        // Some keep more than eight bits for each value of an HDR video.
        if (this.format != ImageFormat.YUV_420_888) return null
        val area = cropRect
        val isSideways = turn % 180 != 0
        val skip = minOf(
            area.width() / if (isSideways) wantedHeight else wantedWidth, area.height() / if (isSideways) wantedWidth else wantedHeight,
        ).coerceAtLeast(1)
        val across = area.width() / skip
        val down = area.height() / skip
        val colors = Colors(format, area.width(), area.height())
        val rows = planes.map { ByteArray(it.rowStride) }
        val line = IntArray(across)
        val bitmap = createBitmap(across, down)
        for (y in 0 until down) {
            val row = area.top + y * skip
            planes.forEachIndexed { i, plane ->
                plane.buffer.position((if (i == 0) row else row / 2) * plane.rowStride)
                // The last row ends with its last pixel.
                plane.buffer.get(rows[i], 0, minOf(plane.rowStride, plane.buffer.remaining()))
            }
            for (x in 0 until across) {
                val column = area.left + x * skip
                line[x] = colors.of(
                    rows[0][column * planes[0].pixelStride].toInt() and 0xFF,
                    rows[1][column / 2 * planes[1].pixelStride].toInt() and 0xFF,
                    rows[2][column / 2 * planes[2].pixelStride].toInt() and 0xFF,
                )
            }
            bitmap.setPixels(line, 0, across, 0, y, across, 1)
        }
        return bitmap
    }

    /** Turns the three values of a pixel into red, green and blue, in the way the video says. */
    private class Colors(format: MediaFormat, width: Int, height: Int) {
        private val isFull = format.number(MediaFormat.KEY_COLOR_RANGE) == MediaFormat.COLOR_RANGE_FULL
        private val scale = if (isFull) 1f else 255f / 219
        private val spread = if (isFull) 1f else 255f / 224
        private val base = if (isFull) 0 else 16

        /** How much red and blue count for brightness. Those that say nothing are taken by their size, as Android does. */
        private val parts = when (format.number(MediaFormat.KEY_COLOR_STANDARD)) {
            MediaFormat.COLOR_STANDARD_BT709 -> Hd
            MediaFormat.COLOR_STANDARD_BT601_PAL, MediaFormat.COLOR_STANDARD_BT601_NTSC -> Sd
            MediaFormat.COLOR_STANDARD_BT2020 -> Wide
            else -> if (minOf(width, height) >= 720) Hd else Sd
        }
        private val red = 2 * (1 - parts.first) * spread
        private val blue = 2 * (1 - parts.second) * spread
        private val green = 1 - parts.first - parts.second

        fun of(y: Int, u: Int, v: Int): Int {
            val light = (y - base) * scale
            val r = light + (v - 128) * red
            val b = light + (u - 128) * blue
            val g = (light - parts.first * r - parts.second * b) / green
            return (0xFF shl 24) or (level(r) shl 16) or (level(g) shl 8) or level(b)
        }

        private fun level(value: Float) = value.roundToInt().coerceIn(0, 255)

        private companion object {
            val Sd = 0.299f to 0.114f
            val Hd = 0.2126f to 0.0722f
            val Wide = 0.2627f to 0.0593f
        }
    }

    override fun close() {
        codec.release()
        extractor.release()
    }

    private companion object {
        const val TIMEOUT = 10_000L
        const val MOST_IDLE = 300
        const val WORTH_GOING_ON = 3_000_000L
        const val NEARBY = 1_500_000L
    }
}

/** Null when nothing is said about [key]. Some put a frame rate in as a fraction. */
internal fun MediaFormat.number(key: String): Int? = when {
    !containsKey(key) -> null
    else -> try {
        getInteger(key)
    } catch (_: ClassCastException) {
        getFloat(key).roundToInt()
    }
}
