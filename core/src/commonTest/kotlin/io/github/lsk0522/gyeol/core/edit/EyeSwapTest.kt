package io.github.lsk0522.gyeol.core.edit

import io.github.lsk0522.gyeol.core.auto.Face
import io.github.lsk0522.gyeol.core.auto.FaceMarks
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EyeSwapTest {
    private class Head(val x: Float, val y: Float, val size: Float, val turn: Float) {
        fun place(across: Float, down: Float) =
            x + size * (across * cos(turn) - down * sin(turn)) to y + size * (across * sin(turn) + down * cos(turn))
    }

    private val eyes = listOf(-0.2f to -0.1f, 0.2f to -0.1f)

    /** A drawn face on a wall. Closed eyes are a line. */
    private fun photo(head: Head, isOpen: Boolean, light: Float) = Picture(400, 300, IntArray(120_000) { i ->
        val dx = (i % 400 + 0.5f - head.x) / head.size
        val dy = (i / 400 + 0.5f - head.y) / head.size
        val across = dx * cos(head.turn) + dy * sin(head.turn)
        val down = -dx * sin(head.turn) + dy * cos(head.turn)
        val wall = 90f + 30 * sin(i % 400 / 9f)
        var level = if (hypot(across / 0.42f, down / 0.55f) < 1) 175f - 60 * across * across - 25 * down else wall
        for ((x, y) in eyes) {
            val away = hypot((across - x) / 0.09f, (down - y) / 0.05f)
            if (isOpen && away < 1) level = if (hypot(across - x, down - y) < 0.035f) 25f else 235f
            if (!isOpen && abs(across - x) < 0.09f && abs(down - y) < 0.012f) level = 90f
            // Brows
            if (abs(across - x) < 0.1f && abs(down - y + 0.13f) < 0.02f) level = 70f
        }
        if (abs(across) < 0.08f && abs(down - 0.25f) < 0.02f) level = 110f
        val value = (level * light).toInt().coerceIn(0, 255)
        (0xFF shl 24) or (value shl 16) or (value * 9 / 10 shl 8) or (value * 8 / 10)
    })

    /** The marks are never exactly right, so they are off by a pixel or two. */
    private fun face(head: Head, off: Float): Face {
        fun mark(across: Float, down: Float) = head.place(across, down).let { (x, y) -> (x + off) / 400 to (y - off) / 300 }
        return Face(
            (head.x - head.size * 0.4f) / 400, (head.y - head.size * 0.5f) / 300, (head.x + head.size * 0.4f) / 400,
            (head.y + head.size * 0.5f) / 300, 0.9f, marks = FaceMarks(mark(-0.2f, -0.1f), mark(0.2f, -0.1f), mark(0f, 0.08f), mark(0f, 0.25f)),
        )
    }

    private class Whole(var picture: Picture) : Pixels {
        override val width get() = picture.width
        override val height get() = picture.height
        override fun read(left: Int, top: Int, width: Int, height: Int) = picture.cut(left, top, width, height)
        override fun write(picture: Picture, left: Int, top: Int) = error("not here")
    }

    @Test
    fun closedEyesAreOpenedAndTheRestStays() {
        val head = Head(200f, 150f, 200f, 0.05f)
        val other = Head(212f, 146f, 208f, -0.06f)
        val closed = photo(head, isOpen = false, light = 1f)
        val wanted = photo(head, isOpen = true, light = 1f)
        val donor = photo(other, isOpen = true, light = 0.85f)
        val (part, box) = assertNotNull(Whole(closed).withEyesFrom(donor, face(head, 1f), face(other, -1f)))
        fun away(one: Picture, of: (Int, Int) -> Boolean): Float {
            var sum = 0f
            var count = 0
            for (y in 0 until box.height) for (x in 0 until box.width) if (of(box.left + x, box.top + y)) {
                val a = one.pixels[y * box.width + x] shr 8 and 0xFF
                val b = wanted.pixels[(box.top + y) * 400 + box.left + x] shr 8 and 0xFF
                sum += abs(a - b)
                count++
            }
            return sum / count
        }
        val nearEyes = { x: Int, y: Int -> eyes.any { (across, down) -> head.place(across, down).let { (ex, ey) -> hypot(x - ex, y - ey) < 20 } } }
        val before = away(closed.cut(box.left, box.top, box.width, box.height), nearEyes)
        assertTrue(away(part, nearEyes) < before * 0.35f, "eyes: ${away(part, nearEyes)} of $before")
        assertTrue(away(part) { x, y -> !nearEyes(x, y) } < 3f, "around: ${away(part) { x, y -> !nearEyes(x, y) }}")
    }

    @Test
    fun othersAreNotTakenForThePerson() {
        val face = face(Head(100f, 150f, 80f, 0f), 0f)
        assertNull(sameFace(face, listOf(face(Head(300f, 150f, 80f, 0f), 0f))))
        assertNotNull(sameFace(face, listOf(face(Head(300f, 150f, 80f, 0f), 0f), face(Head(110f, 155f, 78f, 0f), 0f))))
    }
}
