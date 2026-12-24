package io.github.lsk0522.gyeol.edit

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.core.graphics.scale
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.lsk0522.gyeol.ai.Filler
import io.github.lsk0522.gyeol.ai.Finder
import io.github.lsk0522.gyeol.ai.ModelFinder
import io.github.lsk0522.gyeol.ai.Models
import io.github.lsk0522.gyeol.core.auto.Face
import io.github.lsk0522.gyeol.core.edit.Adjustment
import io.github.lsk0522.gyeol.core.edit.Cover
import io.github.lsk0522.gyeol.core.edit.Edits
import io.github.lsk0522.gyeol.core.edit.Join
import io.github.lsk0522.gyeol.core.edit.Mask
import io.github.lsk0522.gyeol.core.edit.MaskPart
import io.github.lsk0522.gyeol.core.edit.Person
import io.github.lsk0522.gyeol.core.edit.Picture
import io.github.lsk0522.gyeol.core.edit.Point
import io.github.lsk0522.gyeol.core.edit.Repair
import io.github.lsk0522.gyeol.core.edit.Shape
import io.github.lsk0522.gyeol.core.edit.Stroke
import io.github.lsk0522.gyeol.core.edit.Thing
import io.github.lsk0522.gyeol.library.EditablePhoto
import kotlin.math.abs
import kotlin.math.sqrt
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Masks, erasing and the blurred background, with the image models and the graphics chip of this phone. */
@RunWith(AndroidJUnit4::class)
class PlacesOnDeviceTest {
    @get:Rule
    val engines = Engines()

    private val app = ApplicationProvider.getApplicationContext<Context>()
    private val models = Models(app.assets)
    private val finder = ModelFinder(models)
    private val filler = Filler(models)
    private val preparer = Preparer(finder, filler)
    private val engine = engines.add(PhotoEngine(app.resources, preparer = preparer))
    private val scene = drawBallOnGrass(900, 675)
    private val photo = EditablePhoto(scene, 900, 675)

    private fun render(edits: Edits, scale: Float = 1f, with: PhotoEngine = engine) = runBlocking { with.render(photo, edits, scale) }

    private fun Mask.changing(vararg values: Pair<Adjustment, Int>) = Edits().withMasks(listOf(copy(edits = Edits().with(*values))))

    private fun distance(one: Int, other: Int) =
        listOf(16, 8, 0).maxOf { abs((one shr it and 0xFF) - (other shr it and 0xFF)) }

    @Test
    fun everyModelRunsHere() = runBlocking<Unit> {
        val picture = photo.picture
        val depth = finder.depth(picture)
        assertNotNull("depth", depth)
        assertNotNull("subject", finder.subject(picture))
        assertNotNull("places", finder.places(picture))
        assertNotNull("touched", finder.touched(picture, Cover(512, 512).also { it.values[300 * 512 + 330] = 1f }))
        assertNotNull("faces", finder.faces(picture))
        assertNotNull("people", finder.people(picture, emptyList(), depth))
        assertNotNull("fill", filler.fill(picture, BooleanArray(picture.pixels.size) { it % 7 == 0 }))
    }

    @Test
    fun onlyTheSkyGetsDarker() {
        val result = render(Mask(Shape.Found(Thing.SKY)).changing(Adjustment.EXPOSURE to -150))
        for (x in listOf(90, 450, 810)) {
            val sky = Color.blue(scene.getPixel(x, 100)) - Color.blue(result.getPixel(x, 100))
            assertTrue("The sky at $x got darker by $sky", sky > 50)
            val grass = distance(scene.getPixel(x, 640), result.getPixel(x, 640))
            assertTrue("The grass at $x changed by $grass", grass <= 6)
        }
    }

    @Test
    fun aTouchedThingLosesItsColour() {
        val result = render(Mask(Shape.Touched(listOf(BALL))).changing(Adjustment.SATURATION to -100))
        val ball = result.getPixel(BALL_X, BALL_Y)
        assertTrue("The ball is ${Integer.toHexString(ball)}", abs(Color.red(ball) - Color.blue(ball)) < 25)
        assertTrue(distance(scene.getPixel(150, 600), result.getPixel(150, 600)) <= 6)
        assertTrue(distance(scene.getPixel(150, 100), result.getPixel(150, 100)) <= 6)
    }

    @Test
    fun anErasedThingIsGoneAndTheRestStays() {
        val before = scene.pixels()
        val erased = Edits().withRepairs(listOf(Repair.Erase(listOf(Stroke(listOf(BALL), BALL_SIZE * 14_000 / 900)))))
        val result = render(erased)
        val place = result.getPixel(BALL_X, BALL_Y)
        assertTrue("There is still ${Integer.toHexString(place)}", Color.red(place) - Color.green(place) < 40)
        assertTrue(distance(scene.getPixel(150, 600), result.getPixel(150, 600)) <= 1)
        // The photo that was opened is not painted over.
        assertTrue(before.contentEquals(scene.pixels()))
        // Saving may do so, to need less memory, and has to come out the same.
        val copy = EditablePhoto(scene.copy(Bitmap.Config.ARGB_8888, true), 900, 675)
        val saved = runBlocking { engine.render(copy, erased, 1f, mayChange = true) }
        val difference = Difference(result, saved)
        assertTrue("$difference", difference.average < 0.5f)
    }

    /** Everything that is worked out for places, in one photo. */
    private val rich = Edits().with(Adjustment.EXPOSURE to 20, Adjustment.LENS_BLUR to 70, Adjustment.LENS_BLUR_FOCUS to 80, Adjustment.LENS_BLUR_RANGE to 30)
        .withRepairs(listOf(Repair.Patch(Stroke(listOf(Point.at(0.2f, 0.8f)), 200), 300, 0)))
        .withMasks(
            listOf(
                Mask(listOf(MaskPart(Shape.Radial(BALL, 1100, 700, 20))), edits = Edits().with(Adjustment.EXPOSURE to 80, Adjustment.TEXTURE to 50)),
                Mask(
                    listOf(MaskPart(Shape.Linear(Point.at(0.5f, 0f), Point.at(0.4f, 0.7f))), MaskPart(Shape.Brightness(60, 100), Join.OVERLAP)),
                    edits = Edits().with(Adjustment.TEMPERATURE to 60, Adjustment.NOISE to 60), feather = 20,
                ),
                Mask(
                    listOf(MaskPart(Shape.Painted(listOf(Stroke(listOf(Point.at(0.1f, 0.9f), Point.at(0.9f, 0.85f)), 500, snaps = true))))),
                    edits = Edits().with(Adjustment.SATURATION to -80, Adjustment.GRAIN to 40, Adjustment.GLOW to 40),
                ),
            ),
        )

    @Test
    fun placesHaveNoSeams() {
        val inParts = render(rich, with = engines.add(PhotoEngine(app.resources, preparer = Preparer(TwoHalves, null), maxPart = 256)))
        val whole = render(rich, with = engines.add(PhotoEngine(app.resources, preparer = Preparer(TwoHalves, null))))
        val difference = Difference(whole, inParts)
        assertTrue("$difference", difference.most <= 12 && difference.average < 0.3f)
    }

    @Test
    fun aSmallerCopyShowsTheSamePlaces() {
        val engine = engines.add(PhotoEngine(app.resources, preparer = Preparer(TwoHalves, null)))
        val edits = rich.reset(listOf(Adjustment.LENS_BLUR))
        val difference = Difference(render(edits, with = engine).scale(300, 225), render(edits, scale = 1 / 3f, with = engine))
        assertTrue("$difference", difference.average < 3f)
    }

    @Test
    fun whatIsOutOfFocusIsBlurred() {
        fun Bitmap.roughness(left: Int): Double {
            val lines = (500 until 650 step 10).flatMap { y -> (left until left + 250).map { x -> Color.green(getPixel(x, y)) }.zipWithNext { a, b -> a - b } }
            return sqrt(lines.sumOf { (it * it).toDouble() } / lines.size)
        }
        val edits = Edits().with(Adjustment.LENS_BLUR to 80, Adjustment.LENS_BLUR_FOCUS to 90, Adjustment.LENS_BLUR_RANGE to 20)
        val result = render(edits, with = engines.add(PhotoEngine(app.resources, preparer = Preparer(TwoHalves, null))))
        val near = result.roughness(50) / scene.roughness(50)
        val far = result.roughness(600) / scene.roughness(600)
        assertTrue("Near is $near and far $far as rough as before", near > 0.9 && far < 0.35)
    }

    /** The left half is near and the right one far away. */
    private object TwoHalves : Finder {
        override suspend fun depth(picture: Picture) =
            Cover(picture.width, picture.height, FloatArray(picture.pixels.size) { if (it % picture.width < picture.width / 2) 0.9f else 0.1f })

        override suspend fun subject(picture: Picture): Cover? = null
        override suspend fun places(picture: Picture): Map<Thing, Cover>? = null
        override suspend fun touched(picture: Picture, touched: Cover): Cover? = null
        override suspend fun faces(picture: Picture): List<Face>? = null
        override suspend fun people(picture: Picture, faces: List<Face>, depth: Cover?): List<Person>? = null
    }

    private companion object {
        const val BALL_X = 560
        const val BALL_Y = 440
        const val BALL_SIZE = 90
        val BALL = Point.at(BALL_X / 900f, BALL_Y / 675f)

        /** A red ball on grass under a blue sky with a few hills. */
        fun drawBallOnGrass(width: Int, height: Int): Bitmap {
            val random = java.util.Random(11)
            val pixels = IntArray(width * height) { index ->
                val x = index % width
                val y = index / width
                val across = (x - BALL_X) / BALL_SIZE.toFloat()
                val down = (y - BALL_Y) / BALL_SIZE.toFloat()
                val grain = (random.nextGaussian() * 9).toInt()
                fun color(red: Int, green: Int, blue: Int) =
                    Color.rgb(red.coerceIn(0, 255), green.coerceIn(0, 255), blue.coerceIn(0, 255))
                val hills = 330 + (28 * kotlin.math.sin(x / 110.0)).toInt()
                when {
                    across * across + down * down < 1 -> {
                        val light = 1 - 0.5f * sqrt((across + 0.35f) * (across + 0.35f) + (down + 0.4f) * (down + 0.4f))
                        color((235 * light).toInt(), (45 * light).toInt(), (40 * light).toInt())
                    }
                    y < hills -> color(100 + y / 4, 150 + y / 5, 235 - y / 12)
                    // A shadow under the ball.
                    (down - 1) * (down - 1) * 16 + across * across < 1.2f -> color(35 + grain, 62 + grain, 26 + grain)
                    else -> color(80 + grain + (y - hills) / 10, 125 + grain, 50 + grain)
                }
            }
            return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
        }
    }
}
