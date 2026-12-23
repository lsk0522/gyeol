package io.github.lsk0522.gyeol.edit

import android.content.res.Resources
import android.opengl.EGLSurface
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.Surface
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import io.github.lsk0522.gyeol.core.edit.ColorCube
import io.github.lsk0522.gyeol.core.edit.Edits
import io.github.lsk0522.gyeol.core.edit.Histogram
import io.github.lsk0522.gyeol.core.edit.Picture
import io.github.lsk0522.gyeol.core.edit.Placement
import io.github.lsk0522.gyeol.core.edit.Vectorscope
import io.github.lsk0522.gyeol.library.EditablePhoto
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * What the preview should look like.
 *
 * @property placement where the picture comes from in the photo
 * @property width how many pixels of the full photo the picture is wide
 * @property area where all of the picture lies on the surface, in pixels. It can reach past the surface when zoomed in.
 * @property showsSurroundings whether the photo is also drawn outside of [area], for choosing a crop
 * @property frame the part of the picture that is kept then
 * @property background red, green and blue around the photo
 * @property loupe a place to show larger, on top of the picture
 * @property moving what a video does with [edits] when the next frame has others
 */
data class Look(
    val edits: Edits,
    val placement: Placement,
    val width: Int,
    val height: Int,
    val area: Rect,
    val showsSurroundings: Boolean = false,
    val frame: Region = Region.All,
    val background: Triple<Float, Float, Float> = Triple(0f, 0f, 0f),
    val warnings: Boolean = false,
    val loupe: Loupe? = null,
    val moving: Moving = Moving.EDITED,
)

/** Every frame of a video can have its own edits. */
enum class Moving {
    /** Each frame gets its own. */
    EDITED,

    /** Each frame gets its own shape, but keeps its colours to compare. */
    ORIGINAL,

    /** Every frame looks exactly as asked for. */
    FIXED,
}

/**
 * A close-up of one place.
 *
 * @property place in the picture, 0 to 1 each way
 * @property area where it is on the surface, in pixels
 * @property scale how many pixels of the surface one pixel of the full photo gets
 * @property corner how round it is, in pixels
 */
data class Loupe(val place: Offset, val area: Rect, val scale: Float, val corner: Float)

/**
 * Draws a photo or a video to the screen as its edits change, on a thread of its own so the screen never waits.
 *
 * When changes come faster than they can be drawn, only the newest is.
 */
abstract class Preview(name: String) {
    private val thread = HandlerThread(name).apply { start() }
    protected val handler = Handler(thread.looper)
    private val wanted = AtomicReference<Look?>()

    private val histogramState = MutableStateFlow<Histogram?>(null)
    private val scopeState = MutableStateFlow<Vectorscope?>(null)
    private val readyState = MutableStateFlow(false)
    private val failedState = MutableStateFlow(false)

    /** Of the whole picture as edited. Follows a moment after the picture itself. */
    val histogram: StateFlow<Histogram?> = histogramState.asStateFlow()

    /** The colours of the same picture as [histogram]. */
    val vectorscope: StateFlow<Vectorscope?> = scopeState.asStateFlow()

    /** Whether the surface shows the photo. */
    val isReady: StateFlow<Boolean> = readyState.asStateFlow()

    /** Whether this phone cannot draw it at all. */
    val hasFailed: StateFlow<Boolean> = failedState.asStateFlow()

    // Everything below belongs to the thread.
    private var context: GlContext? = null
    private var renderer: PhotoRenderer? = null
    private var surface: Surface? = null
    private var window: EGLSurface? = null
    protected var width = 0
        private set
    protected var height = 0
        private set
    private var last: Look? = null
    private var measured: Pair<Edits, Placement>? = null

    /** Whether the picture has the wide colours of Display P3. */
    protected open val isWide: Boolean get() = false

    /** How many pixels there are to draw from for each pixel of the full picture. */
    protected abstract val fineness: Float

    /** Loads everything that is drawn from. */
    protected abstract fun prepare(): PhotoRenderer

    /** What happens when there is something to see already. */
    protected open fun finish(renderer: PhotoRenderer) = Unit

    /** What is really drawn for [look], or null while there is nothing to draw. */
    protected open fun arranged(look: Look): Look? = look

    protected open fun draw(renderer: PhotoRenderer, look: Look, tile: Tile) = renderer.draw(look.edits, tile)

    /** Draws on top of what is shown, before it reaches the screen. [place] is where the picture lies on it. */
    protected open fun decorate(renderer: PhotoRenderer, look: Look, whole: Rect, tile: Tile, place: Region) = Unit

    /** Frees what [prepare] made. */
    protected open fun discard() = Unit

    /** To be called once by whoever has everything that [prepare] needs. */
    protected fun begin() = onThread {
        context = GlContext()
        val renderer = prepare().also { renderer = it }
        drawLatest()
        finish(renderer)
        last?.let(::draw)
    }

    /** Draws the last look once more, for when the picture itself has changed. */
    protected fun redraw() {
        last?.let(::draw)
    }

    fun attach(surface: Surface, width: Int, height: Int) = onThread {
        val context = context ?: return@onThread
        // One screen can take over from another before that one is gone.
        window?.let(context::release)
        this.surface = surface
        window = context.windowFor(surface).also(context::use)
        this.width = width
        this.height = height
        last?.let(::draw)
        drawLatest()
    }

    fun resize(width: Int, height: Int) = onThread {
        this.width = width
        this.height = height
        last?.let(::draw)
    }

    /** Returns once the surface is no longer used, because Android takes it away right after. */
    fun detach(surface: Surface) {
        val done = CountDownLatch(1)
        val posted = handler.postAtFrontOfQueue {
            if (this.surface === surface) {
                try {
                    window?.let { context?.release(it) }
                } catch (e: GlException) {
                    Log.w("Gyeol", "The surface was already gone", e)
                }
                this.surface = null
                window = null
                readyState.value = false
            }
            done.countDown()
        }
        if (posted) done.await()
    }

    fun show(look: Look) {
        if (wanted.getAndSet(look) == null) onThread { drawLatest() }
    }

    fun close() {
        handler.removeCallbacksAndMessages(null)
        handler.post {
            discard()
            renderer?.forget()
            window?.let { context?.release(it) }
            context?.close()
            thread.quitSafely()
        }
    }

    private fun drawLatest() {
        draw(wanted.getAndSet(null) ?: return)
    }

    private fun draw(wanted: Look) {
        last = wanted
        val renderer = renderer ?: return
        val context = context ?: return
        val window = window ?: return
        val look = arranged(wanted) ?: return
        val area = look.area
        if (width <= 0 || height <= 0 || area.isEmpty) return

        // Only what can be seen is drawn, on whole pixels of the screen so it stays sharp.
        val screen = Rect(0f, 0f, width.toFloat(), height.toFloat())
        val seen = (if (look.showsSurroundings) screen else area.intersect(screen)).let {
            Rect(floor(it.left), floor(it.top), ceil(it.right), ceil(it.bottom))
        }
        if (seen.isEmpty) return
        val region = Region(
            (seen.left - area.left) / area.width, (seen.top - area.top) / area.height,
            seen.width / area.width, seen.height / area.height,
        )
        // Zoomed in past the photo's own pixels, drawing more of them would show nothing new.
        val scale = area.width / look.width
        val shrink = minOf(1f, fineness / scale)
        val tile = Tile(
            look.placement, region,
            (seen.width * shrink).roundToInt().coerceAtLeast(1), (seen.height * shrink).roundToInt().coerceAtLeast(1),
            scale * shrink, look.frame,
        )
        context.use(window)
        draw(renderer, look, tile)
        val place = Region(seen.left / width, seen.top / height, seen.width / width, seen.height / height)
        val (red, green, blue) = look.background
        val background = floatArrayOf(red, green, blue)
        renderer.show(width, height, place, background, isWide, look.warnings)
        decorate(renderer, look, wanted.area, tile, place)
        look.loupe?.let { draw(it, look, renderer, background) }
        if (context.present(window)) readyState.value = true

        handler.removeCallbacks(measure)
        handler.postDelayed(measure, MEASURE_DELAY)
    }

    private fun draw(loupe: Loupe, look: Look, renderer: PhotoRenderer, background: FloatArray) {
        val area = loupe.area
        val part = Offset(area.width / loupe.scale / look.width, area.height / loupe.scale / look.height)
        val region = Region(loupe.place.x - part.x / 2, loupe.place.y - part.y / 2, part.x, part.y)
        val tile = Tile(look.placement, region, area.width.roundToInt(), area.height.roundToInt(), loupe.scale, look.frame)
        draw(renderer, look, tile)
        renderer.showOnTop(height, area, loupe.corner, background, isWide)
    }

    private val measure = Runnable {
        guarded {
            val look = last?.let(::arranged) ?: return@guarded
            val renderer = renderer ?: return@guarded
            if (look.showsSurroundings || measured == look.edits to look.placement) return@guarded
            measured = look.edits to look.placement
            val scale = MEASURE_EDGE / maxOf(look.width, look.height)
            val width = (look.width * scale).roundToInt().coerceAtLeast(1)
            val height = (look.height * scale).roundToInt().coerceAtLeast(1)
            draw(renderer, look, Tile(look.placement, Region.All, width, height, scale))
            val bytes = renderer.read()
            val pixels = IntArray(width * height) {
                (bytes[it * 4].toInt() and 0xFF shl 16) or
                    (bytes[it * 4 + 1].toInt() and 0xFF shl 8) or (bytes[it * 4 + 2].toInt() and 0xFF)
            }
            val picture = Picture(width, height, pixels)
            histogramState.value = Histogram.of(picture)
            scopeState.value = Vectorscope.of(picture)
        }
    }

    protected fun onThread(work: () -> Unit) {
        handler.post { guarded(work) }
    }

    private inline fun guarded(work: () -> Unit) {
        try {
            work()
        } catch (e: GlException) {
            Log.e("Gyeol", "The preview stopped", e)
            failedState.value = true
        }
    }

    private companion object {
        const val MEASURE_DELAY = 80L
        const val MEASURE_EDGE = 192f
    }
}

/** Draws one photo. */
class PhotoPreview(
    private val resources: Resources,
    private val photo: EditablePhoto,
    private val colorFiles: (String) -> ColorCube? = { null },
) : Preview("photo preview") {
    override val isWide get() = photo.isWide
    override val fineness = photo.bitmap.width.toFloat() / photo.width

    init {
        begin()
    }

    override fun prepare() = PhotoRenderer(resources, colorFiles).also { it.setPhoto(photo.bitmap, shrinks = true) }

    // The photo can already be seen while its surroundings are being measured.
    override fun finish(renderer: PhotoRenderer) = renderer.setMaps(photo.maps, photo.picture)
}
