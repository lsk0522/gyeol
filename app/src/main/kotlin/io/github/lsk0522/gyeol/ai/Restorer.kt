package io.github.lsk0522.gyeol.ai

import android.graphics.Bitmap
import android.os.Build
import androidx.core.graphics.createBitmap
import io.github.lsk0522.gyeol.core.edit.Adjustment
import io.github.lsk0522.gyeol.core.edit.Edits
import io.github.lsk0522.gyeol.core.edit.Picture
import io.github.lsk0522.gyeol.core.edit.blurIn
import io.github.lsk0522.gyeol.core.edit.noiseIn
import io.github.lsk0522.gyeol.core.edit.restoresPhoto
import io.github.lsk0522.gyeol.library.EditablePhoto
import io.github.lsk0522.gyeol.raw.PhotoParts
import java.util.WeakHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Takes noise out of photos, makes them sharper and doubles their size, with image models that see all of a photo part
 * by part.
 *
 * That takes seconds up to minutes, so whatever is done stays: a change to how much of it is used costs next to nothing,
 * and work that was interrupted goes on where it stopped.
 */
class Restorer(private val models: Models) {
    /** @property done how many parts of [result] are finished */
    private class Work(val from: EditablePhoto, val task: Task, val result: EditablePhoto, var done: Int = 0)

    private class Kept {
        var clean: Work? = null
        var sharp: Work? = null

        /** What was made last with which amounts, for one step and for both. */
        var calmed: Pair<Int, EditablePhoto>? = null
        @Volatile
        var finished: Pair<Pair<Int, Int>, EditablePhoto>? = null
    }

    private val kept = WeakHashMap<EditablePhoto, Kept>()
    private val oneAtATime = Mutex()
    private val progressState = MutableStateFlow<Float?>(null)
    private val brokenState = MutableStateFlow(false)

    /** How much of what is being worked out is done, from 0 to 1. Null while there is nothing to do. */
    val progress: StateFlow<Float?> = progressState.asStateFlow()

    /** Whether the models turned out not to run on this phone. */
    val isBroken: StateFlow<Boolean> = brokenState.asStateFlow()

    /**
     * [photo] without noise and with sharper edges as far as [edits] want it, or itself when there is nothing to do.
     *
     * @param keeps whether it is likely to be asked for again, which takes memory for each step
     */
    suspend fun restored(
        photo: EditablePhoto, edits: Edits, keeps: Boolean = true, onProgress: (Float) -> Unit = {},
    ): EditablePhoto {
        if (!edits.restoresPhoto) return photo
        val noise = edits[Adjustment.AI_NOISE]
        val sharpness = edits[Adjustment.AI_SHARPEN]
        return oneAtATime.withLock {
            val memory = if (keeps) synchronized(kept) { kept.getOrPut(photo) { Kept() } } else Kept()
            memory.finished?.takeIf { it.first == noise to sharpness }?.let { return@withLock it.second }
            val steps = listOf(noise, sharpness).count { it > 0 }
            var step = 0
            fun tell(part: Float) {
                val all = (step + part) / steps
                progressState.value = all.takeIf { it < 1 }
                onProgress(all)
            }
            try {
                var now = photo
                if (noise > 0) {
                    now = memory.calmed?.takeIf { it.first == noise }?.second ?: run {
                        val work = memory.clean ?: start(photo, Task.CLEAN).also { memory.clean = it }
                        if (!finish(work, ::tell)) return@withLock photo
                        mixed(photo, work.result, noise, keeps).also { memory.calmed = noise to it }
                    }
                    step++
                }
                if (sharpness > 0) {
                    val work = memory.sharp?.takeIf { it.from === now } ?: start(now, Task.SHARPEN).also { memory.sharp = it }
                    if (!finish(work, ::tell)) return@withLock now
                    now = mixed(now, work.result, sharpness, keeps)
                }
                memory.finished = (noise to sharpness) to now
                now
            } finally {
                progressState.value = null
            }
        }
    }

    /** Whether [restored] has its answer ready. */
    fun knows(photo: EditablePhoto, edits: Edits): Boolean = !edits.restoresPhoto ||
        synchronized(kept) { kept[photo] }?.finished?.first == edits[Adjustment.AI_NOISE] to edits[Adjustment.AI_SHARPEN]

    /** A copy with twice the width and height, or null when the model does not run here. */
    suspend fun enlarged(photo: EditablePhoto, onProgress: (Float) -> Unit = {}): EditablePhoto? = oneAtATime.withLock {
        val work = start(photo, Task.ENLARGE)
        if (finish(work, onProgress)) work.result else null
    }

    private suspend fun start(from: EditablePhoto, task: Task): Work = withContext(Dispatchers.Default) {
        Work(from, task, from.empty(from.bitmap.width * task.scale, from.bitmap.height * task.scale))
    }

    private suspend fun mixed(photo: EditablePhoto, other: EditablePhoto, amount: Int, keeps: Boolean): EditablePhoto =
        withContext(Dispatchers.Default) {
            if (amount == 100) return@withContext other
            val result = if (keeps) photo.empty(photo.bitmap.width, photo.bitmap.height) else other
            result.also { PhotoParts.mix(photo, other, amount / 100f, it) }
        }

    /** False when the model does not run on this phone. */
    private suspend fun finish(work: Work, onProgress: (Float) -> Unit): Boolean = withContext(Dispatchers.Default) {
        val task = work.task
        val photo = work.from
        val step = task.edge - 2 * task.rim
        val across = (photo.bitmap.width + step - 1) / step
        val down = (photo.bitmap.height + step - 1) / step
        if (work.done == across * down) return@withContext true
        val strength = when (task) {
            // Models trained on noise do better with a little too much than too little.
            Task.CLEAN -> (noiseIn(photo.samples()) * 1.2f).coerceIn(2 / 255f, 0.3f)
            Task.SHARPEN -> ((blurIn(photo.samples()) ?: 1f).coerceIn(0.5f, 3f)) / 10
            Task.ENLARGE -> null
        }
        val input = numbers(task.edge * task.edge * if (strength == null) 3 else 4)
        val output = numbers(task.edge * task.edge * task.scale * task.scale * 3)
        while (work.done < across * down) {
            currentCoroutineContext().ensureActive()
            onProgress(work.done.toFloat() / (across * down))
            val left = work.done % across * step
            val top = work.done / across * step
            PhotoParts.read(photo, left - task.rim, top - task.rim, task.edge, task.edge, strength, input)
            input.rewind()
            output.rewind()
            if (models.use(task.file) { it.run(input, output) } == null) {
                brokenState.value = true
                return@withContext false
            }
            PhotoParts.write(
                photo, task.scale, output, task.edge * task.scale, task.rim * task.scale,
                left * task.scale, top * task.scale,
                minOf(step, photo.bitmap.width - left) * task.scale, minOf(step, photo.bitmap.height - top) * task.scale,
                work.result,
            )
            work.done++
        }
        onProgress(1f)
        true
    }

    /** @property rim how far the model looks around each pixel, as far as it matters */
    private enum class Task(val file: String, val edge: Int, val rim: Int, val scale: Int) {
        CLEAN("ai/noise.tflite", 512, 24, 1),
        SHARPEN("ai/sharpen.tflite", 512, 24, 1),
        ENLARGE("ai/enlarge.tflite", 256, 16, 2),
    }

    private companion object {
        const val SAMPLE = 192

        /** Some places all over the photo. */
        fun EditablePhoto.samples(): List<Picture> {
            val width = minOf(SAMPLE, bitmap.width)
            val height = minOf(SAMPLE, bitmap.height)
            return (0 until 16).map {
                val left = (bitmap.width - width) * (it % 4) / 3
                val top = (bitmap.height - height) * (it / 4) / 3
                val pixels = IntArray(width * height)
                bitmap.getPixels(pixels, 0, width, left, top, width, height)
                Picture(width, height, pixels)
            }.distinctBy { it.pixels.contentHashCode() }
        }

        /** Room for a copy in another size that knows as much. */
        fun EditablePhoto.empty(width: Int, height: Int): EditablePhoto {
            val space = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) bitmap.colorSpace else null
            val room = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && space != null) {
                createBitmap(width, height, colorSpace = space)
            } else {
                createBitmap(width, height)
            }
            room.setHasAlpha(false)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) room.gainmap = bitmap.gainmap
            return EditablePhoto(room, this.width, this.height, fine?.let { PhotoParts.fine(it, width, height) }, source ?: this)
        }
    }
}
