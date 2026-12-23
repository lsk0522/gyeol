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
import io.github.lsk0522.gyeol.core.edit.Mask
import io.github.lsk0522.gyeol.core.edit.MaskMaker
import io.github.lsk0522.gyeol.core.edit.MaskMap
import io.github.lsk0522.gyeol.core.edit.Picture
import io.github.lsk0522.gyeol.core.edit.Placement
import io.github.lsk0522.gyeol.core.edit.Vectorscope
import io.github.lsk0522.gyeol.core.edit.blursLens
import io.github.lsk0522.gyeol.core.edit.repairWork
import io.github.lsk0522.gyeol.core.edit.repairsPhoto
import io.github.lsk0522.gyeol.library.EditablePhoto
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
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
 * @property isMoving whether a finger is changing something right now, so that being quick counts for more
 * @property marked a mask to show on top
 * @property showsDepth whether how near everything is is shown instead of the photo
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
    val isMoving: Boolean = false,
    val marked: Overlay? = null,
    val showsDepth: Boolean = false,
)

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
 * Draws one photo to the screen as its edits change, on a thread of its own so the screen never waits.
 *
 * When changes come faster than they can be drawn, only the newest is.
 */
class PhotoPreview(
    private val resources: Resources,
    private val photo: EditablePhoto,
    private val colorFiles: (String) -> ColorCube? = { null },
    private val preparer: Preparer = Preparer(null, null),
) {
    private val thread = HandlerThread("photo preview").apply { start() }
    private val handler = Handler(thread.looper)
    private val wanted = AtomicReference<Look?>()

    private val histogramState = MutableStateFlow<Histogram?>(null)
    private val scopeState = MutableStateFlow<Vectorscope?>(null)
    private val readyState = MutableStateFlow(false)
    private val failedState = MutableStateFlow(false)
    private val workState = MutableStateFlow(false)

    /** Of the whole picture as edited. Follows a moment after the picture itself. */
    val histogram: StateFlow<Histogram?> = histogramState.asStateFlow()

    /** The colours of the same picture as [histogram]. */
    val vectorscope: StateFlow<Vectorscope?> = scopeState.asStateFlow()

    /** Whether the surface shows the photo. */
    val isReady: StateFlow<Boolean> = readyState.asStateFlow()

    /** Whether this phone cannot draw it at all. */
    val hasFailed: StateFlow<Boolean> = failedState.asStateFlow()

    /** Whether something of the last [Look] is still being worked out and is missing from the picture. */
    val isWorking: StateFlow<Boolean> = workState.asStateFlow()

    /** Works out what the thread must not wait for. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    // Everything below belongs to the thread.
    private var context: GlContext? = null
    private var renderer: PhotoRenderer? = null
    private var surface: Surface? = null
    private var window: EGLSurface? = null
    private var width = 0
    private var height = 0
    private var last: Look? = null
    private var measured: Pair<Edits, Placement>? = null

    /** The photo that the renderer has the pixels of: this one, or its last repaired copy. */
    private var loaded = photo

    /** The photo that the renderer has the maps of. */
    private var ground: EditablePhoto? = null
    private var maker: MaskMaker? = null
    private var repaired: Pair<Edits, EditablePhoto>? = null

    /** Masks that are shown but have to be worked out again. */
    private val stale = HashSet<Mask>()
    private var hasOldLens = false

    /** What is being worked out, by what it is. */
    private val jobs = HashMap<Any, Job>()

    init {
        onThread {
            context = GlContext()
            renderer = PhotoRenderer(resources, colorFiles).also { it.setPhoto(photo.bitmap, shrinks = true) }
            drawLatest()
            // The photo can already be seen while its surroundings are being measured.
            photo.maps
            if (loaded === photo && photo.fine != null) renderer?.setPhoto(photo, shrinks = true)
            if (ground == null) standOn(photo)
            last?.let(::draw)
        }
    }

    /** Works on [photo] from now on, whose maps are ready. */
    private fun standOn(photo: EditablePhoto) {
        val renderer = renderer ?: return
        renderer.setMaps(photo.maps, photo.picture)
        ground = photo
        maker = MaskMaker(photo.picture, preparer.findings(photo)::known)
        stale += knownAreas
        hasOldLens = renderer.hasLens
        // What is under way is about the other photo.
        jobs.filterKeys { it !is Edits }.forEach { (what, job) ->
            job.cancel()
            jobs -= what
        }
    }

    private var knownAreas: Set<Mask> = emptySet()

    /** Gives the renderer what [look] needs, as far as it is known, and starts working out the rest. */
    private fun prepare(look: Look, renderer: PhotoRenderer) {
        val edits = look.edits
        val work = edits.repairWork
        val from = if (!edits.repairsPhoto) photo else repaired?.takeIf { it.first == work }?.second
        jobs.filterKeys { it is Edits && (it != work || from != null) }.forEach { (what, job) ->
            job.cancel()
            jobs -= what
        }
        if (from == null) {
            ask(work, {
                preparer.repaired(photo, work).also { it.maps }
            }) { repaired = work to it }
        } else {
            if (from !== loaded) {
                if (ground == null) renderer.setPhoto(from.bitmap, shrinks = true) else renderer.setPhoto(from, shrinks = true)
                loaded = from
            }
            // The original is shown without colours, and then its maps are not needed.
            if (from !== ground && ground != null && (edits.changesColors || from.fine != null || look.marked != null)) standOn(from)
        }

        val maker = maker ?: return
        val now = ground ?: return
        val areas = edits.masks.filter { it.changesSomething }.map { it.area }.toSet() + setOfNotNull(look.marked?.area)
        if (areas.isNotEmpty() || edits.changesColors) {
            val maps = HashMap<Mask, MaskMap>()
            for (area in areas) {
                if (renderer.hasMask(area) && (area !in stale || look.isMoving)) continue
                val map = maker.map(area, look.isMoving)
                if (map == null) {
                    val findings = preparer.findings(now)
                    for (part in area.parts) {
                        if (part.shape.needsModel && findings.known(part.shape) == null) ask(part.shape, { findings.find(part.shape) }) {}
                    }
                } else {
                    maps[area] = map
                    if (look.isMoving) stale += area else stale -= area
                }
            }
            renderer.setMasks(maps, areas)
            stale.retainAll(areas)
            knownAreas = areas
        }

        if ((edits.blursLens || look.showsDepth) && (!renderer.hasLens || hasOldLens)) {
            ask(LensSource::class, { preparer.lens(now) }) {
                renderer.setLens(it)
                hasOldLens = false
                // Without an answer there is no use in asking again.
                if (it == null) hasNoDepth = true
            }
        }
        workState.value = jobs.isNotEmpty()
    }

    private var hasNoDepth = false

    /** Works out [what] away from the thread, and then draws again. */
    private fun <T> ask(what: Any, work: suspend () -> T, onDone: (T) -> Unit) {
        if (what in jobs || what == LensSource::class && hasNoDepth) return
        lateinit var job: Job
        job = scope.launch(start = CoroutineStart.LAZY) {
            val answer = work()
            onThread {
                if (jobs[what] !== job) return@onThread
                jobs -= what
                onDone(answer)
                last?.let(::draw)
            }
        }
        jobs[what] = job
        job.start()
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
        scope.cancel()
        handler.removeCallbacksAndMessages(null)
        handler.post {
            renderer?.forget()
            window?.let { context?.release(it) }
            context?.close()
            thread.quitSafely()
        }
    }

    private fun drawLatest() {
        draw(wanted.getAndSet(null) ?: return)
    }

    private fun draw(look: Look) {
        last = look
        val renderer = renderer ?: return
        val context = context ?: return
        val window = window ?: return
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
        val shrink = minOf(1f, photo.bitmap.width.toFloat() / photo.width / scale)
        val tile = Tile(
            look.placement, region,
            (seen.width * shrink).roundToInt().coerceAtLeast(1), (seen.height * shrink).roundToInt().coerceAtLeast(1),
            scale * shrink, look.frame,
        )
        context.use(window)
        prepare(look, renderer)
        renderer.draw(look.edits, tile, look.marked, look.showsDepth)
        val place = Region(seen.left / width, seen.top / height, seen.width / width, seen.height / height)
        val (red, green, blue) = look.background
        val background = floatArrayOf(red, green, blue)
        renderer.show(width, height, place, background, photo.isWide, look.warnings)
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
        renderer.draw(look.edits, tile)
        renderer.showOnTop(height, area, loupe.corner, background, photo.isWide)
    }

    private val measure = Runnable {
        guarded {
            val look = last ?: return@guarded
            val renderer = renderer ?: return@guarded
            if (look.showsSurroundings || look.showsDepth || measured == look.edits to look.placement) return@guarded
            measured = look.edits to look.placement
            val scale = MEASURE_EDGE / maxOf(look.width, look.height)
            val width = (look.width * scale).roundToInt().coerceAtLeast(1)
            val height = (look.height * scale).roundToInt().coerceAtLeast(1)
            renderer.draw(look.edits, Tile(look.placement, Region.All, width, height, scale))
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

    private fun onThread(work: () -> Unit) {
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
