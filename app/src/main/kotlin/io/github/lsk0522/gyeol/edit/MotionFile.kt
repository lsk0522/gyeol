package io.github.lsk0522.gyeol.edit

import android.content.res.Resources
import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import io.github.lsk0522.gyeol.core.edit.Cover
import io.github.lsk0522.gyeol.core.edit.Motion
import java.io.File
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException

private const val VIDEO = MediaFormat.MIMETYPE_VIDEO_AVC

/** How long the encoder may think about one picture before something is wrong. */
private const val PATIENCE = 15_000L

/**
 * Writes the video of [motion] over [photo].
 *
 * Stays on its thread all the time, because the graphics chip wants that.
 *
 * @param onProgress gets the finished part. It may throw to stop.
 * @throws IOException when this phone cannot make such a video
 */
fun writeMotion(resources: Resources, photo: Bitmap, depth: Cover?, motion: Motion, file: File, onProgress: (Float) -> Unit) {
    val encoder = MediaCodec.createEncoderByType(VIDEO)
    try {
        val able = encoder.codecInfo.getCapabilitiesForType(VIDEO).videoCapabilities ?: throw IOException("Not an encoder for videos")
        val (width, height) = listOf(1920, 1280, 960, 640, 320).map { Motion.sizeFor(photo.width, photo.height, it) }
            .firstOrNull { (width, height) -> able.areSizeAndRateSupported(width, height, Motion.FRAMES.toDouble()) }
            ?: throw IOException("No size for ${photo.width} x ${photo.height}")
        val format = MediaFormat.createVideoFormat(VIDEO, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            // Enough for fine detail that moves all the time.
            setInteger(MediaFormat.KEY_BIT_RATE, able.bitrateRange.clamp((width * height * Motion.FRAMES * 0.2f).toInt()))
            setInteger(MediaFormat.KEY_FRAME_RATE, Motion.FRAMES)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        val surface = encoder.createInputSurface()
        try {
            GlContext(records = true).use { context ->
                val window = context.windowFor(surface)
                context.use(window)
                encoder.start()
                val drawer = MotionDrawer(resources, photo, depth)
                Written(encoder, MediaMuxer(file.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)).use { written ->
                    for (frame in 0 until motion.frames) {
                        drawer.draw(motion.at(frame / (motion.frames - 1f)), width, height)
                        context.time(window, frame * 1_000_000_000L / Motion.FRAMES)
                        if (!context.present(window)) throw IOException("The encoder takes no more pictures")
                        written.take(isLast = false)
                        onProgress((frame + 1f) / motion.frames)
                    }
                    encoder.signalEndOfInputStream()
                    written.take(isLast = true)
                }
                context.release(window)
                encoder.stop()
            }
        } finally {
            surface.release()
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: IllegalStateException) {
        // What encoders throw for everything, MediaCodec.CodecException too.
        throw IOException("The encoder gave up", e)
    } finally {
        encoder.release()
    }
}

/** Puts what the encoder made into the file. */
private class Written(private val encoder: MediaCodec, private val muxer: MediaMuxer) : AutoCloseable {
    private val info = MediaCodec.BufferInfo()
    private var track = -1

    /** Takes what is ready, or everything that is still to come. */
    fun take(isLast: Boolean) {
        val until = System.currentTimeMillis() + PATIENCE
        while (true) {
            val place = encoder.dequeueOutputBuffer(info, if (isLast) 10_000 else 0)
            when {
                place == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!isLast) return
                    if (System.currentTimeMillis() > until) throw IOException("The encoder does not finish")
                }
                place == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    track = muxer.addTrack(encoder.outputFormat)
                    muxer.start()
                }
                place >= 0 -> {
                    val data = encoder.getOutputBuffer(place)
                    val isSettings = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                    if (data != null && info.size > 0 && !isSettings) {
                        data.position(info.offset).limit(info.offset + info.size)
                        muxer.writeSampleData(track, data, info)
                    }
                    encoder.releaseOutputBuffer(place, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                        muxer.stop()
                        return
                    }
                }
            }
        }
    }

    override fun close() = muxer.release()
}
