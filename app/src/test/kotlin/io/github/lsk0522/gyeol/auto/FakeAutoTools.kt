package io.github.lsk0522.gyeol.auto

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.net.Uri
import io.github.lsk0522.gyeol.GyeolApp
import io.github.lsk0522.gyeol.ai.FakeFinder
import io.github.lsk0522.gyeol.core.auto.Guess
import io.github.lsk0522.gyeol.core.auto.Subject
import io.github.lsk0522.gyeol.core.edit.Adjustment
import io.github.lsk0522.gyeol.core.edit.Edits
import io.github.lsk0522.gyeol.edit.EditorTools
import io.github.lsk0522.gyeol.edit.MergePlan
import io.github.lsk0522.gyeol.edit.PhotoMerger
import io.github.lsk0522.gyeol.edit.PhotoRemaker
import io.github.lsk0522.gyeol.edit.PhotoSaver
import io.github.lsk0522.gyeol.edit.Preparer
import io.github.lsk0522.gyeol.library.EditablePhoto
import io.github.lsk0522.gyeol.library.loadPhoto
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.pow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation

/**
 * Neither the image models nor the graphics chip work in tests on a computer, so these stand in for them.
 *
 * The third photo of a batch is never finished, which leaves time to look at the screen.
 */
fun fakeAutoTools(app: GyeolApp): AutoTools {
    val looked = AtomicInteger()
    val eyes = Eyes { Seen(Guess(Subject.entries[(looked.getAndIncrement() + 1) % Subject.entries.size], 0.9f), emptyList()) }
    val saved = AtomicInteger()
    val saver = BatchSaver(
        CoroutineScope(SupervisorJob() + Dispatchers.Default),
        save = { _, _, onProgress ->
            if (saved.incrementAndGet() == 3) {
                onProgress(0.5f)
                awaitCancellation()
            }
        },
        onStart = {},
    )
    return AutoTools(
        with(app.editorTools) {
            val preparer = Preparer(FakeFinder, null)
            EditorTools(
                resolver, resources, drafts, engine, this.saver, histories, presets, colorFiles, preparer, lenses, FakeMerger(app, this.saver),
                PhotoRemaker(app, this.saver, preparer, { photo, edits -> draw(photo, edits) }) { _, _ -> null },
            )
        },
        PhotoReader(app.contentResolver, eyes), saver,
        render = { photo, edits -> draw(photo, edits) },
        save = { job, _, _ -> job.uri },
        delete = {},
    )
}

/** Shows the first photo as if it were all of them. */
private class FakeMerger(private val app: GyeolApp, saver: PhotoSaver) : PhotoMerger(app, saver) {
    override suspend fun taken(photos: List<Uri>) = Taken(photos, emptyMap(), differ = true, together = 1)

    override suspend fun preview(taken: Taken, plan: MergePlan, onProgress: (Float) -> Unit) =
        checkNotNull(app.contentResolver.loadPhoto(taken.order.first(), 800)) to taken.order.size
}

/** Roughly what the graphics chip would make of light and colour. */
private fun draw(photo: EditablePhoto, edits: Edits): Bitmap {
    val result = Bitmap.createBitmap(photo.bitmap.width, photo.bitmap.height, Bitmap.Config.ARGB_8888)
    val light = 2f.pow(edits[Adjustment.EXPOSURE] / 200f) * (1 + edits.amount(Adjustment.CONTRAST) * 0.4f)
    val matrix = ColorMatrix().apply {
        setSaturation(1 + edits.amount(Adjustment.VIBRANCE) + edits.amount(Adjustment.SATURATION))
        postConcat(ColorMatrix().apply { setScale(light, light, light, 1f) })
    }
    Canvas(result).drawBitmap(photo.bitmap, 0f, 0f, Paint().apply { colorFilter = ColorMatrixColorFilter(matrix) })
    return result
}
