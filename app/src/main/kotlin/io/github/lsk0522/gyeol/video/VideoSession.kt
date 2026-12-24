package io.github.lsk0522.gyeol.video

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.retain.RetainObserver
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import io.github.lsk0522.gyeol.core.edit.Adjustment
import io.github.lsk0522.gyeol.core.edit.Edits
import io.github.lsk0522.gyeol.core.edit.Picture
import io.github.lsk0522.gyeol.core.edit.Upright
import io.github.lsk0522.gyeol.core.edit.forVideo
import io.github.lsk0522.gyeol.core.edit.uprighted
import io.github.lsk0522.gyeol.core.edit.withoutAberration
import io.github.lsk0522.gyeol.core.video.Clip
import io.github.lsk0522.gyeol.core.video.ExportOptions
import io.github.lsk0522.gyeol.core.video.SECOND
import io.github.lsk0522.gyeol.core.video.Source
import io.github.lsk0522.gyeol.core.video.Steps
import io.github.lsk0522.gyeol.core.video.VideoEdits
import io.github.lsk0522.gyeol.edit.EditorSession
import io.github.lsk0522.gyeol.edit.EditorTools
import io.github.lsk0522.gyeol.edit.Preview
import io.github.lsk0522.gyeol.edit.PlaceWork
import io.github.lsk0522.gyeol.edit.SmallPictures
import io.github.lsk0522.gyeol.library.EditablePhoto
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * One video being edited. For everything that is changed about the picture, it is the frame at [position].
 *
 * @param start edits to begin with instead of the ones that were kept
 */
@Stable
class VideoSession(
    private val context: Context,
    override val tools: EditorTools,
    val videos: VideoTools,
    override val uri: Uri,
    val takenAt: Long?,
    start: VideoEdits?,
) : EditorSession, RetainObserver {
    private val scope: CoroutineScope = MainScope()

    /** Null while it is being opened. */
    var steps by mutableStateOf<Steps<VideoEdits>?>(null)
        private set
    val video: VideoEdits? get() = steps?.current
    var player by mutableStateOf<VideoPlayer?>(null)
        private set
    override val preview: Preview? get() = player?.preview
    override var photo by mutableStateOf<EditablePhoto?>(null)
        private set
    override var isUnreadable by mutableStateOf(false)
        private set
    override var isMeasuring by mutableStateOf(false)
        private set
    override var hasNoLines by mutableStateOf(false)
        private set
    private var measuring: Job? = null

    /** While an end of a clip is moved, the player shows its file instead of the result. */
    private var held by mutableStateOf<Long?>(null)

    /** The moment of the result that everything here is about. */
    val position: Long get() = held ?: player?.position ?: 0

    /** The clip at [position], which is the one that is changed. */
    val clip: Int by derivedStateOf { video?.at(position)?.clip ?: 0 }

    private val now by derivedStateOf { video?.editsAt(position) ?: Edits() }
    override val edits: Edits get() = now
    override val settled: Edits get() = steps?.settled?.editsAt(position) ?: Edits()
    override val canvas: Pair<Int, Int>? get() = video?.size

    /** How many files are being opened to be added, and whether one of them could not be. */
    var isAdding by mutableStateOf(false)
        private set
    var couldNotAdd by mutableStateOf(false)
        private set

    private val pictures = SmallPictures(tools.engine)

    override val isVideo get() = true
    override val places = PlaceWork(this, scope)

    init {
        scope.launch {
            context.contentResolver.keepReadable(uri)
            val first = start ?: videos.drafts.find(uri)?.edits ?: videos.files.open(uri)?.let(::VideoEdits)
            if (first == null || !stillThere(first)) {
                isUnreadable = true
                return@launch
            }
            val source = first.sources[first.clips.first().source]
            videos.files.frame(source, first.clips.first().from, STILL_EDGE)?.let {
                photo = EditablePhoto(it, source.width, source.height)
            }
            steps = Steps(first)
            player = VideoPlayer(context, tools.colorFiles::cube, videos.files, first, scope)
            if (start != null) keep()
            followStills()
        }
    }

    /** Also finds out again how the brightness of each file is stored. */
    private suspend fun stillThere(edits: VideoEdits): Boolean =
        edits.sources.withIndex().all { (i, it) ->
            edits.clips.none { clip -> clip.source == i } || videos.files.open(android.net.Uri.parse(it.uri)) != null
        }

    /** Keeps [photo] at the frame that is shown, once the video stands still. */
    private suspend fun followStills() {
        val player = player ?: return
        snapshotFlow { player.shown?.takeIf { held == null }?.let { if (player.isPlaying) it.run to null else it.run to it.time } }
            .collectLatest { shown ->
                if (shown == null) return@collectLatest
                delay(STILL_DELAY)
                val source = video?.sources?.getOrNull(shown.first.source) ?: return@collectLatest
                val still = player.preview.still(STILL_EDGE) ?: return@collectLatest
                photo = EditablePhoto(still, source.width, source.height)
            }
    }

    private fun show(next: VideoEdits, time: Long) {
        steps = steps?.change(next)
        player?.update(next, time)
    }

    private fun step(change: (Steps<VideoEdits>) -> Steps<VideoEdits>) {
        hasNoLines = false
        val before = steps ?: return
        val after = change(before)
        steps = after
        if (after != before) keep()
    }

    private fun keep(isSaved: Boolean = false, picture: Bitmap? = null) {
        val video = steps?.settled ?: return
        videos.drafts.put(VideoDraft(uri, video, System.currentTimeMillis(), takenAt, isSaved), picture)
    }

    override fun change(edits: Edits) {
        val video = video ?: return
        // A key belongs to the moment that is seen, which must not run away meanwhile.
        if (player?.isPlaying == true && video.clips[clip].keys.isNotEmpty()) player?.pause()
        show(video.with(position, edits.forVideo()), position)
    }

    override fun commit() {
        step { it.commit() }
        if (held == null) return
        // Back from the file to the result.
        val time = position
        held = null
        player?.endScrub()
        video?.let { player?.update(it, time) }
    }

    override fun apply(edits: Edits) {
        commit()
        change(edits)
        commit()
    }

    /** Changes the pieces of the video. [time] is where to go then. */
    fun apply(next: VideoEdits, time: Long = position.coerceIn(0, next.length)) {
        commit()
        change(next, time)
        commit()
    }

    /** Like [apply] while a finger still moves. */
    fun change(next: VideoEdits, time: Long = position.coerceIn(0, next.length)) = show(next, time)

    fun undo() = goTo { it.undo() }

    fun redo() = goTo { it.redo() }

    private fun goTo(change: (Steps<VideoEdits>) -> Steps<VideoEdits>) {
        commit()
        step(change)
        video?.let { player?.update(it, position.coerceIn(0, it.length)) }
    }

    /** Moves the beginning or the end of a clip, and shows the frame that is there. Ends with [commit]. */
    fun trim(clip: Int, atStart: Boolean, sourceTime: Long) {
        val video = video ?: return
        val player = player ?: return
        val before = video.clips[clip]
        val source = video.sources[before.source]
        if (held == null) {
            player.pause()
            player.update(VideoEdits(listOf(source), listOf(before.copy(source = 0, from = 0, to = source.length, speed = 100))), sourceTime)
        }
        val next = if (atStart) video.trim(clip, from = sourceTime) else video.trim(clip, to = sourceTime)
        steps = steps?.change(next)
        val frame = frameOf(source)
        val changed = next.clips[clip]
        held = if (atStart) next.starts[clip] else (next.endOf(clip) - frame).coerceAtLeast(next.starts[clip])
        player.scrub(if (atStart) changed.from else changed.to - frame)
    }

    /** Lets the clip begin or end at [position]. */
    fun trimHere(atStart: Boolean) {
        val video = video ?: return
        val moment = video.at(position)
        // What is seen now is still in it.
        val next = if (atStart) video.trim(moment.clip, from = moment.sourceTime)
        else video.trim(moment.clip, to = moment.sourceTime + frameOf(video.sources[video.clips[moment.clip].source]))
        apply(next, next.timeOf(moment))
    }

    private fun frameOf(source: Source): Long = (SECOND / if (source.frameRate > 0) source.frameRate else 30f).toLong()

    /** Ends with [commit]. The frame that is seen stays, although it moves in time. */
    fun changeSpeed(percent: Int) {
        val video = video ?: return
        val moment = video.at(position)
        val next = video.withSpeed(moment.clip, percent)
        change(next, next.timeOf(moment))
    }

    fun move(from: Int, to: Int) {
        val next = video?.move(from, to) ?: return
        apply(next, next.starts[to])
    }

    /** Puts more videos behind the ones that are there. */
    fun add(uris: List<Uri>) {
        if (uris.isEmpty() || isAdding) return
        isAdding = true
        couldNotAdd = false
        scope.launch {
            for (uri in uris) {
                context.contentResolver.keepReadable(uri)
                val source = videos.files.open(uri)
                val video = video ?: break
                if (source == null) couldNotAdd = true else apply(video.add(source), video.length)
            }
            isAdding = false
        }
    }

    override fun setUpright(mode: Upright) {
        hasNoLines = false
        val photo = photo ?: return
        measure({ it.uprighted(mode, photo.picture, photo.width, photo.height) }) { hasNoLines = true }
    }

    override fun removeAberration(isOn: Boolean) {
        if (!isOn) return apply(edits.with(Adjustment.ABERRATION, 0))
        val moment = video?.at(position) ?: return
        val source = video?.let { it.sources[it.clips[moment.clip].source] } ?: return
        measure({ edits ->
            // The colours at the edges can only be told apart in full size.
            videos.files.frame(source, moment.sourceTime, Int.MAX_VALUE)?.let { frame ->
                edits.withoutAberration(frame.width, frame.height) { left, top, width, height ->
                    val pixels = IntArray(width * height)
                    frame.getPixels(pixels, 0, width, left, top, width, height)
                    Picture(width, height, pixels)
                }
            }
        })
    }

    /** Works out new edits away from the screen's thread. What the user changes meanwhile wins. */
    private fun measure(change: suspend (Edits) -> Edits?, onNothing: () -> Unit = {}) {
        measuring?.cancel()
        player?.pause()
        isMeasuring = true
        measuring = scope.launch {
            val before = edits
            val after = withContext(Dispatchers.Default) { change(before) }
            isMeasuring = false
            if (after == null) onNothing() else if (edits == before) apply(after)
        }
    }

    override suspend fun picture(edits: Edits): Bitmap? = photo?.let { pictures.of(it, edits) }

    /** The edited frame with its longer side near [edge] pixels, or null when it cannot be made. */
    suspend fun smallResult(edge: Int): Bitmap? = photo?.let { pictures.result(it, edits, edge) ?: it.bitmap }

    suspend fun hasPlace(): Boolean =
        video?.let { videos.hasPlace(it.sources[it.clips.first().source].uri) } ?: false

    /** Goes on when the editor is left. The player gives its decoder back, because some phones have only one or two. */
    fun save(options: ExportOptions, shares: Boolean) {
        val video = video ?: return
        commit()
        player?.pause()
        scope.launch {
            val picture = smallResult(PICTURE_EDGE)
            player?.rest()
            videos.strips.rest()
            videos.saver.start(VideoJob(uri, video, options, shares), picture)
        }
    }

    /** Takes a video that cannot be opened any more off the list of unfinished ones. */
    fun forget() = videos.drafts.remove(uri)

    override fun onRetained() = Unit
    override fun onEnteredComposition() = Unit
    override fun onExitedComposition() = Unit
    override fun onUnused() = close()

    override fun onRetired() {
        commit()
        close()
    }

    private fun close() {
        scope.cancel()
        player?.close()
    }

    private companion object {
        /** Sharp enough to measure and to make small pictures from. */
        const val STILL_EDGE = 1280
        const val STILL_DELAY = 160L
        const val PICTURE_EDGE = 720
    }
}
