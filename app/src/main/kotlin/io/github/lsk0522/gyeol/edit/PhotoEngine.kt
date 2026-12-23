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
import io.github.lsk0522.gyeol.core.edit.Edits
import io.github.lsk0522.gyeol.core.edit.LocalMaps
import io.github.lsk0522.gyeol.core.edit.Placement
import io.github.lsk0522.gyeol.library.EditablePhoto
import java.util.concurrent.Executors
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Makes edited copies of photos without a screen, one at a time.
 *
 * @param maxPart the largest piece that is drawn in one go, in pixels each way
 */
class PhotoEngine(private val resources: Resources, private val maxPart: Int = 2048) {
    // OpenGL is tied to a thread, so all of its work stays on this one.
    private val dispatcher = Executors.newSingleThreadExecutor { Thread(it, "photo engine") }.asCoroutineDispatcher()
    private var context: GlContext? = null
    private var renderer: PhotoRenderer? = null

    /**
     * The edited photo, [scale] times the size of the full one.
     *
     * [photo] can be a smaller copy; then ask for a scale it is large enough for. Canceling stops it between two parts.
     *
     * @param onProgress gets the finished part, from 0 to 1
     * @throws GlException when the graphics chip gives up
     */
    suspend fun render(
        photo: EditablePhoto,
        edits: Edits,
        scale: Float = photo.bitmap.width.toFloat() / photo.width,
        onProgress: (Float) -> Unit = {},
    ): Bitmap {
        val maps = if (edits.changesColors) withContext(Dispatchers.Default) { photo.maps } else null
        return withContext(dispatcher) {
            try {
                renderNow(photo, maps, edits, scale, onProgress)
            } catch (e: GlException) {
                // The chip can lose its work, for example when it restarts. A new connection then works again.
                Log.w("Gyeol", "Starting the graphics chip anew", e)
                disconnect()
                ensureActive()
                renderNow(photo, maps, edits, scale, onProgress)
            }
        }
    }

    private suspend fun renderNow(
        photo: EditablePhoto, maps: LocalMaps?, edits: Edits, scale: Float, onProgress: (Float) -> Unit,
    ): Bitmap {
        val renderer = renderer ?: connect()
        try {
            maps?.let(renderer::setMaps)
            val (fullWidth, fullHeight) = edits.crop.resultSize(photo.width, photo.height)
            val width = Math.round(fullWidth * scale).coerceAtLeast(1)
            val height = Math.round(fullHeight * scale).coerceAtLeast(1)
            val placement = edits.crop.placement(photo.width, photo.height)
            val result = emptyLike(photo.bitmap, width, height)
            val canvas = Canvas(result)
            val parts = partsOf(width, height, edge = minOf(maxPart, renderer.largestTexture / 2))
            parts.forEachIndexed { index, part ->
                currentCoroutineContext().ensureActive()
                drawPart(renderer, photo.bitmap, edits, placement, part, width, height, scale, canvas)
                onProgress((index + 1f) / parts.size)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                photo.bitmap.gainmap?.let { result.gainmap = it.placed(placement, width, height) }
            }
            return result
        } finally {
            renderer.forget()
        }
    }

    private fun connect(): PhotoRenderer {
        disconnect()
        context = GlContext()
        val made = PhotoRenderer(resources)
        if (made.largestTexture < SMALLEST_LIMIT) throw GlException("OpenGL ES 3 does not work here")
        renderer = made
        return made
    }

    private fun disconnect() {
        renderer = null
        context?.close()
        context = null
    }

    private fun drawPart(
        renderer: PhotoRenderer, photo: Bitmap, edits: Edits, placement: Placement,
        part: Rect, width: Int, height: Int, scale: Float, canvas: Canvas,
    ) {
        // Sharpening and noise reduction look at neighbours, so a rim is drawn too and then left out.
        val drawn = Rect(
            maxOf(0, part.left - RIM), maxOf(0, part.top - RIM),
            minOf(width, part.right + RIM), minOf(height, part.bottom + RIM),
        )
        val region = Region(
            drawn.left.toFloat() / width, drawn.top.toFloat() / height,
            drawn.width().toFloat() / width, drawn.height().toFloat() / height,
        )
        val from = sourceOf(region, placement, photo.width, photo.height)
        val source = Bitmap.createBitmap(photo, from.left, from.top, from.width(), from.height())
        renderer.setPhoto(
            source,
            Region(
                from.left.toFloat() / photo.width, from.top.toFloat() / photo.height,
                from.width().toFloat() / photo.width, from.height().toFloat() / photo.height,
            ),
        )
        if (source !== photo) source.recycle()
        renderer.draw(edits, Tile(placement, region, drawn.width(), drawn.height(), scale))
        val piece = emptyLike(photo, drawn.width(), drawn.height())
        piece.copyPixelsFromBuffer(renderer.read())
        val inside = Rect(part).apply { offset(-drawn.left, -drawn.top) }
        canvas.drawBitmap(piece, inside, part, null)
        piece.recycle()
    }

    /** The pixels of the photo that [region] is made from, with a little around them for smooth edges. */
    private fun sourceOf(region: Region, placement: Placement, width: Int, height: Int): Rect {
        val xs = ArrayList<Float>(4)
        val ys = ArrayList<Float>(4)
        for (x in listOf(region.left, region.left + region.width)) {
            for (y in listOf(region.top, region.top + region.height)) {
                xs += placement.x(x, y) * width
                ys += placement.y(x, y) * height
            }
        }
        val left = (floor(xs.min()).toInt() - 2).coerceIn(0, width - 1)
        val top = (floor(ys.min()).toInt() - 2).coerceIn(0, height - 1)
        return Rect(
            left, top,
            (ceil(xs.max()).toInt() + 2).coerceIn(left + 1, width),
            (ceil(ys.max()).toInt() + 2).coerceIn(top + 1, height),
        )
    }

    private fun partsOf(width: Int, height: Int, edge: Int): List<Rect> {
        val step = edge - 2 * RIM
        return (0 until height step step).flatMap { y ->
            (0 until width step step).map { x -> Rect(x, y, minOf(x + step, width), minOf(y + step, height)) }
        }
    }

    private companion object {
        /** Every chip with OpenGL ES 3 can do at least this. */
        const val SMALLEST_LIMIT = 2048

        /** As far as four rounds of noise reduction and the widest sharpening can see. */
        const val RIM = 40
    }
}

/** A blank bitmap for pixels with the same colours as [photo]. */
private fun emptyLike(photo: Bitmap, width: Int, height: Int): Bitmap {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return createBitmap(width, height)
    return createBitmap(width, height, colorSpace = photo.colorSpace ?: ColorSpace.get(ColorSpace.Named.SRGB))
}

/**
 * The extra brightness that HDR screens add, cut and turned like the photo it belongs to.
 *
 * It says how much brighter each place gets, so it still fits after the light and colours have changed.
 */
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
private fun Gainmap.placed(placement: Placement, width: Int, height: Int): Gainmap {
    val old = gainmapContents
    // As fine as it was, for the part that is left.
    val across = hypot(placement.a * old.width, placement.d * old.height).toInt().coerceAtLeast(1)
    val down = (across.toLong() * height / width).toInt().coerceAtLeast(1)
    val contents = Bitmap.createBitmap(across, down, old.config ?: Bitmap.Config.ARGB_8888)
    // The placement goes from the result to the photo, and drawing needs the way back.
    val toPhoto = Matrix().apply {
        setValues(
            floatArrayOf(
                placement.a * old.width / across, placement.b * old.width / down, placement.c * old.width,
                placement.d * old.height / across, placement.e * old.height / down, placement.f * old.height,
                0f, 0f, 1f,
            ),
        )
    }
    val fromPhoto = Matrix().also(toPhoto::invert)
    Canvas(contents).drawBitmap(old, fromPhoto, Paint(Paint.FILTER_BITMAP_FLAG))
    return Gainmap(contents).also { new ->
        ratioMin.let { new.setRatioMin(it[0], it[1], it[2]) }
        ratioMax.let { new.setRatioMax(it[0], it[1], it[2]) }
        gamma.let { new.setGamma(it[0], it[1], it[2]) }
        epsilonSdr.let { new.setEpsilonSdr(it[0], it[1], it[2]) }
        epsilonHdr.let { new.setEpsilonHdr(it[0], it[1], it[2]) }
        new.displayRatioForFullHdr = displayRatioForFullHdr
        new.minDisplayRatioForHdrTransition = minDisplayRatioForHdrTransition
    }
}
