package io.github.lsk0522.gyeol.edit

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.provider.MediaStore
import android.util.Log
import androidx.core.graphics.createBitmap
import io.github.lsk0522.gyeol.ai.Filler
import io.github.lsk0522.gyeol.core.auto.Face
import io.github.lsk0522.gyeol.core.auto.FaceMarks
import io.github.lsk0522.gyeol.core.edit.Cover
import io.github.lsk0522.gyeol.core.edit.Crop
import io.github.lsk0522.gyeol.core.edit.Edits
import io.github.lsk0522.gyeol.core.edit.MarginShape
import io.github.lsk0522.gyeol.core.edit.Margins
import io.github.lsk0522.gyeol.core.edit.Motion
import io.github.lsk0522.gyeol.core.edit.MotionKind
import io.github.lsk0522.gyeol.core.edit.Picture
import io.github.lsk0522.gyeol.core.edit.PixelBox
import io.github.lsk0522.gyeol.core.edit.SaveOptions
import io.github.lsk0522.gyeol.core.edit.fillMargins
import io.github.lsk0522.gyeol.core.edit.filledPlainly
import io.github.lsk0522.gyeol.core.edit.sameFace
import io.github.lsk0522.gyeol.core.edit.withEyesFrom
import io.github.lsk0522.gyeol.library.EditablePhoto
import io.github.lsk0522.gyeol.library.openToEdit
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Another photo of the same moment, as it looks with the edits of this one. */
class Donor(val uri: Uri, val photo: EditablePhoto, val faces: List<Face>)

/**
 * The eyes that one face gets.
 *
 * @property mine the face in the photo, and [theirs] the same one in [donor], both 0 to 1
 */
data class EyeChoice(val mine: Face, val donor: Donor, val theirs: Face)

/**
 * Makes new photos and videos out of an edited one, for everything that needs more than the pixels of the photo.
 *
 * Each result is a file of its own, because it cannot be kept as edits.
 *
 * @param render draws a photo with its edits
 * @param fill makes up what a hole hides, or null when it cannot
 */
class PhotoRemaker(
    private val context: Context, private val saver: PhotoSaver, private val preparer: Preparer,
    private val render: suspend (EditablePhoto, Edits) -> Bitmap, private val fill: suspend (Picture, BooleanArray) -> Picture?,
) {
    private val resolver = context.contentResolver

    /** The photo as edited, no larger than [edge]. Null when it cannot be opened. */
    suspend fun shown(uri: Uri, edits: Edits, edge: Int = PREVIEW): EditablePhoto? {
        val photo = resolver.openToEdit(uri, edge, canChange = edits.repairsPhotoAtAll) ?: return null
        val picture = render(photo, edits)
        photo.fine?.close()
        return EditablePhoto(picture, picture.width, picture.height)
    }

    private val Edits.repairsPhotoAtAll get() = withoutRepairs() != this

    // Margins

    /** Null when the photo is too far from that shape. */
    fun margins(shape: MarginShape, amount: Int, width: Int, height: Int): Margins? = Margins.of(shape, amount, width, height)

    /** [photo] with made up pixels around it. */
    suspend fun widened(photo: Bitmap, margins: Margins, onProgress: (Float) -> Unit): Bitmap = withContext(Dispatchers.Default) {
        val wide = emptyLike(photo, margins.widthOf(photo.width), margins.heightOf(photo.height))
        Canvas(wide).drawBitmap(photo, margins.left.toFloat(), margins.top.toFloat(), null)
        BitmapPixels(wide).fillMargins(margins, onProgress) { sheet, hole ->
            ensureActive()
            fill(sheet, hole) ?: sheet.filledPlainly(hole)
        }
        wide
    }

    suspend fun saveWidened(uri: Uri, edits: Edits, shape: MarginShape, amount: Int, onProgress: (Float) -> Unit): Uri =
        saver.save(uri, edits, Whole, LastChange("wide") { photo, tell ->
            margins(shape, amount, photo.width, photo.height)?.let { widened(photo, it, tell) } ?: photo
        }, onProgress)

    // Eyes

    /** Photos that were taken within seconds of this one, the nearest first. */
    suspend fun shotsAround(uri: Uri, takenAt: Long): List<Uri> = withContext(Dispatchers.IO) {
        val images = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val found = ArrayList<Pair<Uri, Long>>()
        try {
            resolver.query(
                images, arrayOf(MediaStore.Images.Media._ID, TAKEN), "$TAKEN BETWEEN ? AND ?",
                arrayOf("${takenAt - NEAR}", "${takenAt + NEAR}"), null,
            )?.use { while (it.moveToNext()) found += ContentUris.withAppendedId(images, it.getLong(0)) to it.getLong(1) }
        } catch (e: SecurityException) {
            Log.i("Gyeol", "Not allowed to look for other shots", e)
        }
        found.filter { it.first.lastPathSegment != uri.lastPathSegment }
            .sortedBy { kotlin.math.abs(it.second - takenAt) }.map { it.first }.take(MOST_DONORS)
    }

    suspend fun facesIn(photo: EditablePhoto): List<Face> = preparer.findings(photo).faces().filter { it.marks != null }

    /** Null when there is no face in it. */
    suspend fun donor(uri: Uri, edits: Edits): Donor? {
        val photo = shown(uri, edits.forDonors()) ?: return null
        val faces = facesIn(photo)
        return if (faces.isEmpty()) null else Donor(uri, photo, faces)
    }

    fun choiceFor(mine: Face, donor: Donor): EyeChoice? = sameFace(mine, donor.faces)?.let { EyeChoice(mine, donor, it) }

    suspend fun withEyes(photo: Bitmap, choices: Collection<EyeChoice>): Bitmap = withContext(Dispatchers.Default) {
        val copy = photo.copy(Bitmap.Config.ARGB_8888, true)
        for (choice in choices) put(copy, choice, choice.donor.photo.bitmap)
        copy
    }

    private fun put(photo: Bitmap, choice: EyeChoice, from: Bitmap) {
        val (part, face) = from.around(choice.theirs)
        val pixels = BitmapPixels(photo)
        pixels.withEyesFrom(part, choice.mine, face)?.let { (eyes, box) -> pixels.write(eyes, box.left, box.top) }
    }

    /** Only the pixels near [face], with its places as they are in those. */
    private fun Bitmap.around(face: Face): Pair<Picture, Face> {
        val wide = (face.right - face.left) * width
        val high = (face.bottom - face.top) * height
        val box = PixelBox(
            (face.left * width - wide * 0.5f).toInt(), (face.top * height - high * 0.5f).toInt(), (wide * 2).toInt(), (high * 2).toInt(),
        ).inside(width, height)
        fun x(value: Float) = (value * width - box.left) / box.width
        fun y(value: Float) = (value * height - box.top) / box.height
        fun Pair<Float, Float>.moved() = x(first) to y(second)
        val marks = face.marks?.let { FaceMarks(it.eye.moved(), it.otherEye.moved(), it.nose.moved(), it.mouth.moved()) }
        return BitmapPixels(this).read(box.left, box.top, box.width, box.height) to
            Face(x(face.left), y(face.top), x(face.right), y(face.bottom), face.confidence, marks)
    }

    suspend fun saveEyes(uri: Uri, edits: Edits, choices: Collection<EyeChoice>, onProgress: (Float) -> Unit): Uri =
        saver.save(uri, edits, Whole, LastChange("eyes") { photo, tell ->
            val result = if (photo.isMutable) photo else photo.copy(Bitmap.Config.ARGB_8888, true)
            choices.toList().forEachIndexed { index, choice ->
                // Opened again, because the ones on the screen are small.
                shown(choice.donor.uri, edits.forDonors(), Int.MAX_VALUE)?.let {
                    withContext(Dispatchers.Default) { put(result, choice, it.bitmap) }
                    it.bitmap.recycle()
                }
                tell((index + 1f) / choices.size)
            }
            result
        }, onProgress)

    /** Everything about light and colour. Where something is differs in the other photos. */
    private fun Edits.forDonors() = with(Crop()).withMasks(emptyList()).withoutRepairs()

    // Motion

    /** How near everything in [photo] is, or null when nobody can say. */
    suspend fun depth(photo: EditablePhoto): Cover? = preparer.findings(photo).depth()

    suspend fun saveMotion(uri: Uri, edits: Edits, motion: Motion, onProgress: (Float) -> Unit): Uri {
        // A little larger than the video, because it goes nearer.
        val photo = shown(uri, edits, 2560) ?: throw SaveException(SaveProblem.UNREADABLE)
        onProgress(0.1f)
        val depth = if (motion.kind == MotionKind.DEEP) depth(photo) else null
        return saver.saveVideo(uri, "motion") { file ->
            val work = currentCoroutineContext()
            writeMotion(context.resources, photo.bitmap, depth, motion, file) {
                work.ensureActive()
                onProgress(0.15f + 0.85f * it)
            }
        }
    }

    companion object {
        const val PREVIEW = 1280
        private val Whole = SaveOptions(keepLocation = true)
        private const val TAKEN = "datetaken"

        /** In thousandths of a second. */
        private const val NEAR = 10_000L
        private const val MOST_DONORS = 8
    }
}
