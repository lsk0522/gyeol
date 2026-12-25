package io.github.lsk0522.gyeol.video

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.opengl.GLES11Ext
import android.opengl.GLES30
import android.os.Handler
import android.os.Looper
import android.view.Surface
import androidx.compose.ui.geometry.Rect
import io.github.lsk0522.gyeol.core.edit.ColorCube
import io.github.lsk0522.gyeol.core.edit.placement
import io.github.lsk0522.gyeol.core.video.VideoEdits
import io.github.lsk0522.gyeol.edit.Look
import io.github.lsk0522.gyeol.edit.Moving
import io.github.lsk0522.gyeol.edit.PhotoRenderer
import io.github.lsk0522.gyeol.edit.Preview
import io.github.lsk0522.gyeol.edit.Region
import io.github.lsk0522.gyeol.edit.Tile
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CompletableDeferred

/**
 * Draws the frames of a player to the screen with their edits.
 *
 * @param start what is played
 * @param transferOf how brightness is stored in a file
 * @param onSurface gets the surface that the player has to draw to, on the main thread
 * @param onFrame told on the main thread which frame can be seen now
 */
class VideoPreview(
    private val resources: Resources,
    private val colorFiles: (String) -> ColorCube?,
    start: VideoEdits,
    private val transferOf: (String) -> Transfer,
    private val onSurface: (Surface) -> Unit,
    private val onFrame: (Frame) -> Unit,
) : Preview("video preview") {
    private val main = Handler(Looper.getMainLooper())
    val finder = FrameFinder()

    /** What is played. Every frame is drawn with the look that belongs to it here. */
    @Volatile
    var edits: VideoEdits = start
        private set

    /** Where the screen is split between the original on the left and the result on the right, from 0 to 1. */
    @Volatile
    private var split: Float? = null

    /** When the frames on their way from the decoder are shown in their file, by when they are due on the screen. */
    private val due = ConcurrentHashMap<Long, Long>()

    // Everything below belongs to the thread.
    private var drawer: FrameDrawer? = null
    private var texture = 0
    private var frames: SurfaceTexture? = null
    private var surface: Surface? = null
    private var frame: Frame? = null
    private val stills = mutableListOf<Pair<Int, CompletableDeferred<Bitmap?>>>()

    override val fineness: Float
        get() = frame?.let { drawer!!.width.toFloat() / edits.sources[edits.clips[it.moment.clip].source].width } ?: 1f

    init {
        begin()
    }

    override fun prepare(): PhotoRenderer {
        val made = FrameDrawer(resources, colorFiles).also { drawer = it }
        texture = IntArray(1).also { GLES30.glGenTextures(1, it, 0) }[0]
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, texture)
        for (side in intArrayOf(GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_TEXTURE_WRAP_T)) {
            GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, side, GLES30.GL_CLAMP_TO_EDGE)
        }
        for (filter in intArrayOf(GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_TEXTURE_MAG_FILTER)) {
            GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, filter, GLES30.GL_LINEAR)
        }
        val source = SurfaceTexture(texture).also { frames = it }
        source.setOnFrameAvailableListener({ onThread(::take) }, handler)
        val surface = Surface(source).also { surface = it }
        main.post { onSurface(surface) }
        return made.renderer
    }

    /** Called by the player for each frame that it lets go. */
    fun announce(sourceTime: Long, dueAt: Long) {
        // Frames that the screen skipped are never asked for.
        if (due.size > 60) due.keys.sorted().take(30).forEach(due::remove)
        due[dueAt] = sourceTime
    }

    private fun take() {
        val frames = frames ?: return
        val drawer = drawer ?: return
        // This also binds it.
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        frames.updateTexImage()
        val sourceTime = timeOf(frames.timestamp) ?: return
        val edits = edits
        val found = finder.find(edits, sourceTime)
        if (found.run != frame?.run) drawer.forgetPast()
        frame = found
        val source = edits.sources[found.run.source]
        val scale = minOf(1f, LONGEST / maxOf(source.width, source.height))
        val turn = FloatArray(16).also(frames::getTransformMatrix)
        drawer.load(
            texture, true, turn, transferOf(source.uri),
            (source.width * scale).roundToInt().coerceAtLeast(1), (source.height * scale).roundToInt().coerceAtLeast(1),
            found.time,
        )
        redraw()
        stills.forEach { (edge, result) -> result.complete(drawer.still(edge)) }
        stills.clear()
        main.post { onFrame(found) }
    }

    /** Some phones round the time on the way through the decoder. */
    private fun timeOf(dueAt: Long): Long? =
        due.remove(dueAt) ?: due.keys.minByOrNull { abs(it - dueAt) }?.let(due::remove)

    /** Uses other edits from now on. The frame that is shown gets them at once. */
    fun update(edits: VideoEdits) {
        if (edits == this.edits) return
        onThread {
            val before = this.edits
            this.edits = edits
            // After a cut the same frame has another place.
            val kept = frame?.let { old ->
                val source = before.sources[old.run.source]
                if (edits.runs == before.runs) old.copy(moment = edits.at(old.run, old.time))
                else edits.runs.find { edits.sources[it.source] == source && old.moment.sourceTime in it.from until it.to }
                    ?.let { run ->
                        val time = run.start + (old.moment.sourceTime - run.from) * 100 / run.speed
                        Frame(run, edits.at(run, time), time)
                    }
            }
            // When its piece is gone, what is on the screen stays until the player brings the next frame.
            frame = kept
            if (kept != null) redraw()
        }
    }

    /** Shows the original up to [at], from 0 on the left to 1. Null shows only the result. */
    fun splitAt(at: Float?) {
        if (at == split) return
        split = at
        onThread(::redraw)
    }

    /** The unedited frame that is shown, with its longer side at most [edge]. Waits for the first one. */
    suspend fun still(edge: Int): Bitmap? {
        val result = CompletableDeferred<Bitmap?>()
        onThread { if (frame == null) stills += edge to result else result.complete(drawer?.still(edge)) }
        return result.await()
    }

    override fun arranged(look: Look): Look? {
        val frame = frame ?: return null
        if (look.moving == Moving.FIXED) return look
        val clip = edits.clips[frame.moment.clip]
        val source = edits.sources[clip.source]
        val own = clip.editsAt(frame.moment.sourceTime)
        val shown = if (look.moving == Moving.ORIGINAL) own.framing() else own
        // Where the crop is chosen, everything is arranged around the one file that is cropped.
        if (look.showsSurroundings) return look.copy(edits = shown)
        val size = own.crop.resultSize(source.width, source.height)
        val place = fitted(size, edits.size)
        val area = Rect(
            look.area.left + place.left * look.area.width, look.area.top + place.top * look.area.height,
            look.area.left + (place.left + place.width) * look.area.width,
            look.area.top + (place.top + place.height) * look.area.height,
        )
        return look.copy(
            edits = shown, placement = own.placement(source.width, source.height),
            width = size.first, height = size.second, area = area,
        )
    }

    override fun draw(renderer: PhotoRenderer, look: Look, tile: Tile) = drawer!!.draw(look.edits, tile)

    override fun decorate(renderer: PhotoRenderer, look: Look, whole: Rect, tile: Tile, place: Region) {
        // The black bars next to a clip of another shape are part of the video.
        val bars = listOf(
            Rect(whole.left, whole.top, look.area.left, whole.bottom), Rect(look.area.right, whole.top, whole.right, whole.bottom),
            Rect(whole.left, whole.top, whole.right, look.area.top), Rect(whole.left, look.area.bottom, whole.right, whole.bottom),
        )
        if (!look.showsSurroundings) bars.filter { it.width >= 1 && it.height >= 1 }.forEach { bar ->
            within(bar) {
                GLES30.glClearColor(0f, 0f, 0f, 1f)
                GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
            }
        }
        val split = split ?: return
        val left = Rect(look.area.left, look.area.top, whole.left + split * whole.width, look.area.bottom)
        if (left.width < 1) return
        draw(renderer, look.copy(edits = look.edits.framing()), tile)
        val (red, green, blue) = look.background
        within(left) { renderer.show(width, height, place, floatArrayOf(red, green, blue), false, false) }
    }

    /** Leaves everything outside of [area] as it is. */
    private inline fun within(area: Rect, work: () -> Unit) {
        GLES30.glEnable(GLES30.GL_SCISSOR_TEST)
        val left = area.left.roundToInt()
        val bottom = area.bottom.roundToInt()
        GLES30.glScissor(left, height - bottom, area.right.roundToInt() - left, bottom - area.top.roundToInt())
        work()
        GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
    }

    override fun discard() {
        stills.forEach { it.second.complete(null) }
        frames?.setOnFrameAvailableListener(null)
        surface?.release()
        frames?.release()
        drawer?.forget()
        // A frame that came in the meantime finds nothing to go to.
        frames = null
        drawer = null
    }

    private companion object {
        /** Sharper than any phone can show a whole video. */
        const val LONGEST = 1920f
    }
}
