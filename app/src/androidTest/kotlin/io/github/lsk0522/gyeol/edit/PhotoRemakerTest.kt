package io.github.lsk0522.gyeol.edit

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.opengl.EGL14
import android.opengl.GLES30
import androidx.core.graphics.createBitmap
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.lsk0522.gyeol.ai.Filler
import io.github.lsk0522.gyeol.ai.ModelFinder
import io.github.lsk0522.gyeol.ai.Models
import io.github.lsk0522.gyeol.core.edit.Adjustment
import io.github.lsk0522.gyeol.core.edit.Cover
import io.github.lsk0522.gyeol.core.edit.Edits
import io.github.lsk0522.gyeol.core.edit.MarginShape
import io.github.lsk0522.gyeol.core.edit.Motion
import io.github.lsk0522.gyeol.core.edit.MotionKind
import io.github.lsk0522.gyeol.library.openToEdit
import java.io.File
import java.nio.ByteBuffer
import java.util.Random
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** New photos and videos that are made out of one, with pictures that are drawn here. */
@RunWith(AndroidJUnit4::class)
class PhotoRemakerTest {
    @get:Rule
    val engines = Engines()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val models = Models(context.assets)
    private val filler = Filler(models)
    private val preparer = Preparer(ModelFinder(models), filler)
    private val engine = engines.add(PhotoEngine(context.resources, preparer = preparer))
    private val saver = PhotoSaver(context, engine)
    private val remaker = PhotoRemaker(context, saver, preparer, { photo, edits -> engine.render(photo, edits) }, filler::fill)
    private val file = File(context.cacheDir, "remake.png")
    private val made = ArrayList<Uri>()

    @After
    fun tidyUp() {
        file.delete()
        made.forEach { context.contentResolver.delete(it, null, null) }
    }

    private fun photo(width: Int, height: Int, pixel: (x: Int, y: Int) -> Int): Uri {
        val picture = createBitmap(width, height)
        picture.setPixels(IntArray(width * height) { pixel(it % width, it / width) }, 0, width, 0, 0, width, height)
        file.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return Uri.fromFile(file)
    }

    private fun sky(y: Int) = Color.rgb(90 + y / 8, 140 + y / 10, 215)

    @Test
    fun theSkyGoesOnBeyondThePhoto() = runBlocking {
        val uri = photo(640, 480) { _, y -> sky(y) }
        val saved = remaker.saveWidened(uri, Edits(), MarginShape.SIDES, 10) {}.also { made += it }
        val wide = checkNotNull(context.contentResolver.openToEdit(saved)).bitmap
        assertEquals(768 to 480, wide.width to wide.height)
        for (y in 20 until 480 step 40) for (x in listOf(4, 30, 60, 320, 710, 740, 764)) {
            val wanted = sky(y)
            val seen = wide.getPixel(x, y)
            val apart = maxOf(abs(Color.red(wanted) - Color.red(seen)), abs(Color.blue(wanted) - Color.blue(seen)))
            assertTrue("at $x, $y it is ${Integer.toHexString(seen)} and not ${Integer.toHexString(wanted)}", apart < 25)
        }
    }

    @Test
    fun aVideoGoesNearer() = runBlocking {
        // A dark square in the middle, which gets larger.
        val uri = photo(640, 480) { x, y -> if (abs(x - 320) < 80 && abs(y - 240) < 80) Color.rgb(30, 30, 30) else Color.rgb(200, 180, 160) }
        val motion = Motion(MotionKind.CLOSER, strength = 100, seconds = 2)
        val saved = remaker.saveMotion(uri, Edits(), motion) {}.also { made += it }
        val video = MediaMetadataRetriever().apply { setDataSource(context, saved) }
        val length = checkNotNull(video.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)).toInt()
        assertTrue("It takes $length ms", length in 1900..2100)
        video.release()
        val widths = darkWidths(saved)
        assertEquals(motion.frames, widths.size)
        assertTrue("From ${widths.first()} to ${widths.last()}", abs(widths.first() - 160) < 8 && 1f * widths.last() / widths.first() in 1.3f..1.6f)
        for (i in 1 until widths.size) assertTrue("${widths[i - 1]}, then ${widths[i]}", widths[i] - widths[i - 1] in -2..6)
    }

    /** How many dark pixels are in the middle row of every picture. Android 7 cannot be asked for the picture at a time. */
    private fun darkWidths(video: Uri): List<Int> {
        val extractor = MediaExtractor().apply { setDataSource(context, video, null) }
        val format = extractor.getTrackFormat(0)
        assertEquals(640 to 480, format.getInteger(MediaFormat.KEY_WIDTH) to format.getInteger(MediaFormat.KEY_HEIGHT))
        extractor.selectTrack(0)
        val decoder = MediaCodec.createDecoderByType(checkNotNull(format.getString(MediaFormat.KEY_MIME)))
        format.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
        decoder.configure(format, null, null, 0)
        decoder.start()
        val widths = ArrayList<Int>()
        val info = MediaCodec.BufferInfo()
        var isRead = false
        while (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM == 0) {
            val input = if (isRead) -1 else decoder.dequeueInputBuffer(10_000)
            if (input >= 0) {
                val size = extractor.readSampleData(checkNotNull(decoder.getInputBuffer(input)), 0)
                isRead = size < 0
                decoder.queueInputBuffer(
                    input, 0, maxOf(size, 0), maxOf(extractor.sampleTime, 0), if (isRead) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0,
                )
                extractor.advance()
            }
            val output = decoder.dequeueOutputBuffer(info, 10_000)
            if (output < 0) continue
            if (info.size > 0) checkNotNull(decoder.getOutputImage(output)).use { image ->
                val light = image.planes[0]
                widths += (0 until 640).count { light.buffer.get(240 * light.rowStride + it * light.pixelStride).toInt() and 0xFF < 105 }
            }
            decoder.releaseOutputBuffer(output, false)
        }
        decoder.release()
        extractor.release()
        return widths
    }

    @Test
    fun nearThingsMoveAgainstFarOnes() {
        val width = 320
        val photo = createBitmap(width, 200)
        photo.eraseColor(Color.WHITE)
        // A near bar and a far one.
        for (y in 0 until 200) for (x in 0 until 10) {
            photo.setPixel(80 + x, y, Color.RED)
            photo.setPixel(240 + x, y, Color.BLUE)
        }
        val depth = Cover(width, 200, FloatArray(width * 200) { if (it % width in 60..110) 1f else 0f })
        fun places(tilt: Float): Pair<Float, Float> = GlContext().use {
            val target = IntArray(1)
            GLES30.glGenFramebuffers(1, target, 0)
            val texture = IntArray(1)
            // On a slot that the drawer does not use.
            val drawer = MotionDrawer(context.resources, photo, depth)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE5)
            GLES30.glGenTextures(1, texture, 0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texture[0])
            GLES30.glTexStorage2D(GLES30.GL_TEXTURE_2D, 1, GLES30.GL_RGBA8, width, 200)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, target[0])
            GLES30.glFramebufferTexture2D(
                GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, texture[0], 0,
            )
            // A colour that the photo does not have, to tell a picture that was not drawn from one that cannot be read.
            GLES30.glClearColor(0f, 1f, 0f, 1f)
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
            drawer.draw(Motion.View(0.5f, 0.5f, 1f, tilt), width, 200)
            fun row() = ByteBuffer.allocateDirect(width * 4).also {
                GLES30.glReadPixels(0, 100, width, 1, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, it)
            }
            val pixels = row()
            val readError = GLES30.glGetError()
            fun middle(isRed: Boolean): Float {
                val found = (0 until width).filter { x ->
                    val red = pixels.get(x * 4).toInt() and 0xFF
                    val blue = pixels.get(x * 4 + 2).toInt() and 0xFF
                    if (isRed) red > 200 && blue < 100 else blue > 200 && red < 100
                }
                if (found.isEmpty()) {
                    // What else still works, one step after the other, each with the error that it leaves.
                    val report = StringBuilder("No ${if (isRed) "near" else "far"} bar with a tilt of $tilt: ")
                    fun ByteBuffer.told() = List(width) { "%08x".format(getInt(it * 4)) }.groupingBy { it }.eachCount()
                    fun step(name: String, told: Any = "") =
                        report.append("\n$name $told error 0x${GLES30.glGetError().toString(16)}")
                    fun number(name: Int) = IntArray(1).also { GLES30.glGetIntegerv(name, it, 0) }[0]
                    report.append("${pixels.told()} error 0x${readError.toString(16)}")
                    step("read again", row().told())
                    step("target", GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER).toString(16))
                    step(
                        "framebuffer, program, pack buffer, samples",
                        listOf(
                            GLES30.GL_FRAMEBUFFER_BINDING, GLES30.GL_CURRENT_PROGRAM, GLES30.GL_PIXEL_PACK_BUFFER_BINDING,
                            GLES30.GL_SAMPLES,
                        ).map(::number),
                    )
                    step("texture ${texture[0]} is there:", GLES30.glIsTexture(texture[0]))
                    GLES30.glClearColor(0f, 0f, 1f, 1f)
                    GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
                    step("cleared")
                    step("read", row().told())
                    step("drawn again", runCatching { drawer.draw(Motion.View(0.5f, 0.5f, 1f, tilt), width, 200) })
                    step("read", row().told())
                    Thread.sleep(300)
                    step("read later", row().told())
                    report.append("\nEGL error 0x${EGL14.eglGetError().toString(16)}\nOther threads:")
                    for ((thread, stack) in Thread.getAllStackTraces()) {
                        if (stack.any { "gyeol" in it.className || "opengl" in it.className }) report.append("\n${thread.name}: ${stack.take(4)}")
                    }
                    fail(report.toString())
                }
                return found.average().toFloat()
            }
            middle(true) to middle(false)
        }
        // Many times, because it once went wrong without a reason that could be seen.
        repeat(20) {
            val (nearBefore, farBefore) = places(0f)
            val (near, far) = places(0.06f)
            assertTrue("near went by ${near - nearBefore}, far by ${far - farBefore}", near - nearBefore > 7 && far - farBefore < -7)
        }
    }

    @Test
    fun dustIsPaintedOver() = runBlocking {
        val random = Random(2)
        val spots = listOf(300 to 200, 900 to 340)
        val photo = checkNotNull(context.contentResolver.openToEdit(photo(1400, 900) { x, y ->
            var part = 1f
            for ((left, top) in spots) part *= 1 - 0.1f * exp(-hypot((x - left).toFloat(), (y - top).toFloat()).let { it * it * it / 1000 })
            val grain = random.nextInt(4)
            sky(y).let { Color.rgb((Color.red(it) * part).toInt() + grain, (Color.green(it) * part).toInt() + grain, (Color.blue(it) * part).toInt() + grain) }
        }))
        val edits = Edits().with(Adjustment.DUST, 60)
        assertEquals(2, preparer.countDust(photo, edits))
        val clean = engine.render(photo, edits)
        for ((x, y) in spots) {
            val before = Color.green(photo.bitmap.getPixel(x, y))
            val after = Color.green(clean.getPixel(x, y))
            assertTrue("At $x, $y it was $before and is $after of ${Color.green(sky(y))}", abs(after - Color.green(sky(y))) < 7 && before < after)
        }
    }
}
