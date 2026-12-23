package io.github.lsk0522.gyeol.core.edit

import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Nothing here waits, so it is done when this returns. */
private fun now(work: suspend () -> Unit) {
    var result: Result<Unit>? = null
    work.startCoroutine(Continuation(EmptyCoroutineContext) { result = it })
    checkNotNull(result).getOrThrow()
}

class MarginsTest {
    private class Whole(override val width: Int, override val height: Int, val pixels: IntArray) : Pixels {
        override fun read(left: Int, top: Int, width: Int, height: Int) = Picture(this.width, this.height, pixels).cut(left, top, width, height)
        override fun write(picture: Picture, left: Int, top: Int) {
            for (y in 0 until picture.height) picture.pixels.copyInto(pixels, (top + y) * width + left, y * picture.width, (y + 1) * picture.width)
        }
    }

    /** Red grows to the right and green downwards. */
    private fun color(x: Int, y: Int) = (0xFF shl 24) or (x.coerceIn(0, 599) * 255 / 600 shl 16) or (y.coerceIn(0, 599) * 255 / 600 shl 8)

    @Test
    fun everyMarginGoesOnFromItsOwnRim() = now {
        for (shape in MarginShape.entries) for ((width, height) in listOf(500 to 400, 400 to 500, 1900 to 1200)) {
            val margins = Margins.of(shape, 10, width, height) ?: continue
            val all = Whole(margins.widthOf(width), margins.heightOf(height), IntArray(margins.widthOf(width) * margins.heightOf(height)))
            all.write(Picture(width, height, IntArray(width * height) { color(it % width * 500 / width + 50, it / width * 500 / height + 50) }), margins.left, margins.top)
            // Stands in for the model: goes on with the nearest known pixel of the same row.
            all.fillMargins(margins, {}) { sheet, hole ->
                Picture(sheet.width, sheet.height, IntArray(hole.size) { i ->
                    var at = i
                    while (hole[at]) at--
                    var after = i
                    while (hole[after]) after++
                    assertTrue(abs((sheet.pixels[at] shr 16 and 0xFF) - (sheet.pixels[after] shr 16 and 0xFF)) < 6, "$shape: both sides are the same rim")
                    sheet.pixels[at]
                })
            }
            for (y in 0 until all.height step 7) for (x in 0 until all.width step 7) {
                val wanted = color((x - margins.left).coerceIn(0, width - 1) * 500 / width + 50, (y - margins.top).coerceIn(0, height - 1) * 500 / height + 50)
                val is_ = all.pixels[y * all.width + x]
                for (bits in listOf(16, 8)) assertTrue(abs((wanted shr bits and 0xFF) - (is_ shr bits and 0xFF)) < 6, "$shape $width x $height at $x, $y")
            }
        }
    }

    @Test
    fun theShapeIsRight() {
        val wide = assertNotNull(Margins.of(MarginShape.WIDE, 0, 4000, 3000))
        assertTrue(abs(wide.widthOf(4000) / wide.heightOf(3000).toFloat() - 16 / 9f) < 0.001f)
        assertEquals(Margins(0, 500, 0, 500), Margins.of(MarginShape.SQUARE, 0, 4000, 3000))
        assertNull(Margins.of(MarginShape.WIDE, 0, 3000, 4000), "too much to make up")
    }
}
