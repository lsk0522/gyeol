package io.github.lsk0522.gyeol.video

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import io.github.lsk0522.gyeol.core.video.ExportOptions
import io.github.lsk0522.gyeol.core.video.VideoEdits
import io.github.lsk0522.gyeol.edit.nameOf
import io.github.lsk0522.gyeol.library.Album
import java.io.File
import java.io.IOException
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * A video to save.
 *
 * @property draft the file under which the edits are kept, which are then marked as finished
 * @property shares whether the result is for another app instead of the gallery
 */
data class VideoJob(val draft: Uri, val edits: VideoEdits, val options: ExportOptions, val shares: Boolean = false)

sealed interface VideoSaving {
    val job: VideoJob

    /** @property secondsLeft null while nobody can say */
    data class Working(override val job: VideoJob, val progress: Float = 0f, val secondsLeft: Int? = null) : VideoSaving

    /** @property smaller the size of the result, if this phone could not make it as large as asked for */
    data class Done(override val job: VideoJob, val uri: Uri, val smaller: Pair<Int, Int>? = null) : VideoSaving

    /** @property problem null when the user ended it */
    data class Ended(override val job: VideoJob, val problem: VideoProblem?) : VideoSaving
}

/**
 * Saves one video at a time. It belongs to the app and not to a screen, so it goes on when the user leaves.
 *
 * @param write makes the file and returns its size in pixels
 * @param onStart keeps the app awake for as long as [now] is working
 * @param onSaved told when a video has reached the gallery
 */
class VideoSaver(
    private val context: Context,
    private val scope: CoroutineScope,
    private val write: suspend (VideoEdits, ExportOptions, File, (Float) -> Unit) -> Pair<Int, Int>,
    private val onStart: () -> Unit,
    private val onSaved: suspend (VideoJob) -> Unit,
) {
    private val album = Album(context)
    private val state = MutableStateFlow<VideoSaving?>(null)

    /** Null when nothing was started, or it has been put away. */
    val now: StateFlow<VideoSaving?> = state.asStateFlow()

    private val shown = MutableStateFlow(false)

    /** Whether the user wants to watch. */
    val isShown: StateFlow<Boolean> = shown.asStateFlow()

    /** What is being saved, to look at. */
    var picture: Bitmap? = null
        private set
    private var work: Job? = null

    /** While another video is being saved, that one is shown instead. */
    fun start(job: VideoJob, picture: Bitmap?) {
        shown.value = true
        if (state.value is VideoSaving.Working) return
        this.picture = picture
        state.value = VideoSaving.Working(job)
        work = scope.launch { state.value = save(job) }
        onStart()
    }

    private suspend fun save(job: VideoJob): VideoSaving {
        val directory = File(context.cacheDir, if (job.shares) SHARED else SAVING)
        return try {
            val name = withContext(Dispatchers.IO) {
                // Whatever an earlier try or share left behind is large, and has been read by now.
                directory.deleteRecursively()
                directory.mkdirs()
                context.contentResolver.nameOf(job.edits.sources[job.edits.clips.first().source].uri.toUri())
            }?.substringBeforeLast('.')?.replace(Regex("[^\\w가-힣 .()-]"), "_").orEmpty().ifBlank { "video" } + "_Gyeol"
            val file = File(directory, "$name.mp4")
            val options = if (job.shares) job.options.copy(keepLocation = false) else job.options
            val began = System.nanoTime()
            val size = write(job.edits, options, file) { part -> state.update { it.at(job, part * WRITTEN, began) } }
            val uri = withContext(Dispatchers.IO) {
                if (job.shares) FileProvider.getUriForFile(context, "${context.packageName}.files", file)
                else album.addVideo(file, name)
            }
            onSaved(job)
            val (width, height) = job.edits.size
            VideoSaving.Done(job, uri, size.takeIf { maxOf(it.first, it.second) < maxOf(wanted(options, width, height)) })
        } catch (e: VideoException) {
            Log.w("Gyeol", "Could not save the video", e)
            VideoSaving.Ended(job, e.problem)
        } catch (e: IOException) {
            Log.w("Gyeol", "Could not write the video", e)
            VideoSaving.Ended(job, VideoProblem.NOT_WRITTEN)
        } finally {
            if (!job.shares) directory.deleteRecursively()
        }
    }

    private fun wanted(options: ExportOptions, width: Int, height: Int) = options.savedSize(width, height)

    private fun maxOf(size: Pair<Int, Int>) = maxOf(size.first, size.second)

    private fun VideoSaving?.at(job: VideoJob, part: Float, began: Long): VideoSaving? {
        if (this !is VideoSaving.Working || this.job !== job) return this
        val seconds = (System.nanoTime() - began) / 1e9f
        // The first moments say nothing about the rest.
        val left = if (part < 0.03f || seconds < 3) null else (seconds / part * (1 - part)).roundToInt()
        return copy(progress = part, secondsLeft = left)
    }

    /** Ends it early and leaves nothing behind. */
    fun stop() {
        work?.cancel()
        state.update { if (it is VideoSaving.Working) VideoSaving.Ended(it.job, null) else it }
    }

    fun show() {
        if (state.value != null) shown.value = true
    }

    /** Leaves the screen. What is finished has then been seen. */
    fun hide() {
        shown.value = false
        state.update { if (it is VideoSaving.Working) it else null }
    }

    private companion object {
        const val SAVING = "saving-video"
        const val SHARED = "shared"

        /** The rest is putting the file into the gallery. */
        const val WRITTEN = 0.97f
    }
}
