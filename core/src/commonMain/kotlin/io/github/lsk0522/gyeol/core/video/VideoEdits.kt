package io.github.lsk0522.gyeol.core.video

import io.github.lsk0522.gyeol.core.edit.Adjustment
import io.github.lsk0522.gyeol.core.edit.Edits

/**
 * Pieces that follow each other in one source at one speed.
 *
 * They are read in one go, so cutting a video in two leaves no gap in the picture or the sound.
 *
 * @property start when it begins in the result
 */
data class Run(val clips: IntRange, val source: Int, val from: Long, val to: Long, val speed: Int, val start: Long) {
    val length: Long get() = (to - from) * 100 / speed
    val end: Long get() = start + length

    /** @param time in the result */
    fun sourceTime(time: Long): Long = (from + (time - start) * speed / 100).coerceIn(from, to - 1)
}

/** A moment of the result: which clip is shown, and what of its source. */
data class Moment(val clip: Int, val sourceTime: Long)

/**
 * Everything done to a video: which pieces of which files are shown in what order, and how each looks and sounds.
 *
 * Times are those of the result unless they are said to be of a source.
 */
data class VideoEdits(val sources: List<Source>, val clips: List<Clip>) {
    init {
        require(clips.isNotEmpty()) { "A video needs a clip" }
        require(clips.all { it.source in sources.indices && it.from < it.to }) { "Not possible: $clips" }
    }

    constructor(source: Source) : this(listOf(source), listOf(Clip(0, 0, source.length)))

    val runs: List<Run> by lazy {
        val runs = mutableListOf<Run>()
        clips.forEachIndexed { i, clip ->
            val last = runs.lastOrNull()
            if (last != null && last.source == clip.source && last.to == clip.from && last.speed == clip.speed) {
                runs[runs.lastIndex] = last.copy(clips = last.clips.first..i, to = clip.to)
            } else {
                runs += Run(i..i, clip.source, clip.from, clip.to, clip.speed, last?.end ?: 0)
            }
        }
        runs
    }

    /** When each clip begins. */
    val starts: List<Long> by lazy {
        runs.flatMap { run -> run.clips.map { run.start + (clips[it].from - run.from) * 100 / run.speed } }
    }

    val length: Long get() = runs.last().end

    fun endOf(clip: Int): Long = starts.getOrNull(clip + 1) ?: length

    fun at(time: Long): Moment {
        val inside = time.coerceIn(0, length - 1)
        return runs.last { it.start <= inside }.let { at(it, inside) }
    }

    /** Like [at] for a frame that is known to belong to [run], whose time may be a little off at the ends. */
    fun at(run: Run, time: Long): Moment {
        val there = run.sourceTime(time)
        return Moment(run.clips.last { it == run.clips.first || clips[it].from <= there }, there)
    }

    /** When a moment is seen, after the clips have changed around it. */
    fun timeOf(moment: Moment): Long {
        val clip = clips[moment.clip.coerceIn(clips.indices)]
        val inside = (moment.sourceTime - clip.from).coerceIn(0, clip.to - clip.from - 1)
        return starts[moment.clip.coerceIn(clips.indices)] + inside * 100 / clip.speed
    }

    fun clipAt(time: Long): Clip = clips[at(time).clip]

    fun editsAt(time: Long): Edits = at(time).let { clips[it.clip].editsAt(it.sourceTime) }

    /** The size of the result in pixels. The first clip decides, and the others are fitted into it. */
    val size: Pair<Int, Int> get() = sizeOf(clips.first())

    fun sizeOf(clip: Clip): Pair<Int, Int> =
        sources[clip.source].let { clip.editsAt(clip.from).crop.resultSize(it.width, it.height) }

    val hasSound: Boolean
        get() = clips.any { sources[it.source].hasSound && !it.sound.isMuted && it.sound.volume > 0 }

    private fun with(clip: Int, change: (Clip) -> Clip): VideoEdits =
        copy(clips = clips.mapIndexed { i, it -> if (i == clip) change(it) else it })

    /**
     * Gives the moment another look.
     *
     * Colours change in this clip only, or at this moment when it has keys. The crop and everything else that moves
     * places belongs to the whole file: otherwise the picture would jump, or change its shape, at each cut.
     */
    fun with(time: Long, edits: Edits): VideoEdits {
        val moment = at(time)
        val clip = clips[moment.clip]
        val framing = edits.framing()
        val changed = with(moment.clip) {
            if (it.keys.isEmpty()) it.copy(edits = edits) else it.withKey(Key(moment.sourceTime, edits))
        }
        if (framing == editsAt(time).framing()) return changed
        return changed.copy(
            clips = changed.clips.map { if (it.source == clip.source) it.mapEdits { old -> old.framedLike(framing) } else it },
        )
    }

    fun hasKeyAt(time: Long): Boolean = at(time).let { clips[it.clip].keyNear(it.sourceTime) != null }

    /** Puts a key at this moment, or takes away the one that is there. */
    fun toggleKey(time: Long): VideoEdits {
        val moment = at(time)
        return with(moment.clip) { clip ->
            clip.keyNear(moment.sourceTime)?.let(clip::withoutKey)
                ?: clip.withKey(Key(moment.sourceTime, clip.editsAt(moment.sourceTime)))
        }
    }

    fun withoutKeys(clip: Int): VideoEdits = with(clip) { it.copy(edits = it.editsAt(it.from), keys = emptyList()) }

    /** Every other clip gets the colours of the moment. How each is cropped stays. */
    fun withLookEverywhere(time: Long): VideoEdits {
        val moment = at(time)
        val look = editsAt(time)
        return copy(
            clips = clips.mapIndexed { i, clip ->
                if (i == moment.clip) clip
                else clip.copy(edits = look.framedLike(clip.editsAt(clip.from).framing()), keys = emptyList())
            },
        )
    }

    fun canSplit(time: Long): Boolean = splitPoint(time) != null

    /** Cuts the clip at [time] in two. Nothing is seen or heard of it until one of them is changed. */
    fun split(time: Long): VideoEdits {
        val (index, at) = splitPoint(time) ?: return this
        val clip = clips[index]
        // Both sides need the look they had at the cut.
        val whole = if (clip.keys.isEmpty()) clip else clip.withKey(Key(at, clip.editsAt(at)))
        val left = whole.copy(to = at, keys = whole.keys.filter { it.at <= at }, sound = clip.sound.copy(fadeOut = 0))
        val right = whole.copy(from = at, keys = whole.keys.filter { it.at >= at }, sound = clip.sound.copy(fadeIn = 0))
        return copy(clips = clips.take(index) + left + right + clips.drop(index + 1))
    }

    private fun splitPoint(time: Long): Moment? {
        val moment = at(time)
        val clip = clips[moment.clip]
        val point = moment.copy(sourceTime = snapped(moment.sourceTime))
        return point.takeIf { it.sourceTime - clip.from >= Clip.SHORTEST && clip.to - it.sourceTime >= Clip.SHORTEST }
    }

    /** Moves the ends of a clip, both given as times of its source. */
    fun trim(clip: Int, from: Long = clips[clip].from, to: Long = clips[clip].to): VideoEdits = with(clip) {
        val length = sources[it.source].length
        val shortest = minOf(Clip.SHORTEST, length)
        val end = if (to >= length) length else snapped(to).coerceAtLeast(shortest)
        // The end that did not move stays where it is.
        if (from != it.from) it.copy(from = snapped(from).coerceIn(0, end - shortest), to = end)
        else it.copy(to = maxOf(end, it.from + shortest))
    }

    fun duplicate(clip: Int): VideoEdits = copy(clips = clips.take(clip + 1) + clips.drop(clip))

    val canRemove: Boolean get() = clips.size > 1

    fun remove(clip: Int): VideoEdits =
        if (canRemove) copy(clips = clips.filterIndexed { i, _ -> i != clip }) else this

    fun move(clip: Int, to: Int): VideoEdits =
        copy(clips = clips.toMutableList().apply { add(to.coerceIn(0, lastIndex), removeAt(clip)) })

    fun add(source: Source): VideoEdits {
        val known = sources.indexOfFirst { it.uri == source.uri }
        val all = if (known >= 0) sources else sources + source
        val index = if (known >= 0) known else sources.size
        val framing = clips.find { it.source == index }?.let { it.editsAt(it.from).framing() } ?: Edits()
        return VideoEdits(all, clips + Clip(index, 0, all[index].length, framing))
    }

    fun withSpeed(clip: Int, percent: Int): VideoEdits =
        with(clip) { it.copy(speed = percent.coerceIn(Clip.Speeds)) }

    fun withSound(clip: Int, sound: ClipSound): VideoEdits = with(clip) { it.copy(sound = sound) }

    val isUnchanged: Boolean
        get() = clips.size == 1 && clips[0].let { clip ->
            clip.from == 0L && clip.to == sources[clip.source].length && clip.speed == 100 && clip.sound.isUnchanged &&
                clip.edits.isUnchanged && clip.keys.all { it.edits.isUnchanged }
        }

    /** Text that [decode] reads back. */
    fun encode(): String = buildList {
        sources.forEach {
            add(listOf(SOURCE, it.uri, it.width, it.height, it.length, it.frameRate, it.hasSound, it.isHdr).joinToString("\t"))
        }
        clips.forEach { clip ->
            add(listOf(CLIP, clip.source, clip.from, clip.to, clip.speed, clip.sound.encode(), clip.edits.encode()).joinToString("\t"))
            clip.keys.forEach { add(listOf(KEY, it.at, it.edits.encode()).joinToString("\t")) }
        }
    }.joinToString("\n")

    companion object {
        private const val SOURCE = "source"
        private const val CLIP = "clip"
        private const val KEY = "key"

        /** Cuts lie on whole milliseconds, because not every player knows anything finer. */
        private fun snapped(time: Long): Long = time / 1000 * 1000

        /** Null when [text] is something else. */
        fun decode(text: String): VideoEdits? {
            val sources = mutableListOf<Source>()
            val clips = mutableListOf<Clip>()
            for (line in text.split("\n")) {
                val parts = line.split("\t")
                when (parts[0]) {
                    SOURCE -> sources += sourceOf(parts) ?: return null
                    CLIP -> clips += clipOf(parts) ?: return null
                    KEY -> {
                        val at = parts.getOrNull(1)?.toLongOrNull() ?: return null
                        val clip = clips.removeLastOrNull() ?: return null
                        clips += clip.copy(keys = (clip.keys + Key(at, Edits.decode(parts.getOrElse(2) { "" }))).sortedBy { it.at })
                    }
                    // Written by a newer version.
                    else -> Unit
                }
            }
            if (clips.isEmpty() || clips.any { it.source !in sources.indices || it.from < 0 || it.from >= it.to }) return null
            return VideoEdits(sources, clips)
        }

        private fun sourceOf(parts: List<String>): Source? {
            if (parts.size < 7) return null
            return Source(
                uri = parts[1],
                width = parts[2].toIntOrNull()?.takeIf { it > 0 } ?: return null,
                height = parts[3].toIntOrNull()?.takeIf { it > 0 } ?: return null,
                length = parts[4].toLongOrNull()?.takeIf { it > 0 } ?: return null,
                frameRate = parts[5].toFloatOrNull() ?: 0f,
                hasSound = parts[6] == "true",
                isHdr = parts.getOrNull(7) == "true",
            )
        }

        private fun clipOf(parts: List<String>): Clip? {
            if (parts.size < 7) return null
            return Clip(
                source = parts[1].toIntOrNull() ?: return null,
                from = parts[2].toLongOrNull() ?: return null,
                to = parts[3].toLongOrNull() ?: return null,
                speed = parts[4].toIntOrNull()?.coerceIn(Clip.Speeds) ?: return null,
                sound = ClipSound.decode(parts[5]) ?: return null,
                edits = Edits.decode(parts[6]),
            )
        }
    }
}

/** These colours with the crop, the perspective and the lens of [framing]. */
internal fun Edits.framedLike(framing: Edits): Edits =
    framing.changed.filter { it in Framing }.fold(reset(Framing)) { edits, it -> edits.with(it, framing[it]) }.with(framing.crop)

private val Framing = Adjustment.entries.filter { it in Adjustment.WARP_VERTICAL..Adjustment.ABERRATION_BLUE }
