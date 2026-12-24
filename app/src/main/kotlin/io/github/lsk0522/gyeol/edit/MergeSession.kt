package io.github.lsk0522.gyeol.edit

import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.retain.RetainObserver
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Several photos on their way to becoming one.
 *
 * @param wanted how to begin. Null leaves it to the photos.
 */
@Stable
class MergeSession(private val merger: PhotoMerger, val photos: List<Uri>, wanted: MergePlan? = null) : RetainObserver {
    private val scope = MainScope()

    /** Null until the photos have told how they were taken. */
    var plan by mutableStateOf<MergePlan?>(null)
        private set
    var taken by mutableStateOf<PhotoMerger.Taken?>(null)
        private set

    /** What will come out. It stays while a new one is being made. */
    var picture by mutableStateOf<Bitmap?>(null)
        private set

    /** How many of the photos are in [picture]. */
    var used by mutableStateOf(0)
        private set
    var progress by mutableStateOf<Float?>(0f)
        private set
    var isSaving by mutableStateOf(false)
        private set

    /** Why there is no result: a [MergeException] or a [SaveException]. */
    var problem by mutableStateOf<Exception?>(null)
        private set
    private var work: Job? = null

    init {
        scope.launch {
            val found = merger.taken(photos)
            taken = found
            choose(wanted ?: if (found.differ && found.together == 1) MergePlan.Light() else MergePlan.Views())
        }
    }

    fun choose(plan: MergePlan) {
        this.plan = plan
        val taken = taken ?: return
        run {
            val (made, count) = merger.preview(taken, plan, ::tell)
            picture = made
            used = count
        }
    }

    /** Makes the photo as large as possible, and hands it on. */
    fun finish(onDone: (Uri) -> Unit) {
        val plan = plan ?: return
        val taken = taken ?: return
        run(saves = true) { onDone(merger.save(taken, plan, ::tell)) }
    }

    fun stop() {
        work?.cancel()
        progress = null
        isSaving = false
    }

    private fun tell(part: Float) {
        scope.launch { if (progress != null) progress = part }
    }

    private fun run(saves: Boolean = false, make: suspend () -> Unit) {
        work?.cancel()
        problem = null
        progress = 0f
        isSaving = saves
        work = scope.launch {
            try {
                make()
            } catch (e: MergeException) {
                Log.w("Gyeol", "Could not merge", e)
                problem = e
            } catch (e: SaveException) {
                Log.w("Gyeol", "Could not save the merged photo", e)
                problem = e
            } catch (e: OutOfMemoryError) {
                problem = SaveException(SaveProblem.TOO_LARGE, e)
            }
            progress = null
            isSaving = false
        }
    }

    override fun onRetained() = Unit
    override fun onEnteredComposition() = Unit
    override fun onExitedComposition() = Unit
    override fun onRetired() = scope.cancel()
    override fun onUnused() = scope.cancel()
}
