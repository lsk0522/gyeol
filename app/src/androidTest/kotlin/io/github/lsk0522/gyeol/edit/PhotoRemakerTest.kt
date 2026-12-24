package io.github.lsk0522.gyeol.edit

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.core.graphics.createBitmap
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.lsk0522.gyeol.ai.Filler
import io.github.lsk0522.gyeol.ai.ModelFinder
import io.github.lsk0522.gyeol.ai.Models
import io.github.lsk0522.gyeol.core.edit.Adjustment
import io.github.lsk0522.gyeol.core.edit.Edits
import io.github.lsk0522.gyeol.core.edit.MarginShape
import io.github.lsk0522.gyeol.library.openToEdit
import java.io.File
import java.util.Random
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** New photos that are made out of one, with pictures that are drawn here. */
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
