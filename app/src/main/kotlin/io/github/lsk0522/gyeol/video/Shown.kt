package io.github.lsk0522.gyeol.video

import io.github.lsk0522.gyeol.core.edit.Edits
import io.github.lsk0522.gyeol.core.edit.placement
import io.github.lsk0522.gyeol.core.video.Moment
import io.github.lsk0522.gyeol.core.video.Run
import io.github.lsk0522.gyeol.core.video.Source
import io.github.lsk0522.gyeol.core.video.VideoEdits
import io.github.lsk0522.gyeol.edit.Region
import io.github.lsk0522.gyeol.edit.Tile
import kotlin.math.abs
import kotlin.math.roundToInt

/** The part of a picture of [canvas] pixels that one of [size] fills when it is made as large as fits. */
fun fitted(size: Pair<Int, Int>, canvas: Pair<Int, Int>): Region {
    val (width, height) = size
    val (across, down) = canvas
    val scale = minOf(across.toFloat() / width, down.toFloat() / height)
    // Whole pixels, or a bar as thin as a hair would show up at the side.
    val x = ((across - width * scale) / 2).roundToInt().toFloat() / across
    val y = ((down - height * scale) / 2).roundToInt().toFloat() / down
    return Region(x, y, 1 - 2 * x, 1 - 2 * y)
}

/** All of a frame of [source] as a tile that fills [place] of a picture of [canvas] pixels. */
fun tileOf(source: Source, edits: Edits, place: Region, canvas: Pair<Int, Int>): Tile {
    val (width, _) = edits.crop.resultSize(source.width, source.height)
    val across = (place.width * canvas.first).roundToInt().coerceAtLeast(1)
    val down = (place.height * canvas.second).roundToInt().coerceAtLeast(1)
    return Tile(edits.placement(source.width, source.height), Region.All, across, down, across.toFloat() / width)
}

/** The frame that was drawn last. @property time in the result */
data class Frame(val run: Run, val moment: Moment, val time: Long)

/**
 * Finds out where in the result a frame belongs.
 *
 * A player only tells the time in the file, and the same piece of a file can be there several times. The one that comes
 * closest after what was shown before is meant.
 */
class FrameFinder {
    @Volatile
    private var expected = 0L

    /** The next frame is the one at [time] in the result. */
    fun expect(time: Long) {
        expected = time
    }

    fun find(edits: VideoEdits, sourceTime: Long): Frame {
        fun timeIn(run: Run) = run.start + (sourceTime - run.from).coerceIn(0, run.to - run.from - 1) * 100 / run.speed
        val run = edits.runs.filter { sourceTime in it.from - LEEWAY until it.to + LEEWAY }
            .minByOrNull { abs(timeIn(it) - expected) }
            ?: edits.runs.last { it.start <= expected.coerceAtLeast(0) }
        val time = timeIn(run)
        expected = time
        return Frame(run, edits.at(run, time), time)
    }

    private companion object {
        /** A clip begins with the frame that was already there, a little before the cut. */
        const val LEEWAY = 60_000L
    }
}
