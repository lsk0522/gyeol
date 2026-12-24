package io.github.lsk0522.gyeol.edit

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.core.graphics.createBitmap
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.lsk0522.gyeol.ai.Models
import io.github.lsk0522.gyeol.ai.Restorer
import io.github.lsk0522.gyeol.core.edit.Adjustment
import io.github.lsk0522.gyeol.core.edit.Edits
import io.github.lsk0522.gyeol.library.EditablePhoto
import io.github.lsk0522.gyeol.library.openToEdit
import java.io.File
import java.util.Random
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The image models that work on all of a photo. */
@RunWith(AndroidJUnit4::class)
class RestorerTest {
    @get:Rule
    val engines = Engines()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val restorer = Restorer(Models(context.assets))
    private val file = File(context.cacheDir, "restore.png")

    @After
    fun tidyUp() {
        file.delete()
    }

    private fun photo(pixel: (x: Int, y: Int) -> Int): EditablePhoto {
        val picture = createBitmap(WIDTH, HEIGHT)
        picture.setPixels(IntArray(WIDTH * HEIGHT) { pixel(it % WIDTH, it / WIDTH) }, 0, WIDTH, 0, 0, WIDTH, HEIGHT)
        file.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return runBlocking { checkNotNull(context.contentResolver.openToEdit(Uri.fromFile(file))) }
    }

    private fun plain(x: Int, y: Int) = if ((x / 90 + y / 90) % 2 == 0) 70 else 170

    private fun Bitmap.awayFrom(wanted: (x: Int, y: Int) -> Int): Float {
        var sum = 0L
        for (y in 0 until height) for (x in 0 until width) sum += abs(Color.green(getPixel(x, y)) - wanted(x, y))
        return sum.toFloat() / (width * height)
    }

    @Test
    fun takesNoiseOut() = runBlocking {
        val random = Random(1)
        fun noisy(value: Int) = (value + random.nextGaussian() * 18).toInt().coerceIn(0, 255)
        val photo = photo { x, y -> plain(x, y).let { Color.rgb(noisy(it), noisy(it), noisy(it)) } }
        val before = photo.bitmap.awayFrom(::plain)
        val edits = Edits().with(Adjustment.AI_NOISE, 100)
        assertFalse(restorer.knows(photo, edits))
        val clean = restorer.restored(photo, edits)
        val after = clean.bitmap.awayFrom(::plain)
        assertFalse("The model does not run here", restorer.isBroken.value)
        assertTrue("It was $before away and still is $after", after < before / 3)
        assertTrue(restorer.knows(photo, edits))
        assertSame("Nothing is worked out twice", clean, restorer.restored(photo, edits))
        val half = restorer.restored(photo, edits.with(Adjustment.AI_NOISE, 50)).bitmap.awayFrom(::plain)
        assertTrue("Half of it is $half", half > after && half < before)
    }

    @Test
    fun sharpensSoftEdges() = runBlocking {
        // Light and dark stripes without a single sharp edge, as in a photo that is out of focus.
        fun soft(x: Int): Int = (70 + 100 / (1 + Math.exp(-(80 - abs(x % 320 - 160)) / 1.6))).toInt()
        val photo = photo { x, _ -> Color.rgb(soft(x), soft(x), soft(x)) }
        val sharp = restorer.restored(photo, Edits().with(Adjustment.AI_SHARPEN, 100)).bitmap
        assertFalse("The model does not run here", restorer.isBroken.value)
        // Around the edge at 240.
        fun Bitmap.steepest() = (220 until 260).maxOf { abs(Color.green(getPixel(it + 1, HEIGHT / 2)) - Color.green(getPixel(it, HEIGHT / 2))) }
        assertTrue("${photo.bitmap.steepest()} became ${sharp.steepest()}", sharp.steepest() > photo.bitmap.steepest() * 1.3f)
    }

    @Test
    fun doublesTheSize() = runBlocking {
        val photo = photo { x, y -> plain(x, y).let { Color.rgb(it, it, it) } }
        val engine = engines.add(PhotoEngine(context.resources, preparer = Preparer(null, null, restorer)))
        val large = engine.render(photo, Edits().with(Adjustment.ENLARGE, 1), scale = 2f)
        assertEquals(WIDTH * 2 to HEIGHT * 2, large.width to large.height)
        val away = large.awayFrom { x, y -> plain(x / 2, y / 2) }
        assertTrue("It is $away away", away < 4)
    }

    private companion object {
        // More than one part, and not a round number of them.
        const val WIDTH = 620
        const val HEIGHT = 300
    }
}
