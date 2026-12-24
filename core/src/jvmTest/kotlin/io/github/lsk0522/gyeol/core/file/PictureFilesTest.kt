package io.github.lsk0522.gyeol.core.file

import java.awt.color.ColorSpace
import java.awt.color.ICC_ColorSpace
import java.awt.color.ICC_Profile
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.DeflaterOutputStream
import java.util.zip.InflaterInputStream
import javax.imageio.ImageIO
import javax.imageio.metadata.IIOMetadata
import kotlin.test.Test
import kotlin.test.assertEquals

class PictureFilesTest {
    private val width = 40
    private val height = 25

    private fun value(x: Int, y: Int, color: Int) = (x * 1500 + y * 200 + color * 3000) and 0xFFFF

    private val rows = (0 until height step 8).asSequence().map { top ->
        val rows = minOf(8, height - top)
        ByteArray(rows * width * 6) {
            val number = value(it / 6 % width, top + it / 6 / width, it / 2 % 3)
            (if (it % 2 == 0) number else number shr 8).toByte()
        }
    }

    @Test
    fun anotherProgramReadsTheTiff() {
        val file = ByteArrayOutputStream()
        val facts = PhotoFacts(TiffTags().apply { text(271, "Gyeol") }, TiffTags().apply { fractions(33434, 1L to 250L) })
        val start = writeTiff(width, height, 8, rows, PictureColors.DISPLAY_P3, facts, ::packed) { file.write(it) }
        val bytes = file.toByteArray()
        start.copyInto(bytes, TiffWriter.START_AT.toInt())
        val reader = ImageIO.getImageReadersByFormatName("tiff").next()
        reader.input = ImageIO.createImageInputStream(ByteArrayInputStream(bytes))
        assertEquals(width to height, reader.getWidth(0) to reader.getHeight(0))
        // Java knows this way of packing only for 8 bits, so the numbers are put together here.
        val tags = reader.getImageMetadata(0) as IIOMetadata
        assertEquals("8", tags.field(259))
        val places = tags.field(273).split(",").map { it.toInt() }
        val sizes = tags.field(279).split(",").map { it.toInt() }
        places.zip(sizes).forEachIndexed { part, (place, size) ->
            val packed = InflaterInputStream(ByteArrayInputStream(bytes, place, size)).readBytes()
            val left = IntArray(3)
            for (at in 0 until packed.size / 2) {
                val x = at / 3 % width
                if (x == 0) left[at % 3] = 0
                left[at % 3] += (packed[at * 2].toInt() and 0xFF) or (packed[at * 2 + 1].toInt() and 0xFF shl 8)
                assertEquals(value(x, part * 8 + at / 3 / width, at % 3), left[at % 3] and 0xFFFF)
            }
        }
    }

    @Test
    fun othersUnderstandTheColors() {
        val space = ICC_ColorSpace(ICC_Profile.getInstance(PictureColors.SRGB.profile()))
        val standard = ColorSpace.getInstance(ColorSpace.CS_sRGB)
        for (color in listOf(floatArrayOf(1f, 0f, 0f), floatArrayOf(0.2f, 0.6f, 0.4f), floatArrayOf(1f, 1f, 1f))) {
            val expected = standard.toCIEXYZ(color)
            space.toCIEXYZ(color).forEachIndexed { i, part -> assertEquals(expected[i], part, 0.01f) }
        }
    }

    private fun IIOMetadata.field(tag: Int): String {
        val list = getAsTree(nativeMetadataFormatName).firstChild.childNodes
        val field = (0 until list.length).map(list::item).first { it.attributes.getNamedItem("number")?.nodeValue == "$tag" }
        val values = field.firstChild.childNodes
        return (0 until values.length).joinToString(",") { values.item(it).attributes.getNamedItem("value").nodeValue }
    }

    private fun packed(bytes: ByteArray) = ByteArrayOutputStream().also { out ->
        DeflaterOutputStream(out).use { it.write(bytes) }
    }.toByteArray()
}
