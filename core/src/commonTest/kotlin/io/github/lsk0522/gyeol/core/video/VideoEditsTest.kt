package io.github.lsk0522.gyeol.core.video

import io.github.lsk0522.gyeol.core.edit.Adjustment
import io.github.lsk0522.gyeol.core.edit.Adjustment.EXPOSURE
import io.github.lsk0522.gyeol.core.edit.Adjustment.WARP_VERTICAL
import io.github.lsk0522.gyeol.core.edit.Crop
import io.github.lsk0522.gyeol.core.edit.Curve
import io.github.lsk0522.gyeol.core.edit.CurvePoint
import io.github.lsk0522.gyeol.core.edit.Curves
import io.github.lsk0522.gyeol.core.edit.Edits
import io.github.lsk0522.gyeol.core.edit.LookChoice
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class VideoEditsTest {
    private val source = Source("content://media/1", 1920, 1080, 10 * SECOND, 30f)
    private val other = Source("content://media/2", 1080, 1920, 4 * SECOND + 123, 30f, hasSound = false, isHdr = true)
    private val video = VideoEdits(source)
    private fun bright(value: Int) = Edits().with(EXPOSURE, value)

    @Test
    fun aCutChangesNothingUntilAPieceIsChanged() {
        val cut = video.split(4 * SECOND)
        assertEquals(2, cut.clips.size)
        assertEquals(video.length, cut.length)
        assertEquals(1, cut.runs.size, "Both pieces should be read in one go")
        assertEquals(Moment(0, 4 * SECOND - 1), cut.at(4 * SECOND - 1))
        assertEquals(Moment(1, 4 * SECOND), cut.at(4 * SECOND))
        assertEquals(2, cut.withSpeed(1, 200).runs.size)
        assertEquals(2, cut.move(0, 1).runs.size)
    }

    @Test
    fun everyMomentOfTheResultHasOneOfTheSource() {
        var edits = video.split(2 * SECOND).split(5 * SECOND).withSpeed(1, 300).withSpeed(2, 50).add(other)
        edits = edits.move(3, 1)
        assertEquals(2 * SECOND + other.length + SECOND + 10 * SECOND, edits.length)
        assertEquals(listOf(0L, 2 * SECOND, 2 * SECOND + other.length, 3 * SECOND + other.length), edits.starts)
        var before = Moment(0, -1)
        for (time in 0 until edits.length step 9_973) {
            val now = edits.at(time)
            val clip = edits.clips[now.clip]
            assertTrue(now.sourceTime in clip.from until clip.to, "$time is $now")
            assertTrue(now.clip > before.clip || now.clip == before.clip && now.sourceTime > before.sourceTime, "$before, $now")
            before = now
        }
    }

    @Test
    fun manyCutsAtAnOddSpeedDoNotMoveTheEnd() {
        var edits = video.withSpeed(0, 70)
        val length = edits.length
        for (i in 1..20) edits = edits.split(length * i / 21)
        assertEquals(21, edits.clips.size)
        assertEquals(length, edits.length)
        assertEquals(1, edits.runs.size)
    }

    @Test
    fun aPieceCannotBeTooShortOrLeaveItsSource() {
        assertFalse(video.canSplit(50_000))
        assertEquals(video, video.split(50_000))
        assertEquals(0L..source.length, video.trim(0, from = -5).let { it.clips[0].from..it.clips[0].to })
        assertEquals(source.length, video.trim(0, to = 99 * SECOND).length)
        val short = video.trim(0, from = 9 * SECOND).trim(0, to = 0)
        assertEquals(9 * SECOND, short.clips[0].from)
        assertEquals(Clip.SHORTEST, short.length)
        assertEquals(source.length - Clip.SHORTEST, video.trim(0, from = 99 * SECOND).clips[0].from)
        // The end of a file seldom lies on a whole millisecond, and must not get lost.
        assertEquals(other.length, VideoEdits(other).trim(0, from = SECOND).clips[0].to)
    }

    @Test
    fun theLastPieceStays() {
        assertEquals(video, video.remove(0))
        val twice = video.duplicate(0)
        assertEquals(2 * video.length, twice.length)
        assertEquals(video, twice.remove(1))
    }

    @Test
    fun colorsBelongToAPieceAndTheCropToTheFile() {
        val crop = Crop(width = 0.5f)
        val edits = video.split(4 * SECOND).add(other).with(0, bright(50).with(crop).with(WARP_VERTICAL, 9))
        assertEquals(listOf(50, 0, 0), edits.clips.map { it.edits[EXPOSURE] })
        assertEquals(listOf(crop, crop, Crop()), edits.clips.map { it.edits.crop })
        assertEquals(listOf(9, 9, 0), edits.clips.map { it.edits[WARP_VERTICAL] })
        assertEquals(960 to 1080, edits.size)

        val everywhere = edits.withLookEverywhere(0)
        assertEquals(listOf(50, 50, 50), everywhere.clips.map { it.edits[EXPOSURE] })
        assertEquals(listOf(crop, crop, Crop()), everywhere.clips.map { it.edits.crop })
        // The same file once more must not change its shape.
        assertEquals(crop, edits.add(source).clips.last().edits.crop)
    }

    @Test
    fun betweenKeysTheLookChangesSmoothly() {
        var edits = video.toggleKey(2 * SECOND).toggleKey(6 * SECOND)
        assertTrue(edits.hasKeyAt(2 * SECOND + 10_000))
        assertFalse(edits.hasKeyAt(3 * SECOND))
        edits = edits.with(6 * SECOND, bright(100))
        assertEquals(listOf(0, 0, 50, 100, 100), listOf(0L, 2L, 4L, 6L, 9L).map { edits.editsAt(it * SECOND)[EXPOSURE] })
        // Moving a slider where there is no key makes one.
        edits = edits.with(4 * SECOND, bright(-20))
        assertEquals(3, edits.clips[0].keys.size)
        assertEquals(-20, edits.editsAt(4 * SECOND)[EXPOSURE])

        val cut = edits.split(5 * SECOND)
        for (time in 0 until video.length step 77_000) assertEquals(edits.editsAt(time), cut.editsAt(time), "at $time")

        edits = edits.toggleKey(4 * SECOND).toggleKey(2 * SECOND).toggleKey(6 * SECOND)
        assertEquals(emptyList(), edits.clips[0].keys)
        assertEquals(100, edits.editsAt(0)[EXPOSURE], "The last key leaves its look behind")
    }

    @Test
    fun aCropMovesNoKeys() {
        val crop = Crop(height = 0.5f)
        val edits = video.toggleKey(SECOND).toggleKey(3 * SECOND).with(3 * SECOND, bright(40)).let {
            it.with(3 * SECOND, it.editsAt(3 * SECOND).with(crop))
        }
        assertEquals(listOf(0, 40), edits.clips[0].keys.map { it.edits[EXPOSURE] })
        assertTrue(edits.clips[0].keys.all { it.edits.crop == crop })
    }

    @Test
    fun whatCannotBeBlendedChangesInTheMiddle() {
        val a = Edits().with(Adjustment.GRADE_ALL_HUE to 350, Adjustment.GRADE_ALL_STRENGTH to 20)
            .withFilter(LookChoice("warm", 60)).with(Curves(all = Curve(listOf(CurvePoint(0, 40), CurvePoint(255, 255)))))
        val b = Edits().with(Adjustment.GRADE_ALL_HUE to 20, Adjustment.GRADE_ALL_STRENGTH to 40, Adjustment.MONO to 1)
        val middle = blend(a, b, 0.5f)
        assertEquals(5, middle[Adjustment.GRADE_ALL_HUE], "The short way goes through red")
        assertEquals(LookChoice("warm", 30), middle.filter)
        assertEquals(1, middle[Adjustment.MONO])
        assertTrue(abs(middle.curves.all(0f) * 255 - 20) <= 1)
        assertEquals(a, blend(a, b, 0f))
        assertEquals(b, blend(a, b, 1f))
        assertEquals(20, blend(Edits(), b, 0.1f)[Adjustment.GRADE_ALL_HUE], "No detour from a hue that was never seen")
    }

    @Test
    fun savedVideosComeBack() {
        val edits = video.split(4 * SECOND).toggleKey(SECOND).with(SECOND, bright(30)).add(other)
            .withSpeed(1, 50).withSound(1, ClipSound(150, true, 40, 10, 5))
        assertEquals(edits, VideoEdits.decode(edits.encode()))
        assertEquals(edits, VideoEdits.decode(edits.encode() + "\nfuture\t1"))
        assertNull(VideoEdits.decode(""))
        assertNull(VideoEdits.decode("clip\t0\t0\t5\t100\t100,0,0,0,0\t"))
        assertNull(VideoEdits.decode("exposure=10"))
    }

    @Test
    fun stepsCanBeTakenBack() {
        var steps = Steps(video).change(video.withSpeed(0, 150)).change(video.withSpeed(0, 200)).commit()
        assertEquals(200, steps.current.clips[0].speed)
        steps = steps.undo()
        assertEquals(video, steps.current)
        assertFalse(steps.canUndo)
        assertEquals(200, steps.redo().current.clips[0].speed)
        assertFalse(steps.change(video.duplicate(0)).commit().canRedo)
    }

    @Test
    fun aSavedVideoIsNeverLargerThanItsSource() {
        val small = ExportOptions(VideoSize.UHD)
        assertEquals(1920 to 1080, small.savedSize(1920, 1080))
        assertEquals(1280 to 720, ExportOptions(VideoSize.HD).savedSize(3840, 2160))
        assertEquals(1080 to 1920, ExportOptions(VideoSize.FULL_HD).savedSize(1215, 2160))
        assertEquals(1214 to 2160, ExportOptions().savedSize(1215, 2161))
        // Nothing is offered that would leave the video as large as it is.
        assertEquals(listOf(VideoSize.ORIGINAL, VideoSize.HD), VideoSize.choicesFor(1920, 1080))
        assertEquals(listOf(VideoSize.ORIGINAL, VideoSize.FULL_HD, VideoSize.HD), VideoSize.choicesFor(2160, 3840))
        assertEquals(listOf(VideoSize.ORIGINAL), VideoSize.choicesFor(640, 360))
        assertEquals(30f, ExportOptions(rate = VideoRate.SIXTY).savedRate(30f))
        assertEquals(24f, ExportOptions(rate = VideoRate.FILM).savedRate(60f))
        val high = ExportOptions().bitsPerSecond(3840, 2160, 30f)
        assertTrue(high in 40_000_000..60_000_000, "$high")
        assertTrue(ExportOptions(format = VideoFormat.H265).bitsPerSecond(3840, 2160, 30f) < high)
    }
}
