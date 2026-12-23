package io.github.lsk0522.gyeol.library

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.ExifInterface
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Real pictures are drawn and read back, which each kind of test has to be set up for in its own way. */
abstract class PhotoLoaderChecks {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun aLargePhotoIsShrunk() = runBlocking {
        val photo = load(jpeg(ExifInterface.ORIENTATION_NORMAL), maxEdge = 150)!!
        assertEquals(150 to 75, photo.width to photo.height)
    }

    @Test
    fun aSmallPhotoKeepsItsSize() = runBlocking {
        val photo = load(jpeg(ExifInterface.ORIENTATION_NORMAL), maxEdge = 4000)!!
        assertEquals(400 to 200, photo.width to photo.height)
    }

    /** The left half of the saved picture is red, so it must end up where that orientation puts it. */
    @Test
    fun everyOrientationIsTurnedUpright() = runBlocking {
        val redSide = mapOf(
            ExifInterface.ORIENTATION_NORMAL to "left",
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL to "right",
            ExifInterface.ORIENTATION_ROTATE_180 to "right",
            ExifInterface.ORIENTATION_FLIP_VERTICAL to "left",
            ExifInterface.ORIENTATION_TRANSPOSE to "top",
            ExifInterface.ORIENTATION_ROTATE_90 to "top",
            ExifInterface.ORIENTATION_TRANSVERSE to "bottom",
            ExifInterface.ORIENTATION_ROTATE_270 to "bottom",
        )
        assertEquals(redSide, redSide.keys.associateWith { sideThatIsRed(load(jpeg(it), maxEdge = 200)!!) })
    }

    @Test
    fun aBrokenOrMissingFileIsNull() = runBlocking {
        assertNull(load(file("broken.jpg").apply { writeText("not a photo") }, 100))
        assertNull(load(file("missing.jpg"), 100))
    }

    private suspend fun load(file: File, maxEdge: Int) =
        context.contentResolver.loadPhoto(Uri.fromFile(file), maxEdge)

    private fun file(name: String) = File(context.cacheDir, name).apply { delete() }

    private fun jpeg(orientation: Int): File {
        val bitmap = Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).apply {
            drawColor(Color.BLUE)
            drawRect(0f, 0f, 200f, 200f, Paint().apply { color = Color.RED })
        }
        val file = file("photo.jpg")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        ExifInterface(file.path).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, orientation.toString())
            saveAttributes()
        }
        return file
    }

    private fun sideThatIsRed(loaded: Bitmap): String {
        // Newer phones keep photos in graphics memory, where single pixels cannot be read.
        val photo = loaded.copy(Bitmap.Config.ARGB_8888, false)
        fun red(x: Float, y: Float): Boolean {
            val pixel = photo.getPixel((photo.width * x).toInt(), (photo.height * y).toInt())
            return Color.red(pixel) > 200 && Color.blue(pixel) < 60
        }
        val sides = mapOf(
            "left" to (red(.1f, .1f) && red(.1f, .9f)),
            "right" to (red(.9f, .1f) && red(.9f, .9f)),
            "top" to (red(.1f, .1f) && red(.9f, .1f)),
            "bottom" to (red(.1f, .9f) && red(.9f, .9f)),
        )
        assertTrue("exactly one side is red: $sides", sides.values.count { it } == 1)
        return sides.entries.first { it.value }.key
    }
}
