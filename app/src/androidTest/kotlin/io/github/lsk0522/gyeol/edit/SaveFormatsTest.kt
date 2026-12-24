package io.github.lsk0522.gyeol.edit

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import androidx.core.graphics.createBitmap
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import io.github.lsk0522.gyeol.core.edit.Adjustment
import io.github.lsk0522.gyeol.core.edit.Edits
import io.github.lsk0522.gyeol.core.edit.SaveFormat
import io.github.lsk0522.gyeol.core.edit.SaveOptions
import io.github.lsk0522.gyeol.core.edit.Watermark
import io.github.lsk0522.gyeol.library.openToEdit
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The files that are written for other programs and for bright screens. */
@RunWith(AndroidJUnit4::class)
class SaveFormatsTest {
    @get:Rule
    val engines = Engines()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val saver = PhotoSaver(context, engines.add(PhotoEngine(context.resources)))
    private val file = File(context.cacheDir, "formats.jpg")

    /** From black on the left to white on the right, with a little colour. */
    @Before
    fun writePhoto() {
        val photo = createBitmap(WIDTH, HEIGHT)
        photo.setPixels(
            IntArray(WIDTH * HEIGHT) { (it % WIDTH * 255 / (WIDTH - 1)).let { grey -> Color.rgb(grey, grey, grey * 3 / 4) } },
            0, WIDTH, 0, 0, WIDTH, HEIGHT,
        )
        file.outputStream().use { photo.compress(Bitmap.CompressFormat.JPEG, 98, it) }
        ExifInterface(file).apply {
            setAttribute(ExifInterface.TAG_MAKE, "Test")
            setAttribute(ExifInterface.TAG_MODEL, "Phone")
            setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, "2026:12:24 07:00:00")
            setAttribute(ExifInterface.TAG_EXPOSURE_TIME, "0.01")
            setLatLong(37.5, -127.25)
            saveAttributes()
        }
    }

    @After
    fun tidyUp() {
        file.delete()
        File(context.cacheDir, "shared").deleteRecursively()
    }

    private fun save(options: SaveOptions, edits: Edits = Edits()): Uri = runBlocking {
        saver.copyToShare(Uri.fromFile(file), edits, options)
    }

    private fun read(uri: Uri): Bitmap = context.contentResolver.openInputStream(uri)!!.use { checkNotNull(BitmapFactory.decodeStream(it)) }

    @Test
    fun writesAPhotoThatRawConvertersRead() {
        val edits = Edits().with(Adjustment.EXPOSURE, 50)
        val expected = read(save(SaveOptions(SaveFormat.PNG), edits))
        val saved = save(SaveOptions(SaveFormat.DNG), edits)
        val opened = runBlocking { checkNotNull(context.contentResolver.openToEdit(saved)) }
        assertNotNull("Android opened it instead of this app", opened.fine)
        assertEquals(WIDTH to HEIGHT, opened.width to opened.height)
        for (x in 8 until WIDTH step 40) {
            val before = expected.getPixel(x, HEIGHT / 2)
            val after = opened.bitmap.getPixel(x, HEIGHT / 2)
            val apart = maxOf(
                abs(Color.red(before) - Color.red(after)), abs(Color.green(before) - Color.green(after)),
            )
            assertTrue("at $x it was ${Integer.toHexString(before)} and is ${Integer.toHexString(after)}", apart <= 4)
        }
        val exif = context.contentResolver.openInputStream(saved)!!.use(::ExifInterface)
        assertEquals("Phone", exif.getAttribute(ExifInterface.TAG_MODEL))
        assertEquals("2026:12:24 07:00:00", exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL))
        assertNull("A shared photo says where it was taken", exif.latLong)
    }

    @Test
    fun writesATiffWithFineSteps() {
        val saved = save(SaveOptions(SaveFormat.TIFF), Edits().with(Adjustment.EXPOSURE, -100))
        val bytes = context.contentResolver.openInputStream(saved)!!.use { it.readBytes() }
        assertEquals(listOf<Byte>(0x49, 0x49, 0x2A, 0), bytes.take(4))
        val exif = bytes.inputStream().use(::ExifInterface)
        assertEquals("$WIDTH", exif.getAttribute(ExifInterface.TAG_IMAGE_WIDTH))
        assertEquals("16,16,16", exif.getAttribute(ExifInterface.TAG_BITS_PER_SAMPLE))
        assertEquals("Test", exif.getAttribute(ExifInterface.TAG_MAKE))
    }

    @Test
    fun leavesOutWhatIsNotWanted() {
        val exif = context.contentResolver.openInputStream(save(SaveOptions(keepsDetails = false)))!!.use(::ExifInterface)
        assertNull(exif.getAttribute(ExifInterface.TAG_MODEL))
        assertNull(exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL))
        val fine = context.contentResolver.openInputStream(save(SaveOptions(SaveFormat.DNG, keepsDetails = false)))!!.use(::ExifInterface)
        assertNull(fine.getAttribute(ExifInterface.TAG_MODEL))
    }

    @Test
    fun writesOntoThePhoto() {
        val mark = Watermark(isOn = true, text = "Gyeol", place = 0, size = 100, strength = 100)
        for (format in listOf(SaveFormat.PNG, SaveFormat.DNG)) {
            val saved = save(SaveOptions(format, watermark = mark))
            val photo = runBlocking { checkNotNull(context.contentResolver.openToEdit(saved)) }.bitmap
            val brightest = (0 until HEIGHT / 2).maxOf { y -> (0 until WIDTH / 8).maxOf { x -> Color.green(photo.getPixel(x, y)) } }
            assertTrue("$format has no white letters on black, only $brightest", brightest > 200)
            assertTrue("$format is changed elsewhere", Color.green(photo.getPixel(WIDTH / 8, HEIGHT - 4)) < 60)
        }
    }

    @Test
    @SdkSuppress(minSdkVersion = 34)
    fun tellsBrightScreensWhatIsBright() {
        val edits = Edits().with(Adjustment.HDR to 1, Adjustment.HDR_AMOUNT to 100, Adjustment.HDR_PEAK to 40)
        val photo = read(save(SaveOptions(), edits))
        val map = checkNotNull(photo.gainmap) { "The file has no map" }
        assertEquals(4f, map.ratioMax.max(), 0.05f)
        val contents = map.gainmapContents.copy(Bitmap.Config.ARGB_8888, false)
        val dark = Color.red(contents.getPixel(contents.width / 4, contents.height / 2))
        val bright = Color.red(contents.getPixel(contents.width - 2, contents.height / 2))
        assertTrue("dark places get $dark and bright ones $bright", dark < 10 && bright > 230)
        assertFalse("It was not wanted", read(save(SaveOptions(keepsHdr = false), edits)).hasGainmap())
    }

    private companion object {
        const val WIDTH = 640
        const val HEIGHT = 480
    }
}
