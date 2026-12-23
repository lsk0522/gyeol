package io.github.lsk0522.gyeol.core.edit

import kotlin.math.roundToInt

/** @property id written into the settings, so it must never change */
enum class SaveFormat(val id: String, val mimeType: String, val extension: String) {
    JPG("jpg", "image/jpeg", "jpg"),
    PNG("png", "image/png", "png"),
}

/** @property percent the quality given to the JPG encoder */
enum class SaveQuality(val id: String, val percent: Int) { HIGH("high", 95), MEDIUM("medium", 85), SMALL("small", 70) }

enum class SaveSize(val id: String) { ORIGINAL("original"), HALF("half"), SOCIAL("social") }

/** How a photo is written. The last choice is kept for the next photo. */
data class SaveOptions(
    val format: SaveFormat = SaveFormat.JPG,
    val quality: SaveQuality = SaveQuality.HIGH,
    val size: SaveSize = SaveSize.ORIGINAL,
    val keepLocation: Boolean = true,
) {
    /** How much smaller than [width] x [height] the saved photo is. Never larger. */
    fun scale(width: Int, height: Int): Float = when (size) {
        SaveSize.ORIGINAL -> 1f
        SaveSize.HALF -> 0.5f
        SaveSize.SOCIAL -> minOf(1f, SOCIAL_EDGE / maxOf(width, height))
    }

    fun savedSize(width: Int, height: Int): Pair<Int, Int> {
        val scale = scale(width, height)
        return (width * scale).roundToInt().coerceAtLeast(1) to (height * scale).roundToInt().coerceAtLeast(1)
    }

    /**
     * A rough file size in bytes, judged by how large the original is for its number of pixels.
     *
     * Null when nothing can be said, as for PNG, which depends too much on what is in the photo.
     */
    fun estimatedBytes(originalBytes: Long, originalPixels: Long, width: Int, height: Int): Long? {
        if (format != SaveFormat.JPG || originalBytes <= 0 || originalPixels <= 0) return null
        val (savedWidth, savedHeight) = savedSize(width, height)
        val perPixel = (originalBytes.toDouble() / originalPixels).coerceIn(0.1, 0.9)
        val part = when (quality) {
            SaveQuality.HIGH -> 1.0
            SaveQuality.MEDIUM -> 0.5
            SaveQuality.SMALL -> 0.3
        }
        return (savedWidth.toLong() * savedHeight * perPixel * part).toLong()
    }

    companion object {
        /** Most sharing apps shrink anything larger than this. */
        const val SOCIAL_EDGE = 2048f
    }
}
