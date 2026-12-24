package io.github.lsk0522.gyeol.core.edit

/**
 * A line of text that is written onto saved photos.
 *
 * @property place one of nine places, row by row from the top left
 * @property size 0 to 100, measured against the photo
 * @property strength 0 is not to be seen, 100 hides what is under it
 */
data class Watermark(
    val isOn: Boolean = false, val text: String = "", val place: Int = 8, val size: Int = 30, val strength: Int = 60,
) {
    val shows: Boolean get() = isOn && text.isNotBlank() && strength > 0

    /** How high its letters are on a photo of [width] x [height]. */
    fun letters(width: Int, height: Int): Float = minOf(width, height) * (0.015f + 0.075f * size / 100)

    /** How far it stays away from the edges. */
    fun margin(width: Int, height: Int): Float = minOf(width, height) * 0.03f

    /** Where text of [textWidth] x [textHeight] starts, from the left and from the top. */
    fun start(width: Int, height: Int, textWidth: Float, textHeight: Float): Pair<Float, Float> {
        val margin = margin(width, height)
        fun at(third: Int, whole: Int, part: Float) = when (third) {
            0 -> margin
            1 -> (whole - part) / 2
            else -> whole - part - margin
        }
        return at(place.coerceIn(0, 8) % 3, width, textWidth) to at(place.coerceIn(0, 8) / 3, height, textHeight)
    }

    /** One line of text that [decode] reads back. */
    fun encode(): String = "${if (isOn) 1 else 0},$place,$size,$strength,$text"

    companion object {
        /** So that it always fits into one line. */
        const val LONGEST = 40

        fun decode(saved: String): Watermark {
            val parts = saved.split(',', limit = 5)
            if (parts.size < 5) return Watermark()
            val default = Watermark()
            return Watermark(
                parts[0] == "1", parts[4].take(LONGEST), parts[1].toIntOrNull()?.takeIf { it in 0..8 } ?: default.place,
                parts[2].toIntOrNull()?.coerceIn(0, 100) ?: default.size,
                parts[3].toIntOrNull()?.coerceIn(0, 100) ?: default.strength,
            )
        }
    }
}
