@file:OptIn(UnstableApi::class, ExperimentalApi::class)

package io.github.lsk0522.gyeol.video

import android.content.Context
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.metrics.LogSessionId
import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.ExperimentalApi
import androidx.media3.common.util.MediaFormatUtil
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Codec
import androidx.media3.transformer.DefaultCodec
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EncoderUtil
import io.github.lsk0522.gyeol.core.video.ExportOptions
import java.nio.ByteBuffer

/**
 * Encodes sound with Android's own encoder, which every phone has.
 *
 * An encoder begins with a little silence, which has to be left out for the sound to stay with the picture. How much
 * it is nobody says, and it is only known for this one. Players would skip what a file tells them to skip, but old ones
 * do not, so the silence is not written at all.
 */
class EncoderFactory(private val context: Context, private val others: DefaultEncoderFactory) : Codec.EncoderFactory by others {
    override fun createForAudioEncoding(format: Format, logSessionId: LogSessionId?): Codec {
        val encoder = EncoderUtil.getSupportedEncoders(MimeTypes.AUDIO_AAC).find { it.name in Delays && it.takes(format) }
        if (encoder == null || format.sampleMimeType != MimeTypes.AUDIO_AAC) return others.createForAudioEncoding(format, logSessionId)
        val wanted = format.buildUpon().setAverageBitrate(ExportOptions.SOUND_BITS).build()
        val codec = DefaultCodec(context, wanted, MediaFormatUtil.createMediaFormatFromFormat(wanted), encoder.name, false, null)
        return Punctual(codec, Delays.getValue(encoder.name))
    }

    private fun MediaCodecInfo.takes(format: Format): Boolean =
        getCapabilitiesForType(MediaFormat.MIMETYPE_AUDIO_AAC).audioCapabilities?.run {
            format.channelCount <= maxInputChannelCount && isSampleRateSupported(format.sampleRate)
        } == true

    // Kotlin hands on only what has no default.
    override fun isVideoFormatSupported(format: Format) = others.isVideoFormatSupported(format)
    override fun audioNeedsEncoding() = others.audioNeedsEncoding()
    override fun videoNeedsEncoding() = others.videoNeedsEncoding()

    private class Punctual(private val codec: DefaultCodec, private val delay: Int) : Codec by codec {
        override fun getMaxPendingFrameCount() = codec.maxPendingFrameCount
        /** The pieces that hold nothing but silence, and at most a hundredth of a second of sound. */
        private var silent = (delay + PIECE - 1) / PIECE

        override fun getOutputBuffer(): ByteBuffer? {
            while (silent > 0) {
                codec.outputBuffer ?: return null
                codec.releaseOutputBuffer(false)
                silent--
            }
            return codec.outputBuffer
        }

        override fun getOutputFormat(): Format? = codec.outputFormat?.buildUpon()?.setEncoderDelay(delay)?.build()
    }

    private companion object {
        /** The samples in each piece of AAC. */
        const val PIECE = 1024

        /** The silence in samples. Measured by VideoExportTest. */
        val Delays = mapOf("c2.android.aac.encoder" to 1600, "OMX.google.aac.encoder" to 2048)
    }
}
