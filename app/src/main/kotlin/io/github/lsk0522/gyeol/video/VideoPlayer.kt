@file:OptIn(UnstableApi::class)

package io.github.lsk0522.gyeol.video

import android.content.Context
import android.util.Log
import android.view.Surface
import androidx.annotation.OptIn
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import io.github.lsk0522.gyeol.core.edit.ColorCube
import io.github.lsk0522.gyeol.core.video.Run
import io.github.lsk0522.gyeol.core.video.SECOND
import io.github.lsk0522.gyeol.core.video.VideoEdits
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Plays edited videos as they will be saved. Belongs to the main thread. */
@Stable
class VideoPlayer(
    private val context: Context,
    colorFiles: (String) -> ColorCube?,
    private val files: VideoFiles,
    start: VideoEdits,
    private val scope: CoroutineScope,
) {
    private var edits = start

    /** The moment of the result that can be seen, or that was asked for. */
    var position by mutableLongStateOf(0L)
        private set
    var isPlaying by mutableStateOf(false)
        private set

    /** Whether this phone cannot play one of the files. */
    var hasFailed by mutableStateOf(false)
        private set

    /** The frame that was shown last. */
    var shown by mutableStateOf<Frame?>(null)
        private set

    val preview = VideoPreview(context.resources, colorFiles, start, files::transferOf, ::use, ::saw)

    private val sound = SoundProcessor(PlayedSound { preview.edits })
    private val player: ExoPlayer = ExoPlayer.Builder(context, Renderers(context, sound)).build().apply {
        setSeekParameters(SeekParameters.EXACT)
        setAudioAttributes(
            AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true,
        )
        setHandleAudioBecomingNoisy(true)
        setVideoFrameMetadataListener { time, dueAt, _, _ -> preview.announce(time, dueAt) }
        addListener(Listener())
    }
    private var follows: Job? = null

    /** The place asked for until its frame arrives. */
    private var isSeeking = false
    private var isScrubbing = false
    private var isResting = false

    init {
        load(0)
    }

    private fun use(surface: Surface) = player.setVideoSurface(surface)

    private fun saw(frame: Frame) {
        // A paused video stands on a frame, and what is changed there should begin with that frame.
        if (!isPlaying && !isScrubbing && frame.time <= edits.length) position = frame.time
        isSeeking = false
        shown = frame
    }

    private fun load(time: Long) {
        val runs = edits.runs
        val (index, inside) = placeOf(time)
        preview.finder.expect(time)
        isSeeking = true
        player.setMediaItems(runs.map(::itemOf), index, inside)
        player.setPlaybackSpeed(runs[index].speed / 100f)
        player.prepare()
    }

    private fun itemOf(run: Run): MediaItem {
        val source = edits.sources[run.source]
        val part = MediaItem.ClippingConfiguration.Builder().setStartPositionUs(run.from)
        // The very end is wherever the file ends, which can be a little earlier or later than it says.
        if (run.to < source.length) part.setEndPositionUs(run.to)
        return MediaItem.Builder().setUri(source.uri).setClippingConfiguration(part.build()).build()
    }

    /** The run at [time], and how far into it in milliseconds of its file. */
    private fun placeOf(time: Long): Pair<Int, Long> {
        val inside = time.coerceIn(0, edits.length - 1)
        val index = edits.runs.indexOfLast { it.start <= inside }
        val run = edits.runs[index]
        val rate = edits.sources[run.source].frameRate.let { if (it > 0) it else 30f }
        // There is no frame after the last one to wait for.
        val last = (run.to - run.from - (1.5f * SECOND / rate).toLong()).coerceAtLeast(0)
        return index to minOf(run.sourceTime(inside) - run.from, last) / 1000
    }

    /**
     * Uses other edits. The place in the video stays, unless another one is given.
     *
     * Colours change at once. Only other pieces make the player start anew.
     */
    fun update(next: VideoEdits, time: Long = position.coerceIn(0, next.length)) {
        val before = edits
        if (next == before) {
            if (time != position) seek(time)
            return
        }
        edits = next
        preview.update(next)
        fun media(edits: VideoEdits) = edits.runs.map { Triple(edits.sources[it.source].uri, it.from, it.to) }
        if (media(before) != media(next)) {
            position = time
            load(time)
        } else {
            player.setPlaybackSpeed(next.runs[player.currentMediaItemIndex.coerceIn(next.runs.indices)].speed / 100f)
            if (time != position) seek(time)
        }
    }

    fun play() {
        if (position >= edits.length - SECOND / 10 || player.playbackState == Player.STATE_ENDED) seek(0)
        player.play()
    }

    fun pause() = player.pause()

    fun seek(time: Long) {
        position = time.coerceIn(0, edits.length)
        val (index, inside) = placeOf(position)
        preview.finder.expect(position)
        isSeeking = true
        player.seekTo(index, inside)
    }

    /** Follows a finger, for as long as it is down. */
    fun scrub(time: Long) {
        if (!isScrubbing) {
            isScrubbing = true
            player.pause()
            player.isScrubbingModeEnabled = true
        }
        seek(time)
    }

    fun endScrub() {
        if (!isScrubbing) return
        isScrubbing = false
        player.isScrubbingModeEnabled = false
        // Once more, for the exact frame and the time that belongs to it.
        seek(position)
    }

    fun setSilent(isSilent: Boolean) {
        player.volume = if (isSilent) 0f else 1f
    }

    /** Gives the decoder back until something is to be seen again. */
    fun rest() {
        player.pause()
        player.stop()
        isResting = true
    }

    /** Ends [rest]. */
    fun wake() {
        if (!isResting) return
        isResting = false
        load(position)
    }

    fun close() {
        follows?.cancel()
        player.release()
        preview.close()
    }

    private fun follow() {
        follows?.cancel()
        follows = scope.launch {
            while (isActive) {
                val run = edits.runs.getOrNull(player.currentMediaItemIndex)
                if (run != null) {
                    val inside = player.currentPosition * 1000 * 100 / run.speed
                    position = (run.start + inside).coerceIn(run.start, run.end)
                }
                delay(33)
            }
        }
    }

    private inner class Listener : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            this@VideoPlayer.isPlaying = isPlaying
            if (isPlaying) follow() else follows?.cancel()
        }

        override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) {
            val run = edits.runs.getOrNull(new.mediaItemIndex) ?: return
            player.setPlaybackSpeed(run.speed / 100f)
        }

        override fun onPlaybackStateChanged(state: Int) {
            if (state != Player.STATE_ENDED) return
            player.pause()
            if (!isScrubbing) position = edits.length
        }

        override fun onPlayerError(error: PlaybackException) {
            Log.w("Gyeol", "Could not play the video", error)
            hasFailed = true
        }
    }

    private class Renderers(context: Context, private val sound: SoundProcessor) : DefaultRenderersFactory(context) {
        init {
            // Phones with a broken decoder often have another one that works.
            setEnableDecoderFallback(true)
        }

        override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioOutputPlaybackParams: Boolean): AudioSink =
            DefaultAudioSink.Builder(context).setAudioProcessors(arrayOf(sound)).build()
    }
}
