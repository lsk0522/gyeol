package io.github.lsk0522.gyeol.edit

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.abs
import kotlin.math.sin

/** Soft areas, hard edges, strong colours and a little grain: a bit of everything a photo has. */
fun drawTestPicture(width: Int, height: Int): Bitmap {
    val random = java.util.Random(7)
    val pixels = IntArray(width * height) { index ->
        val x = index % width / width.toFloat()
        val y = index / width / height.toFloat()
        val soft = 40 + 170 * (0.5f + 0.5f * sin(6 * x + 3 * y))
        val tint = if (x > 0.5f) 30 else -30
        val edge = if (y > 0.5f && (x * 12).toInt() % 2 == 0) 35 else 0
        val grain = (random.nextGaussian() * 4).toInt()
        fun level(shift: Float) = (soft + shift - edge + grain).toInt().coerceIn(0, 255)
        Color.rgb(level(tint * 1f), level(0f), level(-tint * 1f))
    }
    return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
}

/** Red, green, blue and white, so every turn and flip looks different. */
fun drawQuarters(width: Int, height: Int): Bitmap = Bitmap.createBitmap(
    IntArray(width * height) {
        val right = it % width >= width / 2
        val bottom = it / width >= height / 2
        when {
            right && bottom -> Color.WHITE
            right -> Color.GREEN
            bottom -> Color.BLUE
            else -> Color.RED
        }
    },
    width, height, Bitmap.Config.ARGB_8888,
)

fun Bitmap.pixels() = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }

/** How far two pictures are apart, in levels from 0 to 255. */
class Difference(one: Bitmap, other: Bitmap) {
    val most: Int
    val average: Float
    private val width = one.width
    private var where = 0

    init {
        check(one.width == other.width && one.height == other.height) {
            "${one.width} x ${one.height} is not ${other.width} x ${other.height}"
        }
        val a = one.pixels()
        val b = other.pixels()
        var most = 0
        var sum = 0L
        for (i in a.indices) for (shift in intArrayOf(0, 8, 16)) {
            val difference = abs((a[i] shr shift and 0xFF) - (b[i] shr shift and 0xFF))
            if (difference > most) {
                most = difference
                where = i
            }
            sum += difference
        }
        this.most = most
        average = sum / (3f * a.size)
    }

    override fun toString() = "at most $most at (${where % width}, ${where / width}) of $width, on average $average"
}
