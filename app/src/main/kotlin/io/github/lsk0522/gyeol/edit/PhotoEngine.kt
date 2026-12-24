package io.github.lsk0522.gyeol.edit

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorSpace
import android.graphics.Gainmap
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.core.graphics.createBitmap
import io.github.lsk0522.gyeol.core.edit.Adjustment
import io.github.lsk0522.gyeol.core.edit.ColorCube
import io.github.lsk0522.gyeol.core.edit.Edits
import io.github.lsk0522.gyeol.core.edit.HdrGain
import io.github.lsk0522.gyeol.core.edit.Placement
import io.github.lsk0522.gyeol.core.edit.noisePasses
import io.github.lsk0522.gyeol.core.edit.placement
import io.github.lsk0522.gyeol.core.edit.reach
import io.github.lsk0522.gyeol.core.edit.restoresPhoto
import io.github.lsk0522.gyeol.core.file.PictureColors
import io.github.lsk0522.gyeol.library.EditablePhoto
import java.io.Closeable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Makes edited copies of photos without a screen, one at a time.
 *
 * The app keeps one for as long as it runs. Whoever makes another has to close it.
 *
 * @param colorFiles finds a colour file that the user has opened
 * @param preparer works out repairs, masks and depth
 * @param maxPart the largest piece that is drawn in one go, in pixels each way
 */
class PhotoEngine(
    private val resources: Resources,
    private val colorFiles: (String) -> ColorCube? = { null },
    private val preparer: Preparer = Preparer(null, null),
    private val maxPart: Int = LARGEST_PART,
) : Closeable {
    // OpenGL is tied to a thread, so all of its work stays on this one.
    private val thread = Executors.newSingleThreadExecutor { Thread(it, "photo engine") }
    private val dispatcher = thread.asCoroutineDispatcher()
    private val oneAtATime = Mutex()
    private var context: GlContext? = null
    private var renderer: PhotoRenderer? = null

    /**
     * The edited photo, [scale] times the size of the full one.
     *
     * [photo] can be a smaller copy; then ask for a scale it is large enough for. Canceling stops it between two parts.
     *
     * @param mayChange whether the pixels of [photo] may be painted over
     * @param onProgress gets the finished part, from 0 to 1
     * @throws GlException when the graphics chip gives up
     */
    suspend fun render(
        photo: EditablePhoto,
        edits: Edits,
        scale: Float = photo.bitmap.width.toFloat() / photo.width,
        mayChange: Boolean = false,
        onProgress: (Float) -> Unit = {},
    ): Bitmap = draw(photo, edits, scale, mayChange, onProgress, ::Shown).bitmap

    /** Like [render], with 16 bits for each colour as far as the photo and the graphics chip have them. */
    suspend fun renderDeep(
        photo: EditablePhoto,
        edits: Edits,
        scale: Float = photo.bitmap.width.toFloat() / photo.width,
        mayChange: Boolean = false,
        onProgress: (Float) -> Unit = {},
    ): DeepPicture = draw(photo, edits, scale, mayChange, onProgress, ::Deep).picture

    private suspend fun <T : Output> draw(
        photo: EditablePhoto, edits: Edits, scale: Float, mayChange: Boolean, onProgress: (Float) -> Unit,
        output: (EditablePhoto, Int, Int) -> T,
    ): T {
        // Image models take far longer than everything else.
        val enlarges = scale > photo.bitmap.width.toFloat() / photo.width * 1.01f && edits[Adjustment.ENLARGE] == 1
        val steps = listOf(edits.restoresPhoto, enlarges).count { it }
        val share = if (steps == 0) 0f else 0.9f / steps
        var done = 0f
        val restored = preparer.repaired(photo, edits, mayChange) { onProgress(share * it) }
        if (edits.restoresPhoto) done += share
        val repaired = if (enlarges) preparer.enlarged(restored, edits) { onProgress(done + share * it) } else restored
        if (enlarges) done += share
        return oneAtATime.withLock {
            withContext(dispatcher) {
                val drawn = { part: Float -> onProgress(done + (1 - done) * part) }
                try {
                    renderNow(repaired, edits, scale, output, drawn)
                } catch (e: GlException) {
                    // The chip can lose its work, for example when it restarts. A new connection then works again.
                    Log.w("Gyeol", "Starting the graphics chip anew", e)
                    disconnect()
                    ensureActive()
                    renderNow(repaired, edits, scale, output, drawn)
                }
            }
        }
    }

    /** Where the drawn parts are put together. */
    private abstract class Output(val isDeep: Boolean, val maxPart: Int) {
        /** Takes [part] from the piece that was drawn for [drawn], both within the result. */
        abstract fun put(renderer: PhotoRenderer, drawn: Rect, part: Rect)

        open fun finish(photo: EditablePhoto, edits: Edits, placement: Placement, scale: Float) = Unit

        open fun giveUp() = Unit
    }

    private class Shown(private val like: EditablePhoto, val width: Int, val height: Int) : Output(false, Int.MAX_VALUE) {
        val bitmap = emptyLike(like.bitmap, width, height)
        private val canvas = Canvas(bitmap)

        override fun put(renderer: PhotoRenderer, drawn: Rect, part: Rect) {
            val piece = emptyLike(like.bitmap, drawn.width(), drawn.height())
            piece.copyPixelsFromBuffer(renderer.read())
            val inside = Rect(part).apply { offset(-drawn.left, -drawn.top) }
            canvas.drawBitmap(piece, inside, part, null)
            piece.recycle()
        }

        override fun finish(photo: EditablePhoto, edits: Edits, placement: Placement, scale: Float) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
            photo.bitmap.gainmap?.let {
                bitmap.gainmap = it.placed(placement, width, height, maxOf(photo.width, photo.height) * scale)
            }
            HdrGain.of(edits)?.let { bitmap.gainmap = it.mapFor(bitmap, photo, edits, placement) }
        }
    }

    // Numbers with a point take four times the memory, so the parts are smaller.
    private class Deep(like: EditablePhoto, width: Int, height: Int) : Output(true, 1024) {
        val picture = DeepPicture(width, height, if (like.isWide) PictureColors.DISPLAY_P3 else PictureColors.SRGB)

        override fun put(renderer: PhotoRenderer, drawn: Rect, part: Rect) =
            picture.put(renderer.readDeep(), drawn.width(), drawn.left, drawn.top, part)

        override fun giveUp() = picture.close()
    }

    /** Hands over what has to be known before drawing, one thing after the other. All at once takes 100 MB and more. */
    private suspend fun prepare(renderer: PhotoRenderer, photo: EditablePhoto, edits: Edits) {
        if (edits.changesColors || photo.fine != null) renderer.setMaps(withContext(Dispatchers.Default) { photo.maps }, photo.picture)
        val areas = edits.masks.filter { it.changesSomething }.map { it.area }.toSet()
        preparer.masks(photo, areas) { area, map -> renderer.setMasks(mapOf(area to map), areas) }
        renderer.setLens(preparer.lens(photo, edits))
    }

    private suspend fun <T : Output> renderNow(
        photo: EditablePhoto, edits: Edits, scale: Float, output: (EditablePhoto, Int, Int) -> T, onProgress: (Float) -> Unit,
    ): T {
        val renderer = renderer ?: connect()
        var unfinished: T? = null
        try {
            prepare(renderer, photo, edits)
            val rim = RIM + edits.masks.filter { it.changesSomething }.sumOf { it.edits.noisePasses(scale).reach } +
                maxOf(0, edits.noisePasses(scale).reach - USUAL_REACH)
            val (fullWidth, fullHeight) = edits.crop.resultSize(photo.width, photo.height)
            val width = Math.round(fullWidth * scale).coerceAtLeast(1)
            val height = Math.round(fullHeight * scale).coerceAtLeast(1)
            val placement = edits.placement(photo.width, photo.height)
            val result = output(photo, width, height)
            unfinished = result
            renderer.isDeep = result.isDeep
            val limit = renderer.largestTexture
            val parts = partsOf(width, height, minOf(maxPart, limit / 2, result.maxPart), rim).flatMap {
                it.splitFor(limit) { part -> sourceOf(part.withRim(rim, width, height), placement, photo.bitmap, width, height) }
            }
            parts.forEachIndexed { index, part ->
                currentCoroutineContext().ensureActive()
                drawPart(renderer, photo, edits, placement, part, rim, width, height, scale, result)
                onProgress((index + 1f) / parts.size)
            }
            result.finish(photo, edits, placement, scale)
            unfinished = null
            return result
        } finally {
            unfinished?.giveUp()
            renderer.forget()
        }
    }

    private fun connect(): PhotoRenderer {
        disconnect()
        context = GlContext()
        val made = PhotoRenderer(resources, colorFiles)
        if (made.largestTexture < SMALLEST_LIMIT) throw GlException("OpenGL ES 3 does not work here")
        renderer = made
        return made
    }

    private fun disconnect() {
        renderer = null
        context?.close()
        context = null
    }

    /** Gives the graphics chip back. A thread that just ends with its connection can disturb others on some devices. */
    override fun close() {
        thread.execute(::disconnect)
        thread.shutdown()
        thread.awaitTermination(10, TimeUnit.SECONDS)
    }

    private fun drawPart(
        renderer: PhotoRenderer, photo: EditablePhoto, edits: Edits, placement: Placement,
        part: Rect, rim: Int, width: Int, height: Int, scale: Float, output: Output,
    ) {
        // Sharpening and noise reduction look at neighbours, so a rim is drawn too and then left out.
        val drawn = part.withRim(rim, width, height)
        val region = Region(
            drawn.left.toFloat() / width, drawn.top.toFloat() / height,
            drawn.width().toFloat() / width, drawn.height().toFloat() / height,
        )
        val from = sourceOf(drawn, placement, photo.bitmap, width, height)
        // Tilting makes the far side smaller.
        renderer.setPhoto(photo, from, shrinks = !placement.isFlat)
        renderer.draw(edits, Tile(placement, region, drawn.width(), drawn.height(), scale))
        output.put(renderer, drawn, part)
    }

    private fun Rect.withRim(rim: Int, width: Int, height: Int) =
        Rect(maxOf(0, left - rim), maxOf(0, top - rim), minOf(width, right + rim), minOf(height, bottom + rim))

    /** Quarters, if it is made from more of the photo than fits into [limit] pixels. */
    private fun Rect.splitFor(limit: Int, source: (Rect) -> Rect): List<Rect> {
        val from = source(this)
        if (maxOf(from.width(), from.height()) <= limit || minOf(width(), height()) < SMALLEST_PART) return listOf(this)
        val x = centerX()
        val y = centerY()
        return listOf(Rect(left, top, x, y), Rect(x, top, right, y), Rect(left, y, x, bottom), Rect(x, y, right, bottom))
            .flatMap { it.splitFor(limit, source) }
    }

    /** The pixels of [photo] that [drawn] is made from, with a little around them for smooth edges. */
    private fun sourceOf(drawn: Rect, placement: Placement, photo: Bitmap, width: Int, height: Int): Rect {
        val xs = ArrayList<Float>()
        val ys = ArrayList<Float>()
        // The corners say it all for a plain cut. A bent part can bulge between them.
        val steps = if (placement.isFlat) 1 else 8
        for (row in 0..steps) for (column in 0..steps) {
            val x = (drawn.left + drawn.width() * column / steps.toFloat()) / width
            val y = (drawn.top + drawn.height() * row / steps.toFloat()) / height
            xs += placement.x(x, y) * photo.width
            ys += placement.y(x, y) * photo.height
        }
        // Red and blue can come from a little further away than green.
        val around = 2 + maxOf(photo.width, photo.height) / 900 +
            if (placement.isFlat) 0 else (maxOf(xs.max() - xs.min(), ys.max() - ys.min()) / 50).toInt()
        // On multiples of 8, so that the smaller copies made by the chip agree between parts.
        fun before(value: Float) = floor(value).toInt().minus(around).floorDiv(8) * 8
        fun after(value: Float) = -(-ceil(value).toInt() - around).floorDiv(8) * 8
        val left = before(xs.min()).coerceIn(0, photo.width - 1)
        val top = before(ys.min()).coerceIn(0, photo.height - 1)
        return Rect(
            left, top,
            after(xs.max()).coerceIn(left + 1, photo.width), after(ys.max()).coerceIn(top + 1, photo.height),
        )
    }

    private fun partsOf(width: Int, height: Int, edge: Int, rim: Int): List<Rect> {
        val step = edge - 2 * rim
        return (0 until height step step).flatMap { y ->
            (0 until width step step).map { x -> Rect(x, y, minOf(x + step, width), minOf(y + step, height)) }
        }
    }

    private companion object {
        /** Every chip with OpenGL ES 3 can do at least this. */
        const val SMALLEST_LIMIT = 2048

        /** A part this small is drawn from as much of the photo as fits. */
        const val SMALLEST_PART = 64

        /** As far as four rounds of noise reduction and the widest sharpening can see. */
        const val RIM = 40

        /** How much of that is meant for noise reduction. */
        const val USUAL_REACH = 30
    }
}

/** Before Android 8, pictures share the little memory that an app has for everything else. */
private val LARGEST_PART = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) 1024 else 2048

/** A blank bitmap for pixels with the same colours as [photo]. */
internal fun emptyLike(photo: Bitmap, width: Int, height: Int): Bitmap {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return createBitmap(width, height)
    return createBitmap(width, height, colorSpace = photo.colorSpace ?: ColorSpace.get(ColorSpace.Named.SRGB))
}

/**
 * The extra brightness that HDR screens add, cut and turned like the photo it belongs to.
 *
 * It says how much brighter each place gets, so it still fits after the light and colours have changed.
 *
 * @param longest the longer side of the whole photo at the size of the result
 */
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
private fun Gainmap.placed(placement: Placement, width: Int, height: Int, longest: Float): Gainmap {
    val old = gainmapContents
    // As fine as it was, for the part that is left.
    val fineness = maxOf(old.width, old.height) / longest
    val across = (width * fineness).roundToInt().coerceAtLeast(1)
    val down = (height * fineness).roundToInt().coerceAtLeast(1)
    val contents = Bitmap.createBitmap(across, down, old.config ?: Bitmap.Config.ARGB_8888)
    if (placement.bend == 0f) {
        // The placement goes from the result to the photo, and drawing needs the way back.
        val toPhoto = Matrix().apply {
            setValues(
                floatArrayOf(
                    placement.a * old.width / across, placement.b * old.width / down, placement.c * old.width,
                    placement.d * old.height / across, placement.e * old.height / down, placement.f * old.height,
                    placement.g / across, placement.h / down, 1f,
                ),
            )
        }
        val fromPhoto = Matrix().also(toPhoto::invert)
        Canvas(contents).drawBitmap(old, fromPhoto, Paint(Paint.FILTER_BITMAP_FLAG))
    } else {
        // A canvas cannot bend. This map is small and smooth, so the nearest place will do.
        val from = IntArray(old.width * old.height).also { old.getPixels(it, 0, old.width, 0, 0, old.width, old.height) }
        val to = IntArray(across * down) {
            val x = (it % across + 0.5f) / across
            val y = (it / across + 0.5f) / down
            val column = (placement.x(x, y) * old.width).toInt().coerceIn(0, old.width - 1)
            from[(placement.y(x, y) * old.height).toInt().coerceIn(0, old.height - 1) * old.width + column]
        }
        contents.setPixels(to, 0, across, 0, 0, across, down)
    }
    return withContents(contents)
}

/** Another map that is to be read in the same way. */
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
internal fun Gainmap.withContents(contents: Bitmap): Gainmap =
    Gainmap(contents).also { new ->
        ratioMin.let { new.setRatioMin(it[0], it[1], it[2]) }
        ratioMax.let { new.setRatioMax(it[0], it[1], it[2]) }
        gamma.let { new.setGamma(it[0], it[1], it[2]) }
        epsilonSdr.let { new.setEpsilonSdr(it[0], it[1], it[2]) }
        epsilonHdr.let { new.setEpsilonHdr(it[0], it[1], it[2]) }
        new.displayRatioForFullHdr = displayRatioForFullHdr
        new.minDisplayRatioForHdrTransition = minDisplayRatioForHdrTransition
    }
