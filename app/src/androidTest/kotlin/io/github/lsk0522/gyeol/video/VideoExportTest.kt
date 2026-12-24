package io.github.lsk0522.gyeol.video

import android.content.Context
import android.graphics.Color
import android.media.MediaFormat
import android.net.Uri
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.lsk0522.gyeol.core.edit.Adjustment
import io.github.lsk0522.gyeol.core.edit.Edits
import io.github.lsk0522.gyeol.core.video.ClipSound
import io.github.lsk0522.gyeol.core.video.ExportOptions
import io.github.lsk0522.gyeol.core.video.SECOND
import io.github.lsk0522.gyeol.core.video.Source
import io.github.lsk0522.gyeol.core.video.VideoEdits
import io.github.lsk0522.gyeol.core.video.VideoRate
import io.github.lsk0522.gyeol.core.video.VideoSize
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Saves films that it made itself and looks at every frame and sound of the results. */
@RunWith(AndroidJUnit4::class)
class VideoExportTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val folder = File(context.cacheDir, "video-test").apply { mkdirs() }
    private val files = VideoFiles(context)
    private val exporter = VideoExporter(context, { null }, files)

    @After
    fun tidyUp() {
        folder.deleteRecursively()
    }

    private fun open(file: File): Source = runBlocking { requireNotNull(files.open(Uri.fromFile(file))) }

    private fun export(edits: VideoEdits, options: ExportOptions = ExportOptions(), name: String = "out"): File {
        val target = File(folder, "$name.mp4")
        val began = System.nanoTime()
        runBlocking { exporter.write(edits, options, target) {} }
        Log.i("Gyeol", "Saved ${edits.length / 1000} ms as $name in ${(System.nanoTime() - began) / 1_000_000} ms")
        return target
    }

    /** A flash and a beep at the start of every second, on a grey that tells the second. */
    private fun clapper(seconds: Int, name: String = "in", width: Int = 320, height: Int = 240): Source {
        val file = File(folder, "$name.mp4")
        TestVideo.write(
            file, width, height, frames = seconds * 30, sound = { at -> if (at % 1 < BEEP) 0.5f else 0f },
        ) { frame -> if (frame % 30 < 3) Color.WHITE else Color.rgb(60, 60, 60) }
        return open(file)
    }

    /** When flashes begin in the picture, and beeps in the sound, in milliseconds. */
    private fun flashes(file: File): List<Long> = TestVideo.frames(file).zipWithNext()
        .filter { (a, b) -> a.brightness < 150 && b.brightness >= 150 }.map { it.second.time / 1000 }

    private fun beeps(file: File): List<Long> {
        val loud = TestVideo.loudness(file).map { it > 0.1f }
        // A tone swings through zero, so only a longer silence ends it. The one at the very start has no flash to compare.
        return loud.indices.filter { at -> at > 200 && loud[at] && (at - 25 until at).none { loud[it] } }.map { it.toLong() }
    }

    private fun assertInStep(file: File, times: Int) {
        val seen = flashes(file)
        val heard = beeps(file)
        Log.i("Gyeol", "Flashes $seen, beeps $heard, in the original ${beeps(File(folder, "in.mp4"))}")
        val all = "Flashes $seen, beeps $heard, in the original ${beeps(File(folder, "in.mp4"))}"
        assertEquals(all, times, seen.size)
        // The flash at the very end of a file has no frame of its own any more.
        assertTrue(all, heard.size in times..times + 1)
        seen.zip(heard).forEach { (flash, beep) ->
            assertTrue("A flash at $flash and its beep at $beep are too far apart", abs(flash - beep) <= APART)
        }
    }

    @Test
    fun nothingIsLostWithoutEdits() {
        val source = clapper(4)
        assertEquals(30f, source.frameRate, 0.5f)
        val result = export(VideoEdits(source))
        val frames = TestVideo.frames(result)
        assertEquals(120.0, frames.size.toDouble(), 1.0)
        frames.zipWithNext { a, b -> assertEquals(33.3, (b.time - a.time) / 1000.0, 2.0) }
        // The grey is still the same grey.
        assertEquals(60.0, frames[20].brightness.toDouble(), 6.0)
        assertInStep(result, 3)
        val (video, sound) = TestVideo.formats(result).sortedBy { it.containsKey(MediaFormat.KEY_CHANNEL_COUNT) }
        assertEquals(4_000_000.0, video.getLong(MediaFormat.KEY_DURATION).toDouble(), 60_000.0)
        // An encoder rounds the sound up, so the original is a little longer than its picture already.
        val before = TestVideo.formats(File(folder, "in.mp4")).first { it.containsKey(MediaFormat.KEY_CHANNEL_COUNT) }
        val lengths = listOf(before, sound).map { it.getLong(MediaFormat.KEY_DURATION) / 1000.0 }
        assertEquals("$lengths", lengths[0], lengths[1], 60.0)
    }

    /** Twenty pieces from everywhere, some fast and some slow. An error at each cut would add up. */
    @Test
    fun soundStaysWithThePictureOverManyCuts() {
        var edits = VideoEdits(clapper(10))
        repeat(9) { edits = edits.split((it + 1) * SECOND - 333_000L) }
        listOf(150, 50, 100, 200, 75, 100, 125, 100, 50, 100).forEachIndexed { clip, speed -> edits = edits.withSpeed(clip, speed) }
        edits = edits.move(7, 2).move(1, 8)
        edits = VideoEdits(edits.sources, edits.clips + edits.clips)
        // Each piece but the very first one begins a third of a second before a flash.
        val result = export(edits)
        val frames = TestVideo.frames(result)
        // The sound of a file goes on a little after its last frame.
        assertEquals(edits.length / 1000.0, frames.last().time / 1000.0, 150.0)
        val expected = edits.clips.indices.filter { edits.clips[it].from > 0 }
            .map { (edits.starts[it] + 333_000L * 100 / edits.clips[it].speed) / 1000 }
        val seen = flashes(result)
        val heard = beeps(result)
        Log.i("Gyeol", "Expected $expected, flashes $seen, beeps $heard")
        expected.forEach { at ->
            assertTrue("No flash at $at in $seen", seen.any { abs(it - at) <= 45 })
            assertTrue("No beep at $at in $heard", heard.any { abs(it - at) <= 45 })
        }
    }

    /** Every tool that looks at the whole picture must see the same in each frame, or the film would flicker. */
    @Test
    fun aStillSceneDoesNotFlicker() {
        val file = File(folder, "in.mp4")
        TestVideo.write(file, frames = 60, sound = null) { Color.rgb(110, 120, 140) }
        val source = open(file)
        assertTrue(!source.hasSound)
        val look = Edits().with(Adjustment.DEHAZE, 60).with(Adjustment.CLARITY, 50).with(Adjustment.SHADOWS, 60)
            .with(Adjustment.HIGHLIGHTS, -60).with(Adjustment.VIGNETTE, -30)
        val frames = TestVideo.frames(export(VideoEdits(source).with(0, look)))
        assertEquals(60.0, frames.size.toDouble(), 1.0)
        val levels = frames.map { it.brightness }
        Log.i("Gyeol", "Levels $levels")
        assertTrue("$levels", levels.max() - levels.min() <= 3)
        assertEquals(1, TestVideo.formats(File(folder, "out.mp4")).size)
    }

    @Test
    fun valuesMoveSmoothlyBetweenKeys() {
        val file = File(folder, "in.mp4")
        TestVideo.write(file, frames = 60) { Color.rgb(90, 90, 90) }
        var edits = VideoEdits(open(file)).toggleKey(0)
        edits = edits.with(edits.length - 1, edits.editsAt(0).with(Adjustment.EXPOSURE, 150))
        val levels = TestVideo.frames(export(edits)).map { it.brightness }
        Log.i("Gyeol", "Levels $levels")
        assertTrue("$levels", levels.last() > levels.first() + 35)
        // The encoder of old emulators saves small changes up. What it is given moves with every frame.
        levels.zipWithNext { a, b -> assertTrue("$levels", b - a in -2..12) }
    }

    @Test
    fun sizeFrameRateAndTurnAreAsAskedFor() {
        val file = File(folder, "in.mp4")
        // Filmed upright: the file lies on its side and says so.
        TestVideo.write(file, 640, 360, frames = 30, turn = 90) { Color.rgb(200, 40, 40) }
        val source = open(file)
        assertEquals(360 to 640, source.width to source.height)
        val result = export(VideoEdits(source), ExportOptions(size = VideoSize.HD, rate = VideoRate.FILM))
        val made = open(result)
        assertEquals(360 to 640, made.width to made.height)
        val frames = TestVideo.frames(result)
        assertEquals(24.0, frames.size.toDouble(), 2.0)
        val color = frames[10].color
        assertTrue("Red became ${Integer.toHexString(color)}", Color.red(color) > 160 && Color.green(color) < 80)
    }

    @Test
    fun silentAndLoudFilesOfAnyShapeCanBeJoined() {
        val quiet = File(folder, "quiet.mp4")
        TestVideo.write(quiet, 240, 320, frames = 45, sound = null) { Color.rgb(30, 160, 30) }
        val loud = clapper(3)
        var edits = VideoEdits(open(quiet)).add(loud).add(open(quiet))
        edits = edits.withSound(1, ClipSound(volume = 50))
        val result = export(edits)
        val made = open(result)
        assertEquals(240 to 320, made.width to made.height)
        assertEquals(edits.length.toDouble(), made.length.toDouble(), 80_000.0)
        val heard = beeps(result)
        Log.i("Gyeol", "Beeps $heard")
        // The sound of the file goes on a moment longer than its picture, and there begins one more.
        assertTrue("$heard", heard.size in 3..4)
        heard.take(3).forEachIndexed { i, at -> assertEquals(1500.0 + i * 1000, at.toDouble(), 60.0) }
        assertEquals(0.25f, TestVideo.loudness(result).max(), 0.08f)
    }

    /** Finding scenes, the timeline and the small pictures of the styles all depend on it. */
    @Test
    fun singleFramesAreTheOnesAskedFor() {
        val file = File(folder, "in.mp4")
        // Brighter with every half second, and turned like most films of phones.
        TestVideo.write(file, 320, 240, frames = 120, turn = 90, sound = null) { (it / 15 * 25 + 40).let { level -> Color.rgb(level, level, level) } }
        val source = open(file)
        files.look(source.uri).use { reader ->
            fun level(time: Long, isExact: Boolean, edge: Int = 160): Int {
                val frame = requireNotNull(reader.frame(source, time, edge, isExact)) { "Nothing at $time" }
                assertEquals("${frame.width} x ${frame.height}", 0.75, frame.width / frame.height.toDouble(), 0.02)
                return Color.green(frame.getPixel(frame.width / 2, frame.height / 2))
            }
            val times = listOf(0L, 3_200_000L, 1_700_000L, 1_800_000L, 2_450_000L, 3_950_000L, 600_000L)
            val seen = times.map { level(it, isExact = true) }
            val wanted = times.map { (it / 500_000 * 25 + 40).toInt() }
            assertTrue("$seen instead of $wanted", seen.zip(wanted).all { (a, b) -> abs(a - b) <= 8 })
            // Where Android's own way gives up, this has to do as well.
            val own = FrameDecoder(context, Uri.fromFile(file)).use { decoder ->
                times.map { time ->
                    val frame = requireNotNull(decoder.frame(time, 120, 160, isExact = true)) { "The decoder has nothing at $time" }
                    Color.green(frame.getPixel(frame.width / 2, frame.height / 2))
                }
            }
            assertTrue("$own instead of $wanted", own.zip(wanted).all { (a, b) -> abs(a - b) <= 8 })
            // A frame nearby is enough, but not the first one for all of them.
            val near = listOf(100_000L, 2_000_000L, 3_600_000L).map { level(it, isExact = false) }
            assertTrue("$near", near[1] > near[0] + 40 && near[2] > near[1])
        }
        assertEquals(240 to 320, files.look(source.uri).use { it.frame(source, 0, Int.MAX_VALUE, true)!!.run { width to height } })
    }

    private companion object {
        const val BEEP = 0.1

        /** In milliseconds. Less than two frames cannot be noticed. */
        const val APART = 40
    }
}
