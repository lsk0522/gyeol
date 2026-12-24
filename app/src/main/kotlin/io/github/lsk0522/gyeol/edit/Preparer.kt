package io.github.lsk0522.gyeol.edit

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Gainmap
import android.os.Build
import android.util.LruCache
import androidx.annotation.RequiresApi
import androidx.core.graphics.scale
import io.github.lsk0522.gyeol.ai.Filler
import io.github.lsk0522.gyeol.ai.Finder
import io.github.lsk0522.gyeol.ai.Findings
import io.github.lsk0522.gyeol.ai.Restorer
import io.github.lsk0522.gyeol.core.edit.Adjustment
import io.github.lsk0522.gyeol.core.edit.BodyPart
import io.github.lsk0522.gyeol.core.edit.Cover
import io.github.lsk0522.gyeol.core.edit.DUST_EDGE
import io.github.lsk0522.gyeol.core.edit.Edits
import io.github.lsk0522.gyeol.core.edit.Hole
import io.github.lsk0522.gyeol.core.edit.LensBlur
import io.github.lsk0522.gyeol.core.edit.Mask
import io.github.lsk0522.gyeol.core.edit.MaskMaker
import io.github.lsk0522.gyeol.core.edit.MaskMap
import io.github.lsk0522.gyeol.core.edit.Picture
import io.github.lsk0522.gyeol.core.edit.Pixels
import io.github.lsk0522.gyeol.core.edit.Point
import io.github.lsk0522.gyeol.core.edit.Repair
import io.github.lsk0522.gyeol.core.edit.Shape
import io.github.lsk0522.gyeol.core.edit.Stroke
import io.github.lsk0522.gyeol.core.edit.Thing
import io.github.lsk0522.gyeol.core.edit.around
import io.github.lsk0522.gyeol.core.edit.blemishes
import io.github.lsk0522.gyeol.core.edit.blursLens
import io.github.lsk0522.gyeol.core.edit.calmRedEye
import io.github.lsk0522.gyeol.core.edit.dust
import io.github.lsk0522.gyeol.core.edit.edgeLines
import io.github.lsk0522.gyeol.core.edit.even
import io.github.lsk0522.gyeol.core.edit.fill
import io.github.lsk0522.gyeol.core.edit.filledPlainly
import io.github.lsk0522.gyeol.core.edit.hole
import io.github.lsk0522.gyeol.core.edit.patch
import io.github.lsk0522.gyeol.core.edit.placeToCover
import io.github.lsk0522.gyeol.core.edit.redEyeAt
import io.github.lsk0522.gyeol.core.edit.redEyes
import io.github.lsk0522.gyeol.core.edit.repairWork
import io.github.lsk0522.gyeol.core.edit.repairsPhoto
import io.github.lsk0522.gyeol.core.edit.repairsPlaces
import io.github.lsk0522.gyeol.core.edit.skinEvening
import io.github.lsk0522.gyeol.core.edit.strangeIn
import io.github.lsk0522.gyeol.library.EditablePhoto
import java.util.WeakHashMap
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Works out what the renderer cannot: repaired pixels, which places masks mean, and how near everything is.
 *
 * The screen and saved files both use it, so they match.
 */
class Preparer(private val finder: Finder?, private val filler: Filler?, val restorer: Restorer? = null) {
    /** What was found in each photo, for as long as the photo is used. */
    private val found = WeakHashMap<EditablePhoto, Findings>()

    /** Filled holes. Making them up takes longest, and undoing something must not do it all again. */
    private val fillings = WeakHashMap<EditablePhoto, Fillings>()

    /** The last repaired copy of each photo, for the screen and the little pictures next to it. */
    private val copies = WeakHashMap<EditablePhoto, Pair<Edits, EditablePhoto>>()
    private val copying = Mutex()

    private class Filling(val hole: Hole, val picture: Picture)

    /** As many as fit into a small part of the memory. */
    private class Fillings : LruCache<List<Repair>, Filling>((Runtime.getRuntime().maxMemory() / MEMORY_PART).toInt()) {
        override fun sizeOf(key: List<Repair>, value: Filling) = value.picture.pixels.size * BYTES_EACH
    }

    fun findings(photo: EditablePhoto): Findings = synchronized(found) {
        // A smaller copy shows the same things, and larger pictures are better to find them in.
        val from = photo.source ?: photo
        found.getOrPut(from) { Findings(from.picture, finder) }
    }

    /**
     * [photo] with its repairs, or itself when there are none.
     *
     * @param mayChange whether the pixels of [photo] itself may be painted over, which saves the memory for a second one
     * @param onProgress gets the finished part of what takes long, from 0 to 1
     */
    suspend fun repaired(
        photo: EditablePhoto, edits: Edits, mayChange: Boolean = false, onProgress: (Float) -> Unit = {},
    ): EditablePhoto {
        if (!edits.repairsPhoto) return photo
        val restored = restorer?.restored(photo, edits, keeps = !mayChange, onProgress) ?: photo
        return if (edits.repairsPlaces) painted(restored, edits, mayChange) else restored
    }

    /** Twice as large if [edits] want that, and the phone can do it. */
    suspend fun enlarged(photo: EditablePhoto, edits: Edits, onProgress: (Float) -> Unit = {}): EditablePhoto =
        if (edits[Adjustment.ENLARGE] == 0) photo else restorer?.enlarged(photo, onProgress) ?: photo

    private suspend fun painted(photo: EditablePhoto, edits: Edits, mayChange: Boolean): EditablePhoto {
        if (mayChange) return repair(photo, edits, isCopy = false)
        val work = edits.repairWork
        return copying.withLock {
            copies[photo]?.takeIf { it.first == work }?.second
                ?: repair(photo, edits, isCopy = true).also { copies[photo] = work to it }
        }
    }

    private suspend fun repair(photo: EditablePhoto, edits: Edits, isCopy: Boolean): EditablePhoto =
        withContext(Dispatchers.Default) {
            val findings = findings(photo)
            val original = photo.bitmap
            val bitmap = if (!isCopy && original.isMutable) original else original.copy(Bitmap.Config.ARGB_8888, true)
            val pixels = BitmapPixels(bitmap)
            val holes = ArrayList<Hole>()
            edits.repairs.forEachIndexed { place, repair ->
                currentCoroutineContext().ensureActive()
                when (repair) {
                    is Repair.Patch -> pixels.patch(repair)
                    is Repair.RedEye ->
                        pixels.calmRedEye(repair, edits.amount(Adjustment.RED_EYE_SIZE), edits.amount(Adjustment.RED_EYE_DARK))
                    is Repair.Erase -> filling(photo, edits.repairs.take(place + 1), repair, pixels, findings)?.let {
                        pixels.fill(it.hole, it.picture)
                        holes += it.hole
                    }
                }
            }
            for (stroke in dustIn(pixels, edits)) {
                val way = photo.picture.placeToCover(stroke)
                pixels.patch(Repair.Patch(stroke, way.first, way.second))
            }
            repairSkin(pixels, findings, edits, photo)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                bitmap.gainmap = original.gainmap?.let { if (holes.isEmpty()) it else it.without(holes, bitmap.width, bitmap.height) }
            }
            EditablePhoto(bitmap, photo.width, photo.height, photo.fine?.with(bitmap, isCopy), photo.source ?: photo)
        }

    private suspend fun filling(
        photo: EditablePhoto, soFar: List<Repair>, erase: Repair.Erase, pixels: Pixels, findings: Findings,
    ): Filling? {
        val kept = synchronized(fillings) { fillings.getOrPut(photo) { Fillings() } }
        kept[soFar]?.let { return it }
        val hole = pixels.hole(erase, erase.found?.let { findings.find(it) }) ?: return null
        return Filling(hole, fill(pixels.around(hole), hole.isGone)).also { kept.put(soFar, it) }
    }

    /** Makes something up for [hole], and once more for those places of it where a new thing appeared. */
    private suspend fun fill(around: Picture, hole: BooleanArray): Picture {
        var filled = filler?.fill(around, hole) ?: return around.filledPlainly(hole)
        repeat(MORE_TRIES) {
            val strange = around.strangeIn(filled, hole) ?: return filled
            filled = filler.fill(filled, strange) ?: return filled
        }
        return filled
    }

    private suspend fun repairSkin(pixels: BitmapPixels, findings: Findings, edits: Edits, photo: EditablePhoto) {
        val spots = edits[Adjustment.BLEMISHES]
        val evens = edits[Adjustment.SKIN_SMOOTH]
        if (spots == 0 && evens == 0) return
        val faces = findings.faces()
        if (faces.isEmpty()) return
        currentCoroutineContext().ensureActive()
        if (spots > 0) {
            for (stroke in spotsIn(pixels, findings, spots)) {
                val way = photo.picture.placeToCover(stroke)
                pixels.patch(Repair.Patch(stroke, way.first, way.second))
            }
        }
        currentCoroutineContext().ensureActive()
        if (evens > 0) {
            val picture = pixels.smallCopy(photo.picture.width, photo.picture.height)
            val skin = findings.find(Shape.Person(Shape.Person.EVERYONE, setOf(BodyPart.FACE, BodyPart.SKIN)))
                .resized(picture.width, picture.height)
            val size = faces.maxOf { maxOf((it.right - it.left) * picture.width, (it.bottom - it.top) * picture.height) }
            pixels.even(picture.skinEvening(skin, size), evens / 100f)
        }
    }

    private suspend fun spotsIn(pixels: Pixels, findings: Findings, strength: Int): List<Stroke> {
        val skin = findings.find(Shape.Person(Shape.Person.EVERYONE, setOf(BodyPart.FACE)))
        return findings.faces().flatMap { pixels.blemishes(it, skin, strength / 100f) }
    }

    private fun dustIn(pixels: BitmapPixels, edits: Edits): List<Stroke> {
        if (edits[Adjustment.DUST] == 0) return emptyList()
        val shrink = minOf(1f, DUST_EDGE / maxOf(pixels.width, pixels.height).toFloat())
        val small = pixels.smallCopy(
            (pixels.width * shrink).roundToInt().coerceAtLeast(1), (pixels.height * shrink).roundToInt().coerceAtLeast(1),
        )
        return small.dust(edits.amount(Adjustment.DUST))
    }

    /** How many spots of dust are painted over. */
    suspend fun countDust(photo: EditablePhoto, edits: Edits): Int =
        withContext(Dispatchers.Default) { dustIn(BitmapPixels(photo.bitmap), edits).size }

    /** How many faces there are, and how many spots on them are painted over. */
    suspend fun countSpots(photo: EditablePhoto, edits: Edits): Pair<Int, Int> = withContext(Dispatchers.Default) {
        val findings = findings(photo)
        val faces = findings.faces().size
        val strength = edits[Adjustment.BLEMISHES]
        faces to if (strength == 0 || faces == 0) 0 else spotsIn(BitmapPixels(photo.bitmap), findings, strength).size
    }

    /** What every mask of [edits] means in [photo], which already has its repairs. */
    suspend fun masks(photo: EditablePhoto, edits: Edits): Map<Mask, MaskMap> {
        val areas = edits.masks.filter { it.changesSomething }.map { it.area }.distinct()
        if (areas.isEmpty()) return emptyMap()
        val findings = findings(photo)
        for (part in areas.flatMap { it.parts }) if (part.shape.needsModel) findings.find(part.shape)
        return withContext(Dispatchers.Default) {
            val maker = MaskMaker(photo.picture, findings::known)
            areas.mapNotNull { area -> maker.map(area)?.let { area to it } }.toMap()
        }
    }

    /** Where [mask] is in [photo] itself, for a small picture of it. */
    suspend fun cover(photo: EditablePhoto, mask: Mask): Cover? {
        val findings = findings(photo)
        for (part in mask.parts) if (part.shape.needsModel) findings.find(part.shape)
        return withContext(Dispatchers.Default) { MaskMaker(photo.picture, findings::known).cover(mask) }
    }

    /** Eyes that shine red: all that are found on faces, or the one around [point]. */
    suspend fun redEyes(photo: EditablePhoto, point: Point? = null): List<Repair.RedEye> {
        val pixels = BitmapPixels(photo.bitmap)
        if (point != null) return withContext(Dispatchers.Default) { listOf(pixels.redEyeAt(point)) }
        val faces = findings(photo).faces()
        return withContext(Dispatchers.Default) { pixels.redEyes(faces) }
    }

    /** What a blurred background is made from, or null when nothing is blurred or the depth cannot be told. */
    suspend fun lens(photo: EditablePhoto, edits: Edits): LensSource? = if (edits.blursLens) lens(photo) else null

    suspend fun lens(photo: EditablePhoto): LensSource? {
        val depth = findings(photo).depth() ?: return null
        return withContext(Dispatchers.Default) {
            val shrink = minOf(1f, LENS_EDGE / maxOf(photo.bitmap.width, photo.bitmap.height))
            val small = photo.bitmap.scale(
                (photo.bitmap.width * shrink).roundToInt().coerceAtLeast(1),
                (photo.bitmap.height * shrink).roundToInt().coerceAtLeast(1),
            )
            val picture = photo.picture
            val cover = depth.resized(picture.width, picture.height)
            LensSource(small, MaskMap(picture.width, picture.height, picture.edgeLines(cover, radius = 2, flat = 0.0004f)))
        }
    }

    /** The focus and its range that keep what [photo] is about sharp, or null when that cannot be told. */
    suspend fun focus(photo: EditablePhoto): Pair<Int, Int>? {
        val findings = findings(photo)
        val depth = findings.depth() ?: return null
        val subject = findings.find(Shape.Found(Thing.SUBJECT))
        return withContext(Dispatchers.Default) { LensBlur.around(subject, depth) }
    }

    private companion object {
        const val MEMORY_PART = 12

        /** A pixel, how far it goes over, and whether it is gone. */
        const val BYTES_EACH = 9
        const val MORE_TRIES = 3
        const val LENS_EDGE = 1280f
    }
}

/** The pixels of a bitmap that may be changed. */
internal class BitmapPixels(private val bitmap: Bitmap) : Pixels {
    override val width: Int get() = bitmap.width
    override val height: Int get() = bitmap.height

    override fun read(left: Int, top: Int, width: Int, height: Int): Picture {
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, left, top, width, height)
        return Picture(width, height, pixels)
    }

    override fun write(picture: Picture, left: Int, top: Int) =
        bitmap.setPixels(picture.pixels, 0, picture.width, left, top, picture.width, picture.height)

    /** Averages of what each pixel covers, a few rows at a time. */
    fun smallCopy(width: Int, height: Int): Picture {
        val small = bitmap.scale(width, height)
        val pixels = IntArray(width * height)
        small.getPixels(pixels, 0, width, 0, 0, width, height)
        if (small !== bitmap) small.recycle()
        return Picture(width, height, pixels)
    }
}

/** The same extra brightness for bright screens, but none of what was taken out of the photo. */
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
private fun Gainmap.without(holes: List<Hole>, width: Int, height: Int): Gainmap {
    val contents = gainmapContents
    val changed = Bitmap.createBitmap(contents.width, contents.height, Bitmap.Config.ARGB_8888)
    Canvas(changed).drawBitmap(contents.copy(Bitmap.Config.ARGB_8888, false), 0f, 0f, null)
    val pixels = BitmapPixels(changed)
    for (hole in holes) {
        val left = hole.box.left * contents.width / width
        val top = hole.box.top * contents.height / height
        val part = pixels.read(
            left, top, (hole.box.width * contents.width / width).coerceIn(1, contents.width - left),
            (hole.box.height * contents.height / height).coerceIn(1, contents.height - top),
        )
        val gone = Cover(hole.width, hole.height, FloatArray(hole.isGone.size) { if (hole.isGone[it]) 1f else 0f })
            .resized(part.width, part.height)
        pixels.write(part.filledPlainly(BooleanArray(gone.values.size) { gone.values[it] > 0.02f }), left, top)
    }
    return withContents(changed)
}

/** The edits that are left once the pixels are [repaired][Preparer.repaired]. */
internal fun Edits.withoutRepairs(): Edits =
    withRepairs(emptyList()).reset(repairWork.changed)
