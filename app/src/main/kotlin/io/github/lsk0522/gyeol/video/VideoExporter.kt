@file:OptIn(UnstableApi::class, ExperimentalApi::class)

package io.github.lsk0522.gyeol.video

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.SpeedParameters
import androidx.media3.common.audio.SpeedProvider
import androidx.media3.common.util.ExperimentalApi
import androidx.media3.common.util.UnstableApi
import androidx.media3.container.Mp4LocationData
import androidx.media3.container.Mp4TimestampData
import androidx.media3.transformer.AudioEncoderSettings
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.InAppMp4Muxer
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import io.github.lsk0522.gyeol.core.edit.ColorCube
import io.github.lsk0522.gyeol.core.video.ExportOptions
import io.github.lsk0522.gyeol.core.video.Run
import io.github.lsk0522.gyeol.core.video.VideoEdits
import io.github.lsk0522.gyeol.edit.isAllowed
import java.io.File
import java.text.ParseException
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.ceil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/** Why a video could not be saved. */
enum class VideoProblem {
    /** One of the files is damaged, deleted, or no longer allowed. */
    UNREADABLE,

    /** This phone cannot read or make such a video. A smaller size can still work. */
    NOT_SUPPORTED,

    /** Mostly a full phone. */
    NOT_WRITTEN,
}

class VideoException(val problem: VideoProblem, cause: Throwable? = null) : Exception(problem.name, cause)

/** Writes edited videos to new files. The originals are only ever read. */
class VideoExporter(
    private val context: Context, private val colorFiles: (String) -> ColorCube?, private val files: VideoFiles,
) {
    /**
     * Writes the whole video to [target] and returns its size in pixels, which is smaller than asked for when this
     * phone cannot do more. Canceling stops at once, and leaves a part of the file behind.
     *
     * @throws VideoException when it did not work
     */
    suspend fun write(
        edits: VideoEdits, options: ExportOptions, target: File, onProgress: (Float) -> Unit,
    ): Pair<Int, Int> {
        // Looking at each file says how its brightness is stored, and whether it is still there.
        edits.runs.map { edits.sources[it.source] }.distinct().forEach {
            files.open(it.uri.toUri()) ?: throw VideoException(VideoProblem.UNREADABLE)
        }
        val origin = withContext(Dispatchers.IO) { originOf(edits.sources[edits.clips.first().source].uri, options.keepLocation) }
        // The library belongs to one thread, and does the work itself on others.
        val result = withContext(Dispatchers.Main) {
            val transformer = transformer(edits, options, origin)
            coroutineScope {
                val watch = launch {
                    val holder = ProgressHolder()
                    while (isActive) {
                        if (transformer.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) onProgress(holder.progress / 100f)
                        delay(200)
                    }
                }
                try {
                    transformer.run(compositionOf(edits, options), target)
                } finally {
                    watch.cancel()
                }
            }
        }
        return result.width to result.height
    }

    private suspend fun Transformer.run(composition: Composition, target: File): ExportResult =
        suspendCancellableCoroutine { waiting ->
            addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) = waiting.resume(exportResult)

                override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) =
                    waiting.resumeWithException(VideoException(problemOf(exportException), exportException))
            })
            start(composition, target.path)
            waiting.invokeOnCancellation {
                // Usually called on the thread that everything else happens on.
                if (applicationLooper.isCurrentThread) cancel() else android.os.Handler(applicationLooper).post(::cancel)
            }
        }

    private fun problemOf(error: ExportException): VideoProblem = when (error.errorCode) {
        in ExportException.ERROR_CODE_IO_UNSPECIFIED..<ExportException.ERROR_CODE_DECODER_INIT_FAILED -> VideoProblem.UNREADABLE
        // The phone was too slow, which has nothing to do with its storage.
        ExportException.ERROR_CODE_MUXING_TIMEOUT -> VideoProblem.NOT_SUPPORTED
        in ExportException.ERROR_CODE_MUXING_FAILED..ExportException.ERROR_CODE_MUXING_APPEND -> VideoProblem.NOT_WRITTEN
        else -> VideoProblem.NOT_SUPPORTED
    }

    private fun transformer(edits: VideoEdits, options: ExportOptions, origin: Origin): Transformer {
        val (width, height) = edits.size
        val rate = edits.sources[edits.clips.first().source].frameRate
        val encoders = DefaultEncoderFactory.Builder(context)
            .setRequestedVideoEncoderSettings(
                VideoEncoderSettings.Builder().setBitrate(options.bitsPerSecond(width, height, rate)).build(),
            )
            .setRequestedAudioEncoderSettings(AudioEncoderSettings.Builder().setBitrate(ExportOptions.SOUND_BITS).build())
            .setEnableFallback(true)
            .build()
        val muxer = InAppMp4Muxer.Factory { entries ->
            origin.takenAt?.let { millis ->
                entries.removeAll { it is Mp4TimestampData }
                val time = Mp4TimestampData.unixTimeToMp4TimeSeconds(millis)
                entries += Mp4TimestampData(time, time)
            }
            entries.removeAll { it is Mp4LocationData }
            origin.place?.let { (latitude, longitude) -> entries += Mp4LocationData(latitude, longitude) }
        }
        return Transformer.Builder(context)
            .setVideoMimeType(options.format.mimeType)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .setEncoderFactory(EncoderFactory(context, encoders))
            .setMuxerFactory(muxer)
            .setMaxDelayBetweenMuxerSamplesMs(PATIENCE)
            .build()
    }

    private fun compositionOf(edits: VideoEdits, options: ExportOptions): Composition {
        val (width, height) = edits.size
        val size = options.savedSize(width, height)
        val hasSound = edits.sources.filterIndexed { i, _ -> edits.clips.any { it.source == i } }.any { it.hasSound }
        val tracks = if (hasSound) setOf(C.TRACK_TYPE_VIDEO, C.TRACK_TYPE_AUDIO) else setOf(C.TRACK_TYPE_VIDEO)
        val sequence = EditedMediaItemSequence.Builder(tracks)
        edits.runs.forEach { sequence.addItem(itemOf(it, edits, options, size, hasSound)) }
        return Composition.Builder(sequence.build())
            .apply {
                // Turned into ordinary colours by the same shader that the editor shows them with.
                if (edits.sources.any { it.isHdr }) setHdrMode(Composition.HDR_MODE_EXPERIMENTAL_FORCE_INTERPRET_HDR_AS_SDR)
            }
            .build()
    }

    private fun itemOf(run: Run, edits: VideoEdits, options: ExportOptions, size: Pair<Int, Int>, hasSound: Boolean): EditedMediaItem {
        val source = edits.sources[run.source]
        val part = MediaItem.ClippingConfiguration.Builder().setStartPositionUs(run.from)
        if (run.to < source.length) part.setEndPositionUs(run.to)
        val media = MediaItem.Builder().setUri(source.uri).setClippingConfiguration(part.build()).build()
        val frames = FrameEffect(context.resources, colorFiles, edits, run, size, files.transferOf(source.uri))
        val sound = if (hasSound) listOf(SoundProcessor(SavedSound(edits, run))) else emptyList()
        val item = EditedMediaItem.Builder(media)
            .setRemoveAudio(!hasSound)
            .setEffects(Effects(sound, listOf(frames)))
        if (run.speed != 100) item.setSpeed(SpeedParameters(SteadySpeed(run.speed / 100f), /* shouldMaintainPitch= */ true))
        val rate = options.savedRate(source.frameRate)
        // Fast pieces have more frames than anyone can see.
        if (run.speed > 100 || rate < source.frameRate - 0.5f) item.setFrameRate(ceil(rate - 0.01f).toInt())
        return item.build()
    }

    private class SteadySpeed(private val speed: Float) : SpeedProvider {
        override fun getSpeed(timeUs: Long) = speed
        override fun getNextSpeedChangeTimeUs(timeUs: Long) = C.TIME_UNSET
    }

    /** When and where a video was taken. */
    private class Origin(val takenAt: Long?, val place: Pair<Float, Float>?)

    private fun originOf(uri: String, withPlace: Boolean): Origin {
        val about = MediaMetadataRetriever()
        return try {
            about.setDataSource(context, if (withPlace) withPlace(uri.toUri()) else uri.toUri())
            val place = about.extractMetadata(MediaMetadataRetriever.METADATA_KEY_LOCATION)?.takeIf { withPlace }
            Origin(about.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DATE)?.let(::millisOf), place?.let(::placeOf))
        } catch (e: RuntimeException) {
            Log.i("Gyeol", "Nothing more to learn from $uri", e)
            Origin(null, null)
        } finally {
            about.release()
        }
    }

    /** Since Android 10 the place is left out unless asked for. */
    private fun withPlace(uri: Uri): Uri =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && uri.authority == MediaStore.AUTHORITY &&
            "picker" !in uri.path.orEmpty() && context.isAllowed(android.Manifest.permission.ACCESS_MEDIA_LOCATION)
        ) MediaStore.setRequireOriginal(uri) else uri

    /** Whether the place where a video was taken can be read from it. */
    suspend fun hasPlace(uri: String): Boolean = withContext(Dispatchers.IO) { originOf(uri, withPlace = true).place != null }

    internal companion object {
        /** How many milliseconds one step may take. The library gives up after ten seconds, too soon for a slow phone and a large video. */
        const val PATIENCE = 120_000L

        /** Such as "20261224T093000.000Z". Files that know nothing say the year 1904. */
        fun millisOf(date: String): Long? = try {
            SimpleDateFormat("yyyyMMdd'T'HHmmss", Locale.ROOT).apply { timeZone = TimeZone.getTimeZone("UTC") }
                .parse(date)?.time?.takeIf { it > 0 }
        } catch (_: ParseException) {
            null
        }

        /** Such as "+37.5665+126.9780/". */
        fun placeOf(text: String): Pair<Float, Float>? {
            val (latitude, longitude) = Regex("^([+-]\\d+(?:\\.\\d+)?)([+-]\\d+(?:\\.\\d+)?)").find(text)?.destructured ?: return null
            return latitude.toFloat() to longitude.toFloat()
        }
    }
}
