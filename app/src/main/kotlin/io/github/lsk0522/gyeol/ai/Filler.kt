package io.github.lsk0522.gyeol.ai

import io.github.lsk0522.gyeol.core.edit.Picture
import io.github.lsk0522.gyeol.core.edit.stretched

/**
 * Makes up what could be behind something that is taken out of a photo, from what is around it.
 *
 * MI-GAN, a small image model by Picsart AI Research that runs on the phone.
 */
class Filler(private val models: Models) {
    /**
     * [picture] with its [hole] filled in. Everything around stays as it is.
     *
     * The model works on 512 x 512 pixels, so it is best given a square with about as much around the hole as in it.
     *
     * @param hole one for each pixel, true where something is to be made up
     * @return null when the model does not run on this phone
     */
    suspend fun fill(picture: Picture, hole: BooleanArray): Picture? {
        require(hole.size == picture.pixels.size) { "The hole is for another picture" }
        return models.use("ai/fill.tflite", staysOpen = false) { model ->
            val small = picture.squared(EDGE)
            val isGone = BooleanArray(EDGE * EDGE)
            // Everything that touches the hole counts, or the old picture would shine through at its rim.
            for (y in 0 until picture.height) for (x in 0 until picture.width) {
                if (!hole[y * picture.width + x]) continue
                val left = x * EDGE / picture.width
                val top = y * EDGE / picture.height
                val right = ((x + 1) * EDGE - 1) / picture.width
                val bottom = ((y + 1) * EDGE - 1) / picture.height
                for (row in top..bottom) for (column in left..right) isGone[row * EDGE + column] = true
            }
            val input = numbers(EDGE * EDGE * 4)
            small.pixels.forEachIndexed { place, pixel ->
                val kept = if (isGone[place]) 0f else 1f
                input.putFloat(kept - 0.5f)
                for (shift in intArrayOf(16, 8, 0)) input.putFloat(((pixel shr shift and 0xFF) / 127.5f - 1) * kept)
            }
            input.rewind()
            val answer = numbers(EDGE * EDGE * 3)
            model.run(input, answer)
            val made = answer.toFloats()
            fun part(place: Int) = ((made[place] + 1) * 127.5f + 0.5f).toInt().coerceIn(0, 255)
            val filled = Picture(
                EDGE, EDGE,
                IntArray(EDGE * EDGE) { (0xFF shl 24) or (part(it * 3) shl 16) or (part(it * 3 + 1) shl 8) or part(it * 3 + 2) },
            ).let { if (it.width > picture.width && it.height > picture.height) it.shrunk(picture.width, picture.height) else it.stretched(picture.width, picture.height) }
            Picture(
                picture.width, picture.height,
                IntArray(hole.size) { if (hole[it]) filled.pixels[it] else picture.pixels[it] },
            )
        }
    }

    private companion object {
        const val EDGE = 512
    }
}
