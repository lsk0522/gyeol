package io.github.lsk0522.gyeol.raw

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.lsk0522.gyeol.core.edit.Adjustment
import io.github.lsk0522.gyeol.core.edit.Edits
import io.github.lsk0522.gyeol.core.edit.SaveOptions
import io.github.lsk0522.gyeol.core.edit.toLight
import io.github.lsk0522.gyeol.core.edit.toValue
import io.github.lsk0522.gyeol.core.file.PhotoFacts
import io.github.lsk0522.gyeol.core.file.PictureColors
import io.github.lsk0522.gyeol.core.file.TiffTags
import io.github.lsk0522.gyeol.core.file.TiffWriter
import io.github.lsk0522.gyeol.core.file.writeDng
import io.github.lsk0522.gyeol.edit.Engines
import io.github.lsk0522.gyeol.edit.PhotoEngine
import io.github.lsk0522.gyeol.edit.PhotoSaver
import io.github.lsk0522.gyeol.library.EditablePhoto
import io.github.lsk0522.gyeol.library.openToEdit
import io.github.lsk0522.gyeol.library.sizeToEdit
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Opens raw photos that it writes itself, because photos of others do not belong into a public project. */
@RunWith(AndroidJUnit4::class)
class RawPhotoTest {
    @get:Rule
    val engines = Engines()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val resolver = context.contentResolver
    private val engine = engines.add(PhotoEngine(context.resources))
    private val file = File(context.cacheDir, "test.dng")

    @After
    fun tidyUp() {
        file.delete()
    }

    /** What a camera with a grid of red, green and blue sees of grey steps, each twice as bright as the one before. */
    private fun writeSensorPhoto() {
        val writer = RandomAccessFile(file, "rw")
        writer.setLength(0)
        val tiff = TiffWriter(writer::write)
        val rows = ByteArray(SENSOR_WIDTH * SENSOR_HEIGHT * 2)
        for (y in 0 until SENSOR_HEIGHT) for (x in 0 until SENSOR_WIDTH) {
            val step = x * STEPS / SENSOR_WIDTH
            // This sensor sees green twice as well as red and blue.
            val light = (WHITE shr STEPS - 1 - step) / if ((x + y) % 2 == 1) 1 else 2
            val at = (y * SENSOR_WIDTH + x) * 2
            rows[at] = light.toByte()
            rows[at + 1] = (light shr 8).toByte()
        }
        val place = tiff.add(rows)
        val tags = TiffTags().apply {
            longs(254, 0)
            longs(256, SENSOR_WIDTH.toLong())
            longs(257, SENSOR_HEIGHT.toLong())
            shorts(258, 16)
            shorts(259, 1)
            shorts(262, 32803)
            text(271, "Test")
            text(272, "Test phone")
            longs(273, place)
            // Held sideways.
            shorts(274, 6)
            shorts(277, 1)
            longs(278, SENSOR_HEIGHT.toLong())
            longs(279, rows.size.toLong())
            shorts(33421, 2, 2)
            bytes(33422, 0, 1, 1, 2)
            bytes(50706, 1, 4, 0, 0)
            text(50708, "Test phone")
            longs(50717, WHITE.toLong())
            decimals(50721, *PictureColors.SRGB.fromLight)
            decimals(50728, 0.5f, 1f, 0.5f)
            shorts(50778, 21)
        }
        val start = tiff.start(tiff.add(tags))
        writer.seek(TiffWriter.START_AT)
        writer.write(start)
        writer.close()
    }

    /** Grey from black to four times white. */
    private fun writeBrightPhoto() {
        val preview = ByteArrayOutputStream().also {
            Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it)
        }.toByteArray()
        val rows = sequence {
            yield(ByteArray(WIDTH * HEIGHT * 6) {
                val light = 65535 * (it / 6 % WIDTH) / (WIDTH - 1)
                (if (it % 2 == 0) light else light shr 8).toByte()
            })
        }
        RandomAccessFile(file, "rw").use { out ->
            out.setLength(0)
            val start = writeDng(
                WIDTH, HEIGHT, HEIGHT, rows, headroom = 4f, PictureColors.SRGB, preview, WIDTH, HEIGHT, PhotoFacts(),
            ) { out.write(it) }
            out.seek(TiffWriter.START_AT)
            out.write(start)
        }
    }

    private fun open(maxEdge: Int = Int.MAX_VALUE): EditablePhoto =
        runBlocking { checkNotNull(resolver.openToEdit(Uri.fromFile(file), maxEdge)) }

    private fun light(pixel: Int) = toLight(Color.green(pixel) / 255f)

    @Test
    fun developsWhatASensorSaw() {
        writeSensorPhoto()
        val photo = open()
        assertNotNull("It was not developed by this app", photo.fine)
        assertEquals("turned upright", SENSOR_HEIGHT to SENSOR_WIDTH, photo.width to photo.height)
        assertEquals(photo.width to photo.height, photo.bitmap.width to photo.bitmap.height)
        var last = -1
        for (step in 0 until STEPS) {
            val pixel = photo.bitmap.getPixel(SENSOR_HEIGHT / 2, (step * 2 + 1) * SENSOR_WIDTH / STEPS / 2)
            val parts = listOf(Color.red(pixel), Color.green(pixel), Color.blue(pixel))
            assertTrue("step $step is $parts instead of grey", parts.max() - parts.min() <= 6)
            assertTrue("step $step is not brighter than the one before", parts[1] > last)
            last = parts[1]
        }
        val size = runBlocking { resolver.sizeToEdit(Uri.fromFile(file)) }
        assertEquals(photo.width to photo.height, size?.let { it.width to it.height })
    }

    @Test
    fun opensSmallerCopies() {
        writeSensorPhoto()
        val photo = open(maxEdge = 100)
        assertEquals(SENSOR_HEIGHT to SENSOR_WIDTH, photo.width to photo.height)
        assertEquals(100, maxOf(photo.bitmap.width, photo.bitmap.height))
        assertEquals(photo.bitmap.width to photo.bitmap.height, photo.fine?.let { it.width to it.height })
    }

    @Test
    fun ordinaryPhotosAreNoRawPhotos() {
        file.outputStream().use {
            Bitmap.createBitmap(30, 20, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        assertNull(open().fine)
        file.writeBytes(byteArrayOf(0x49, 0x49, 0x2A, 0, 8, 0, 0, 0) + ByteArray(100))
        assertNull("A broken file", runBlocking { resolver.openToEdit(Uri.fromFile(file)) })
    }

    @Test
    fun looksUntouchedWithoutEdits() {
        writeBrightPhoto()
        val photo = open()
        assertEquals(4f, photo.fine!!.headroom, 0.01f)
        val result = runBlocking { engine.render(photo, Edits()) }
        for (x in 0 until WIDTH) {
            val apart = abs(Color.green(result.getPixel(x, 20)) - Color.green(photo.bitmap.getPixel(x, 20)))
            assertTrue("$apart apart at $x", apart <= 2)
        }
    }

    @Test
    fun darkeningBringsBackWhatIsBrighterThanWhite() {
        writeBrightPhoto()
        val result = runBlocking { engine.render(open(), Edits().with(Adjustment.EXPOSURE, -200)) }
        // Two stops darker, the brightest light is just white and everything else is even.
        for (x in 8 until WIDTH step 8) assertEquals("at $x", x / (WIDTH - 1f), light(result.getPixel(x, 20)), 0.02f)
    }

    @Test
    fun smallerCopiesLookTheSame() {
        writeBrightPhoto()
        val photo = open()
        val edits = Edits().with(Adjustment.EXPOSURE, -100).with(Adjustment.NOISE, 30).with(Adjustment.SHARPEN, 20)
        val large = runBlocking { engine.render(photo, edits) }
        val small = runBlocking { engine.render(photo.shrunk(WIDTH / 2, HEIGHT / 2), edits, 0.5f) }
        for (x in 4 until WIDTH / 2 - 4) {
            val expected = toValue(light(large.getPixel(x * 2, 20))) * 255
            assertEquals("at $x", expected, Color.green(small.getPixel(x, 10)).toFloat(), 6f)
        }
    }

    @Test
    fun savesAFinishedPicture() {
        writeSensorPhoto()
        val saver = PhotoSaver(context, engine)
        val copy = runBlocking { saver.copyToShare(Uri.fromFile(file), Edits().with(Adjustment.EXPOSURE, 50), SaveOptions()) }
        val saved = runBlocking { checkNotNull(resolver.openToEdit(copy)) }
        assertNull(saved.fine)
        assertEquals(SENSOR_HEIGHT to SENSOR_WIDTH, saved.width to saved.height)
    }

    private companion object {
        const val SENSOR_WIDTH = 256
        const val SENSOR_HEIGHT = 128
        const val STEPS = 8
        const val WHITE = 16383
        const val WIDTH = 256
        const val HEIGHT = 64
    }
}
