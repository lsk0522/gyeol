package io.github.lsk0522.gyeol.edit

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.core.graphics.createBitmap
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.lsk0522.gyeol.core.edit.toLight
import io.github.lsk0522.gyeol.core.edit.toValue
import io.github.lsk0522.gyeol.library.openToEdit
import io.github.lsk0522.gyeol.raw.PhotoMerge
import java.io.File
import java.util.Random
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Merges photos of a wall full of spots, which it draws itself. */
@RunWith(AndroidJUnit4::class)
class PhotoMergerTest {
    @get:Rule
    val engines = Engines()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val merger = PhotoMerger(context, PhotoSaver(context, engines.add(PhotoEngine(context.resources))))
    private val files = ArrayList<File>()
    private var saved: Uri? = null

    /** Light from 0 to 1 for each place of a wall, darker on the left. */
    private val wall: FloatArray = FloatArray(WALL * HEIGHT).also { wall ->
        val random = Random(5)
        for (at in wall.indices) wall[at] = 0.2f
        repeat(900) {
            val size = 6 + random.nextInt(30)
            val left = random.nextInt(WALL - size)
            val top = random.nextInt(HEIGHT - size)
            val light = 0.03f + 0.9f * random.nextFloat() * random.nextFloat()
            for (y in top until top + size) for (x in left until left + size * 2 / 3) wall[y * WALL + x] = light
        }
    }

    @After
    fun tidyUp() {
        files.forEach { it.delete() }
        saved?.let { context.contentResolver.delete(it, null, null) }
    }

    /** What a camera sees that looks at the wall from [left] on, and gets [exposure] times the usual light. */
    private fun photo(left: Int, top: Int, exposure: Float, seconds: Int): Uri {
        val picture = createBitmap(WIDTH, HIGH)
        picture.setPixels(
            IntArray(WIDTH * HIGH) {
                val value = (toValue((wall[(it / WIDTH + top) * WALL + it % WIDTH + left] * exposure).coerceAtMost(1f)) * 255).toInt()
                Color.rgb(value, value, value * 9 / 10)
            },
            0, WIDTH, 0, 0, WIDTH, HIGH,
        )
        val file = File(context.cacheDir, "merge$seconds.jpg").also(files::add)
        file.outputStream().use { picture.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        ExifInterface(file).apply {
            setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, "2026:12:24 07:00:%02d".format(seconds))
            setAttribute(ExifInterface.TAG_EXPOSURE_TIME, "${exposure / 100}")
            setAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY, "100")
            // So far away that turning the camera and moving it look the same.
            setAttribute(ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM, "400")
            saveAttributes()
        }
        return Uri.fromFile(file)
    }

    @Test
    fun bringsDarkAndBrightTogether() = runBlocking {
        // The middle one is too bright in places, the dark one is not.
        val photos = listOf(photo(300, 60, 2.5f, 1), photo(304, 57, 0.6f, 2), photo(297, 62, 9f, 3))
        val taken = merger.taken(photos)
        assertTrue(taken.differ)
        assertEquals(1, taken.together)
        val made = merger.save(taken, MergePlan.Light(aligns = true, cleans = 2)) {}.also { saved = it }
        val result = checkNotNull(context.contentResolver.openToEdit(made))
        val fine = checkNotNull(result.fine) { "The app does not know its own file" }
        // As bright as the brightest spot that all of them saw, in the light of the middle one. That one alone ends at 1.
        val spot = (62 until 57 + HIGH).maxOf { y -> (304 until 297 + WIDTH).maxOf { wall[y * WALL + it] } } * 2.5f
        assertTrue("It reaches ${fine.headroom} and not $spot", spot > 1.3f && abs(fine.headroom / spot - 1) < 0.1f)
        assertTrue("${result.width} x ${result.height}", result.width in WIDTH - 24..WIDTH && result.height in HIGH - 24..HIGH)
        // Looked up by the light, because the rim that is cut off is not known here.
        val brightest = (0 until result.width * result.height).maxOf { Color.green(result.bitmap.getPixel(it % result.width, it / result.width)) }
        assertTrue("The brightest place is $brightest", brightest > 235)
    }

    @Test
    fun joinsNeighbours() = runBlocking {
        val photos = listOf(photo(0, 20, 0.9f, 1), photo(330, 30, 0.8f, 2), photo(660, 15, 1f, 3))
        val taken = merger.taken(photos.reversed())
        assertEquals("in the order they were taken", photos, taken.order)
        val (picture, used) = merger.preview(taken, MergePlan.Views(PhotoMerge.Shape.CYLINDER)) {}
        assertEquals(3, used)
        // All of the wall that they saw, less the uneven rim.
        assertTrue("${picture.width} x ${picture.height}", abs(picture.width.toFloat() / picture.height - 1300f / 460) < 0.25f)
        val pixels = IntArray(picture.width * picture.height).also { picture.getPixels(it, 0, picture.width, 0, 0, picture.width, picture.height) }
        // Every step along the wall must be there once: compared with the wall at the best place.
        val scale = 1f * picture.width / picture.height
        assertTrue(scale > 2)
        val rows = 24
        val best = (0..40 step 2).minOf { dx ->
            (0..60 step 2).minOf { dy ->
                var apart = 0f
                var count = 0
                for (row in 2 until rows - 2) for (column in 2 until 60) {
                    val x = column * picture.width / 62
                    val y = row * picture.height / rows
                    val wallX = x * WALL_SEEN / picture.width + dx
                    val wallY = y * WALL_SEEN / picture.width + dy
                    if (wallX >= WALL || wallY >= HEIGHT) continue
                    apart += abs(toLight(Color.green(pixels[y * picture.width + x]) / 255f) - wall[wallY * WALL + wallX] * 0.9f)
                    count++
                }
                apart / count
            }
        }
        assertTrue("It is $best away from the wall", best < 0.08f)
    }

    @Test
    fun saysWhenPhotosDoNotBelongTogether() {
        val photos = listOf(photo(0, 0, 0.9f, 1), photo(WALL - WIDTH, 40, 0.9f, 2))
        val problem = assertThrows(MergeException::class.java) {
            runBlocking { merger.preview(merger.taken(photos), MergePlan.Views()) {} }
        }
        assertEquals(PhotoMerge.Problem.NO_MATCH, problem.problem)
        assertNotNull(problem.message)
    }

    private companion object {
        const val WALL = 1400
        const val WALL_SEEN = 1290
        const val HEIGHT = 600
        const val WIDTH = 640
        const val HIGH = 480
    }
}
