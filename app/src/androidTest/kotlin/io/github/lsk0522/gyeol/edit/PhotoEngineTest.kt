package io.github.lsk0522.gyeol.edit

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.ColorSpace
import android.graphics.Gainmap
import android.graphics.PixelFormat
import android.media.ImageReader
import android.os.SystemClock
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.core.graphics.scale
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import io.github.lsk0522.gyeol.core.edit.Adjustment
import io.github.lsk0522.gyeol.core.edit.ColorCube
import io.github.lsk0522.gyeol.core.edit.Crop
import io.github.lsk0522.gyeol.core.edit.CropRatio
import io.github.lsk0522.gyeol.core.edit.CurveChannel
import io.github.lsk0522.gyeol.core.edit.CurvePoint
import io.github.lsk0522.gyeol.core.edit.Edits
import io.github.lsk0522.gyeol.core.edit.Filter
import io.github.lsk0522.gyeol.core.edit.GlowStyle
import io.github.lsk0522.gyeol.core.edit.LookChoice
import io.github.lsk0522.gyeol.core.edit.placement
import io.github.lsk0522.gyeol.library.EditablePhoto
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Looks at the pixels that this phone's own graphics chip makes. */
@RunWith(AndroidJUnit4::class)
class PhotoEngineTest {
    @get:Rule
    val engines = Engines()

    private val resources = ApplicationProvider.getApplicationContext<Context>().resources
    private val engine = engines.add(PhotoEngine(resources, ::colorFile))
    private val picture = drawTestPicture(900, 600)
    private val photo = EditablePhoto(picture, 900, 600)

    /** Something of everything. */
    private val rich = Edits()
        .with(Adjustment.EXPOSURE, 40).with(Adjustment.CONTRAST, 20).with(Adjustment.HIGHLIGHTS, -50)
        .with(Adjustment.SHADOWS, 40).with(Adjustment.TEMPERATURE, 15).with(Adjustment.VIBRANCE, 30)
        .with(Adjustment.CLARITY, 40).with(Adjustment.TEXTURE, 30).with(Adjustment.DEHAZE, 20)
        .with(Adjustment.SHARPEN, 60).with(Adjustment.SHARPEN_RADIUS, 20)
        .with(Adjustment.NOISE, 40).with(Adjustment.COLOR_NOISE, 40)
        .let { edits ->
            val bent = edits.curves[CurveChannel.BLUE].add(128)
            edits.with(edits.curves.with(CurveChannel.BLUE, bent.move(1, CurvePoint(128, 150))))
        }

    /** Something of every expert tool. */
    private val expert = Edits()
        .with(
            Adjustment.ZONE_DARKS to 30, Adjustment.CURVE_SATURATION to -40,
            Adjustment.MIX_ORANGE_SATURATION to 50, Adjustment.MIX_BLUE_HUE to -40,
            Adjustment.GRADE_SHADOWS_HUE to 220, Adjustment.GRADE_SHADOWS_STRENGTH to 40,
            Adjustment.PRIMARY_RED_HUE to 20, Adjustment.VIGNETTE to -60, Adjustment.GRAIN to 50,
            Adjustment.GLOW to 60, Adjustment.GLOW_STYLE to GlowStyle.STAR.ordinal,
            Adjustment.WARP_VERTICAL to 40, Adjustment.WARP_DISTORTION to 25, Adjustment.WARP_ROTATE to 20,
            Adjustment.DEFRINGE_PURPLE to 50,
        )
        .withFilter(LookChoice(Filter.FADED_FILM.id, 70))
        .withProfile(LookChoice(SWAPPED, 50))

    /** Red becomes blue and blue becomes red. */
    private fun colorFile(id: String): ColorCube? = if (id != SWAPPED) null else ColorCube.parse(
        "LUT_3D_SIZE 2\n" + List(8) { "${it shr 2} ${it shr 1 and 1} ${it and 1}" }.joinToString("\n"),
    )

    private fun render(edits: Edits, of: EditablePhoto = photo, scale: Float = 1f, with: PhotoEngine = engine) =
        runBlocking { with.render(of, edits, scale) }

    @Test
    fun anUntouchedPhotoStaysTheSame() {
        val difference = Difference(picture, render(Edits()))
        assertTrue("$difference", difference.most <= 1)
    }

    @Test
    fun oneStopIsTwiceTheLight() {
        val grey = EditablePhoto(flat(90), 64, 64)
        fun light(value: Int) = ((value / 255.0 + 0.055) / 1.055).pow(2.4)
        val brighter = Color.green(render(Edits().with(Adjustment.EXPOSURE, 100), grey).getPixel(32, 32))
        val darker = Color.green(render(Edits().with(Adjustment.EXPOSURE, -100), grey).getPixel(32, 32))
        assertEquals(2.0, light(brighter) / light(90), 0.05)
        assertEquals(0.5, light(darker) / light(90), 0.03)
    }

    @Test
    fun partsMeetWithoutASeam() {
        val whole = render(rich)
        val inParts = render(rich, with = engines.add(PhotoEngine(resources, ::colorFile, maxPart = 256)))
        val difference = Difference(whole, inParts)
        assertTrue("$difference", difference.most <= 3 && difference.average < 0.2f)
    }

    @Test
    fun aCroppedAndTurnedPhotoHasNoSeamsEither() {
        val crop = Crop().withRatio(CropRatio.FOUR_FIVE, 900, 600).straightened(73, 900, 600).turned(right = true)
        val whole = render(rich.with(crop))
        val difference = Difference(whole, render(rich.with(crop), with = engines.add(PhotoEngine(resources, ::colorFile, maxPart = 256))))
        assertEquals(crop.resultSize(900, 600), whole.width to whole.height)
        assertTrue("$difference", difference.most <= 4 && difference.average < 0.3f)
    }

    @Test
    fun expertToolsHaveNoSeamsEither() {
        val whole = render(expert)
        val difference = Difference(whole, render(expert, with = engines.add(PhotoEngine(resources, ::colorFile, maxPart = 256))))
        assertTrue("$difference", difference.most <= 4 && difference.average < 0.3f)
    }

    @Test
    fun aColorFileChangesTheColours() {
        val red = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(200, 90, 20)) }
        val result = render(Edits().withProfile(LookChoice(SWAPPED)), EditablePhoto(red, 64, 64)).getPixel(32, 32)
        assertEquals(20f, Color.red(result).toFloat(), 2f)
        assertEquals(90f, Color.green(result).toFloat(), 2f)
        assertEquals(200f, Color.blue(result).toFloat(), 2f)
        // One that was removed changes nothing.
        val without = render(Edits().withProfile(LookChoice("lut-gone")), EditablePhoto(red, 64, 64)).getPixel(32, 32)
        assertEquals(200f, Color.red(without).toFloat(), 2f)
    }

    @Test
    fun turnsAndFlipsGoTheRightWay() {
        val quarters = EditablePhoto(drawQuarters(80, 60), 80, 60)
        // Read as left top, right top, left bottom, right bottom.
        fun look(crop: Crop): List<Int> {
            val result = render(Edits().with(crop), quarters)
            val xs = listOf(result.width / 4, result.width * 3 / 4)
            return listOf(result.height / 4, result.height * 3 / 4).flatMap { y -> xs.map { x -> result.getPixel(x, y) } }
        }
        val (red, green, blue, white) = listOf(Color.RED, Color.GREEN, Color.BLUE, Color.WHITE)
        assertEquals(listOf(red, green, blue, white), look(Crop()))
        assertEquals(listOf(blue, red, white, green), look(Crop().turned(right = true)))
        assertEquals(listOf(green, white, red, blue), look(Crop().turned(right = false)))
        assertEquals(listOf(green, red, white, blue), look(Crop().mirroredSideways()))
        assertEquals(listOf(blue, white, red, green), look(Crop().mirroredUpDown()))
        assertEquals(listOf(red, red, red, red), look(Crop(x = -0.25f, y = -0.25f, width = 0.4f, height = 0.4f)))
    }

    /** What is saved has to be what was seen. */
    @Test
    fun thePreviewShowsWhatIsSaved() {
        val crop = Crop().withRatio(CropRatio.SQUARE, 900, 600).straightened(30, 900, 600)
        for (edits in listOf(rich.with(crop), expert)) {
            val difference = Difference(preview(edits), render(edits))
            assertTrue("$difference", difference.most <= 3 && difference.average < 0.5f)
        }
    }

    @Test
    fun theLoupeLiesOnTopOfThePreview() {
        val plain = preview(Edits())
        // The place that is seen larger is the middle of the photo, and its corners are round.
        val loupe = Loupe(Offset(0.5f, 0.5f), Rect(20f, 30f, 140f, 150f), 3f, 60f)
        val seen = preview(Edits(), loupe)
        assertEquals(plain.getPixel(21, 31), seen.getPixel(21, 31))
        assertEquals(plain.getPixel(300, 90), seen.getPixel(300, 90))
        fun near(one: Int, other: Int) = listOf(0, 8, 16).all { abs((one shr it and 0xFF) - (other shr it and 0xFF)) < 12 }
        assertTrue(near(plain.getPixel(450 - 10, 300), seen.getPixel(80 - 30, 90)))
        assertTrue(near(plain.getPixel(450 + 10, 300), seen.getPixel(80 + 30, 90)))
    }

    private fun preview(edits: Edits, loupe: Loupe? = null): Bitmap = runBlocking {
        val (width, height) = edits.crop.resultSize(900, 600)
        val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 3)
        val preview = PhotoPreview(resources, photo, ::colorFile)
        try {
            val started = SystemClock.elapsedRealtime()
            preview.attach(reader.surface, width, height)
            val area = Rect(0f, 0f, width.toFloat(), height.toFloat())
            preview.show(Look(edits, edits.placement(900, 600), width, height, area, loupe = loupe))
            // Measuring comes last, after the picture was drawn with everything.
            withTimeout(20_000) { preview.histogram.first { it != null } }
            println("The preview was complete after ${SystemClock.elapsedRealtime() - started} ms")
            checkNotNull(reader.acquireLatestImage()).use { image ->
                val plane = image.planes[0]
                Bitmap.createBitmap(plane.rowStride / plane.pixelStride, height, Bitmap.Config.ARGB_8888)
                    .apply { copyPixelsFromBuffer(plane.buffer) }
                    .let { Bitmap.createBitmap(it, 0, 0, width, height) }
            }
        } finally {
            preview.detach(reader.surface)
            preview.close()
            reader.close()
        }
    }

    /** A photo fills a phone's screen with fewer pixels than it is saved with. */
    @Test
    fun aSmallerCopyLooksTheSame() {
        val edits = rich.reset(listOf(Adjustment.SHARPEN, Adjustment.TEXTURE, Adjustment.NOISE, Adjustment.COLOR_NOISE))
        val full = render(edits).scale(300, 200)
        val difference = Difference(full, render(edits, scale = 1 / 3f))
        assertTrue("$difference", difference.average < 2.5f)
    }

    @Test
    fun noiseReductionSmoothsAndSharpeningDoesTheOpposite() {
        fun roughness(bitmap: Bitmap): Float {
            val pixels = bitmap.pixels().map(Color::green)
            return sqrt(pixels.zipWithNext { a, b -> (a - b) * (a - b) }.average()).toFloat()
        }
        val before = roughness(picture)
        assertTrue(roughness(render(Edits().with(Adjustment.NOISE, 70))) < before * 0.8f)
        assertTrue(roughness(render(Edits().with(Adjustment.SHARPEN, 80).with(Adjustment.SHARPEN_DETAIL, 100))) > before * 1.2f)
    }

    @Test
    fun removingColourLeavesGrey() {
        val grey = render(Edits().with(Adjustment.SATURATION, -100)).pixels()
        assertTrue(grey.all { abs(Color.red(it) - Color.blue(it)) <= 1 && abs(Color.red(it) - Color.green(it)) <= 1 })
    }

    @Test
    @SdkSuppress(minSdkVersion = 28)
    fun wideColoursStayWide() {
        val wide = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888, true, ColorSpace.get(ColorSpace.Named.DISPLAY_P3))
        wide.eraseColor(Color.pack(1f, 0f, 0f, 1f, ColorSpace.get(ColorSpace.Named.DISPLAY_P3)))
        val result = render(Edits(), EditablePhoto(wide, 64, 64))
        assertEquals(ColorSpace.get(ColorSpace.Named.DISPLAY_P3), result.colorSpace)
        val red = result.getColor(32, 32)
        assertEquals(1f, red.red(), 0.01f)
        assertEquals(0f, red.green(), 0.01f)
    }

    @Test
    @SdkSuppress(minSdkVersion = 34)
    fun theExtraBrightnessOfHdrPhotosIsTurnedToo() {
        val base = drawQuarters(80, 60)
        val contents = Bitmap.createBitmap(40, 30, Bitmap.Config.ARGB_8888)
        // Bright only at the left top.
        for (y in 0 until 30) for (x in 0 until 40) {
            contents.setPixel(x, y, if (x < 20 && y < 15) Color.WHITE else Color.BLACK)
        }
        base.gainmap = Gainmap(contents).apply { setRatioMax(4f, 4f, 4f) }
        val result = render(Edits().with(Crop().turned(right = true)), EditablePhoto(base, 80, 60))
        val turned = assertNotNullAnd(result.gainmap)
        assertEquals(4f, turned.ratioMax[0], 0f)
        assertEquals(30 to 40, turned.gainmapContents.width to turned.gainmapContents.height)
        assertEquals(Color.WHITE, turned.gainmapContents.getPixel(22, 10))
        assertEquals(Color.BLACK, turned.gainmapContents.getPixel(7, 10))
        assertEquals(Color.BLACK, turned.gainmapContents.getPixel(22, 30))
    }

    private fun <T : Any> assertNotNullAnd(value: T?): T {
        assertNotNull(value)
        return value!!
    }

    private fun flat(level: Int) =
        Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(level, level, level)) }

    private companion object {
        const val SWAPPED = "lut-swapped"
    }
}
