package io.github.lsk0522.gyeol.auto

import android.net.Uri
import android.util.Log
import io.github.lsk0522.gyeol.core.edit.Edits
import io.github.lsk0522.gyeol.core.edit.SaveOptions
import io.github.lsk0522.gyeol.edit.GlException
import io.github.lsk0522.gyeol.edit.SaveException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class SaveJob(val uri: Uri, val edits: Edits)

/**
 * How far saving many photos has come.
 *
 * @property waiting the photo being saved, then those after it
 * @property part how much of the first one is done, from 0 to 1
 * @property wasStopped whether the user ended it early
 */
data class BatchProgress(
    val waiting: List<SaveJob>,
    val saved: Int = 0,
    val failed: Int = 0,
    val part: Float = 0f,
    val wasStopped: Boolean = false,
) {
    val done: Int get() = saved + failed
    val total: Int get() = done + waiting.size
    val isFinished: Boolean get() = waiting.isEmpty() || wasStopped

    /** Of all photos together. */
    val whole: Float get() = if (total == 0) 1f else (done + part) / total
}

/**
 * Saves many photos one after another. It belongs to the app and not to a screen, so it goes on when the user leaves.
 *
 * @param save writes one photo
 * @param onStart keeps the app awake until [progress] is finished
 */
class BatchSaver(
    private val scope: CoroutineScope,
    private val save: suspend (SaveJob, SaveOptions, onProgress: (Float) -> Unit) -> Unit,
    private val onStart: () -> Unit,
) {
    private val state = MutableStateFlow<BatchProgress?>(null)

    /** Null when nothing was started, or it has been put away. */
    val progress: StateFlow<BatchProgress?> = state.asStateFlow()

    private val shown = MutableStateFlow(false)

    /** Whether the user wants to watch. */
    val isShown: StateFlow<Boolean> = shown.asStateFlow()

    private val work = SupervisorJob(scope.coroutineContext.job)
    private val oneAtATime = Mutex()

    /** Photos chosen while others are still being saved come after those. */
    fun start(jobs: List<SaveJob>, options: SaveOptions) {
        if (jobs.isEmpty()) return
        shown.value = true
        state.update { now ->
            if (now == null || now.isFinished) BatchProgress(jobs) else now.copy(waiting = now.waiting + jobs)
        }
        scope.launch(work) { oneAtATime.withLock { saveAll(options) } }
        onStart()
    }

    private suspend fun saveAll(options: SaveOptions) {
        while (true) {
            val job = state.value?.takeIf { !it.isFinished }?.waiting?.first() ?: break
            val worked = try {
                save(job, options) { part -> state.update { it?.copy(part = part) } }
                true
            } catch (e: SaveException) {
                Log.w("Gyeol", "Could not save ${job.uri}", e)
                false
            } catch (e: GlException) {
                Log.w("Gyeol", "Could not draw ${job.uri}", e)
                false
            }
            // Once stopped, the list is no longer this one's to change.
            currentCoroutineContext().ensureActive()
            state.update {
                it?.copy(
                    waiting = it.waiting.drop(1), part = 0f,
                    saved = it.saved + if (worked) 1 else 0, failed = it.failed + if (worked) 0 else 1,
                )
            }
        }
    }

    /** Keeps what has been saved so far and leaves the rest. */
    fun stop() {
        work.cancelChildren()
        state.update { if (it == null || it.isFinished) it else it.copy(wasStopped = true, part = 0f) }
    }

    fun show() {
        if (state.value != null) shown.value = true
    }

    /** Leaves the screen. What is finished has then been seen. */
    fun hide() {
        shown.value = false
        state.update { if (it?.isFinished == true) null else it }
    }
}
