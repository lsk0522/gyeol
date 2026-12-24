package io.github.lsk0522.gyeol.video

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.retain.RetainObserver
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import io.github.lsk0522.gyeol.auto.AutoTools
import io.github.lsk0522.gyeol.auto.shrunk
import io.github.lsk0522.gyeol.auto.toPicture
import io.github.lsk0522.gyeol.core.auto.AutoSettings
import io.github.lsk0522.gyeol.core.auto.Choice
import io.github.lsk0522.gyeol.core.auto.Measures
import io.github.lsk0522.gyeol.core.auto.Plan
import io.github.lsk0522.gyeol.core.auto.Style
import io.github.lsk0522.gyeol.core.video.ClipSound
import io.github.lsk0522.gyeol.core.video.ExportOptions
import io.github.lsk0522.gyeol.core.video.Glimpse
import io.github.lsk0522.gyeol.core.video.SECOND
import io.github.lsk0522.gyeol.core.video.Scene
import io.github.lsk0522.gyeol.core.video.SceneFinder
import io.github.lsk0522.gyeol.core.video.Source
import io.github.lsk0522.gyeol.core.video.Still
import io.github.lsk0522.gyeol.core.video.VideoChoice
import io.github.lsk0522.gyeol.core.video.VideoEdits
import io.github.lsk0522.gyeol.core.video.corrected
import io.github.lsk0522.gyeol.edit.GlException
import io.github.lsk0522.gyeol.library.EditablePhoto
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the user decided about a video, to come back to it later. */
data class VideoAutoMemory(val choice: VideoChoice? = null, val isSilent: Boolean = false, val wasApplied: Boolean = false) {
    fun encode(): List<String> = listOf(
        isSilent.toString(), wasApplied.toString(), choice?.isSameEverywhere.toString(),
    ) + choice?.scenes.orEmpty().map { it.encode() }

    companion object {
        fun decode(parts: List<String>): VideoAutoMemory {
            val scenes = parts.drop(3).map(Choice::decode)
            return VideoAutoMemory(
                if (scenes.isEmpty()) null else VideoChoice(scenes, parts[2].toBoolean()), parts[0].toBoolean(), parts[1].toBoolean(),
            )
        }
    }
}

/** One video that is corrected automatically, scene by scene. It stays while the screen is turned. */
@Stable
class VideoAutoSession(
    private val context: Context,
    private val tools: AutoTools,
    private val videos: VideoTools,
    val uri: Uri,
    private val settings: AutoSettings,
    start: VideoAutoMemory,
) : RetainObserver {
    private val scope: CoroutineScope = MainScope()

    var memory by mutableStateOf(start)
        private set

    var source by mutableStateOf<Source?>(null)
        private set

    /** How much of the video has been looked at, from 0 to 1. */
    var progress by mutableFloatStateOf(0f)
        private set

    /** Null until all of it has been looked at. */
    var scenes by mutableStateOf<List<Scene>?>(null)
        private set
    private var stills by mutableStateOf<List<EditablePhoto>>(emptyList())
    var player by mutableStateOf<VideoPlayer?>(null)
        private set
    var isUnreadable by mutableStateOf(false)
        private set

    /** The first frame, until the player shows something. */
    var first by mutableStateOf<Bitmap?>(null)
        private set

    val choice: VideoChoice? by derivedStateOf {
        scenes?.let { all -> memory.choice?.takeIf { it.scenes.size == all.size } ?: VideoChoice(all.map { Choice(style = settings.style.takeIf { settings.appliesAtOnce }) }) }
    }
    val plans: List<Plan>? by derivedStateOf {
        val choice = choice
        scenes?.mapIndexed { i, scene -> scene.plan(choice!!.scenes[i], settings) }
    }

    /** The video as it will be saved. */
    val edits: VideoEdits? by derivedStateOf {
        val source = source
        val scenes = scenes
        val plans = plans
        if (source == null) return@derivedStateOf null
        val seen = if (scenes == null || plans == null) VideoEdits(source) else corrected(source, scenes, plans)
        if (memory.isSilent) seen.copy(clips = seen.clips.map { it.copy(sound = ClipSound(isMuted = true)) }) else seen
    }

    /** The scene that is seen, by its place. */
    val scene: Int by derivedStateOf {
        val time = player?.position ?: 0
        scenes?.indexOfLast { it.from <= time }?.coerceAtLeast(0) ?: 0
    }

    /** Small pictures of the styles for [scene]. */
    var samples by mutableStateOf<Map<Style, Bitmap>>(emptyMap())
        private set

    init {
        scope.launch {
            context.contentResolver.keepReadable(uri)
            val opened = videos.files.open(uri)
            if (opened == null) {
                isUnreadable = true
                return@launch
            }
            source = opened
            first = videos.files.frame(opened, 0, FIRST_EDGE)
            player = VideoPlayer(context, tools.editor.colorFiles::cube, videos.files, VideoEdits(opened), scope)
            launch { snapshotFlow { edits }.filterNotNull().conflate().collect { player?.update(it) } }
            launch { drawSamples() }
            try {
                read(opened)
            } catch (e: IOException) {
                Log.w("Gyeol", "Could not look at $uri", e)
                isUnreadable = true
            }
        }
    }

    /** Looks for cuts first, and then closely at one frame of each scene. */
    private suspend fun read(source: Source) {
        val frame = (SECOND / if (source.frameRate > 0) source.frameRate else 30f).toLong()
        val reader = withContext(Dispatchers.IO) { videos.files.look(source.uri) }
        try {
            val small = mutableListOf<Still>()
            val cuts = withContext(Dispatchers.IO) {
                fun look(time: Long) =
                    reader.frame(source, time, SceneFinder.EDGE, isExact = true)?.let { Still(time, it.toPicture(SceneFinder.EDGE)) }
                val times = SceneFinder.times(source.length)
                times.forEachIndexed { i, time ->
                    currentCoroutineContext().ensureActive()
                    look(time)?.let(small::add)
                    progress = LOOKED * (i + 1) / times.size
                }
                SceneFinder.cuts(small, frame, source.length, ::look)
            }
            val ends = cuts + source.length
            val found = mutableListOf<Scene>()
            val pictures = mutableListOf<EditablePhoto>()
            (listOf(0L) + cuts).zip(ends).forEachIndexed { i, (from, to) ->
                val middle = (from + to) / 2
                val still = withContext(Dispatchers.IO) { reader.frame(source, middle, Int.MAX_VALUE, isExact = true) }
                    ?: throw IOException("No frame at $middle")
                val photo = EditablePhoto(still, source.width, source.height)
                val facts = tools.reader.read(photo, settings.usesAi)
                // How bright a face is can only be told where it was found.
                val seen = if (facts.faces.isNotEmpty()) emptyList() else small.filter { it.time in from until to }
                val glimpses = withContext(Dispatchers.Default) {
                    seen.map { Glimpse(it.time, Measures.of(it.picture, emptyList(), emptyList())) }
                }
                found += Scene(from, to, middle, facts, glimpses)
                pictures += withContext(Dispatchers.Default) { photo.shrunk(SAMPLE_EDGE) }
                progress = LOOKED + (1 - LOOKED) * (i + 1) / ends.size
            }
            stills = pictures
            scenes = found
        } finally {
            reader.close()
        }
    }

    private suspend fun drawSamples() {
        // The strength is left out, or the pictures would keep changing under the finger.
        snapshotFlow {
            val scene = scene
            val choice = choice?.scenes?.get(scene)?.copy(style = null, strength = null)
            if (choice == null) null else scenes!![scene].plan(choice, settings) to stills[scene]
        }.filterNotNull().collectLatest { (plan, photo) ->
            for (style in Style.entries) {
                try {
                    val sample = tools.render(photo, plan.edits(style, settings.currentTaste.strengthFor(style)))
                    samples = samples + (style to sample)
                } catch (e: GlException) {
                    Log.w("Gyeol", "Could not draw a sample", e)
                    return@collectLatest
                }
            }
        }
    }

    /** Changes the scene that is seen, and all others with it if the user wants that. */
    fun choose(next: Choice) {
        memory = memory.copy(choice = choice?.with(scene, next))
    }

    fun sameEverywhere(isOn: Boolean) {
        val plan = plans?.get(scene) ?: return
        memory = memory.copy(choice = choice?.sameEverywhere(isOn, plan.style, plan.strength))
    }

    fun reset() {
        memory = memory.copy(choice = null)
    }

    fun setSilent(isSilent: Boolean) {
        memory = memory.copy(isSilent = isSilent)
    }

    fun goTo(scene: Int) {
        scenes?.get(scene)?.let { player?.seek(it.still) }
    }

    /** @param onSaving gets the plan of the longest scene, which says most about what the user likes */
    fun save(options: ExportOptions, isAutomatic: Boolean, onSaving: (Plan) -> Unit = {}) {
        val edits = edits ?: return
        val scenes = scenes ?: return
        val plans = plans ?: return
        if (isAutomatic) memory = memory.copy(wasApplied = true)
        val longest = scenes.indices.maxBy { scenes[it].to - scenes[it].from }
        onSaving(plans[longest])
        scope.launch {
            val picture = try {
                tools.render(stills[longest], plans[longest].edits)
            } catch (e: GlException) {
                Log.w("Gyeol", "Could not draw a picture", e)
                stills[longest].bitmap
            }
            player?.rest()
            videos.strips.rest()
            videos.saver.start(VideoJob(uri, edits, options), picture)
        }
    }

    override fun onRetained() = Unit
    override fun onEnteredComposition() = Unit
    override fun onExitedComposition() = Unit
    override fun onUnused() = close()
    override fun onRetired() = close()

    private fun close() {
        scope.cancel()
        player?.close()
    }

    private companion object {
        const val FIRST_EDGE = 1280
        const val SAMPLE_EDGE = 640

        /** How much of the work is looking for cuts. */
        const val LOOKED = 0.7f
    }
}
