package io.github.lsk0522.gyeol.core.edit

import kotlin.math.roundToInt

/**
 * @property id written into the settings, so it must never change
 * @property isFine whether it holds 16 bits for each colour instead of 8
 */
enum class SaveFormat(val id: String, val mimeType: String, val extension: String, val isFine: Boolean = false) {
    JPG("jpg", "image/jpeg", "jpg"),
    PNG("png", "image/png", "png"),
    TIFF("tiff", "image/tiff", "tif", isFine = true),
    DNG("dng", "image/x-adobe-dng", "dng", isFine = true),
}

/** @property percent the quality given to the JPG encoder */
enum class SaveQuality(val id: String, val percent: Int) { HIGH("high", 95), MEDIUM("medium", 85), SMALL("small", 70) }

enum class SaveSize(val id: String) { ORIGINAL("original"), HALF("half"), SOCIAL("social") }

/**
 * How a photo is written. The last choice is kept for the next photo.
 *
 * @property keepsHdr whether a JPG also says how much brighter HDR screens show each place, if that is known
 * @property keepsDetails whether the file says when and with what the photo was taken
 */
data class SaveOptions(
    val format: SaveFormat = SaveFormat.JPG,
    val quality: SaveQuality = SaveQuality.HIGH,
    val size: SaveSize = SaveSize.ORIGINAL,
    val keepLocation: Boolean = true,
    val keepsHdr: Boolean = true,
    val keepsDetails: Boolean = true,
    val watermark: Watermark = Watermark(),
) {
    /**
     * How large the saved photo is, measured against [width] x [height].
     *
     * @param enlarges whether an image model doubles the size first
     */
    fun scale(width: Int, height: Int, enlarges: Boolean = false): Float {
        val full = if (enlarges && 4L * width * height <= MOST_PIXELS) 2f else 1f
        return when (size) {
            SaveSize.ORIGINAL -> full
            SaveSize.HALF -> full / 2
            SaveSize.SOCIAL -> minOf(full, SOCIAL_EDGE / maxOf(width, height))
        }
    }

    fun savedSize(width: Int, height: Int, enlarges: Boolean = false): Pair<Int, Int> {
        val scale = scale(width, height, enlarges)
        return (width * scale).roundToInt().coerceAtLeast(1) to (height * scale).roundToInt().coerceAtLeast(1)
    }

    /**
     * A rough file size in bytes, judged by how large the original is for its number of pixels.
     *
     * Null when nothing can be said, as for PNG and TIFF, which depend too much on what is in the photo.
     */
    fun estimatedBytes(originalBytes: Long, originalPixels: Long, width: Int, height: Int, enlarges: Boolean = false): Long? {
        val (savedWidth, savedHeight) = savedSize(width, height, enlarges)
        if (format == SaveFormat.DNG) return savedWidth * 6L * savedHeight
        if (format != SaveFormat.JPG || originalBytes <= 0 || originalPixels <= 0) return null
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

        /** Larger pictures than this open nowhere, and no phone has the memory to make them. */
        const val MOST_PIXELS = 110_000_000L
    }
}
