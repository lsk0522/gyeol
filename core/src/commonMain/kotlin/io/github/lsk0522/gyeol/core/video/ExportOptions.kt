package io.github.lsk0522.gyeol.core.video

import kotlin.math.pow
import kotlin.math.roundToInt

/** @property edge the longest that the shorter side may be. Ids are written into the settings and must never change. */
enum class VideoSize(val id: String, val edge: Int) {
    ORIGINAL("original", Int.MAX_VALUE), UHD("uhd", 2160), FULL_HD("full_hd", 1080), HD("hd", 720);

    companion object {
        /** The ones that change something. More pixels than there are would only make the file larger. */
        fun choicesFor(width: Int, height: Int): List<VideoSize> =
            entries.filter { it == ORIGINAL || it.edge < minOf(width, height) }
    }
}

/** @property rate the most frames in a second */
enum class VideoRate(val id: String, val rate: Int) {
    ORIGINAL("original", Int.MAX_VALUE), SIXTY("60", 60), THIRTY("30", 30), FILM("24", 24),
}

/** @property bits for each pixel of a video with 30 frames in a second */
enum class VideoQuality(val id: String, val bits: Double) { HIGH("high", 0.2), MEDIUM("medium", 0.11), SMALL("small", 0.055) }

/** @property need how much of the data of H.264 is needed for the same quality */
enum class VideoFormat(val id: String, val mimeType: String, val need: Double) {
    H264("h264", "video/avc", 1.0), H265("h265", "video/hevc", 0.65),
}

/** How a video is written. The last choice is kept for the next one. */
data class ExportOptions(
    val size: VideoSize = VideoSize.ORIGINAL,
    val rate: VideoRate = VideoRate.ORIGINAL,
    val quality: VideoQuality = VideoQuality.HIGH,
    val format: VideoFormat = VideoFormat.H264,
    val keepLocation: Boolean = true,
) {
    /** Never larger than [width] x [height]. Both sides are even, because videos store colours for two pixels at once. */
    fun savedSize(width: Int, height: Int): Pair<Int, Int> {
        val scale = minOf(1.0, size.edge.toDouble() / minOf(width, height))
        fun even(value: Int) = ((value * scale / 2).roundToInt() * 2).coerceAtMost(value / 2 * 2).coerceAtLeast(2)
        return even(width) to even(height)
    }

    /** Frames in a second of a video that has [original], where zero means that nobody knows. */
    fun savedRate(original: Float): Float = (if (original > 0) original else 30f).coerceAtMost(rate.rate.toFloat())

    fun bitsPerSecond(width: Int, height: Int, original: Float): Int {
        val (savedWidth, savedHeight) = savedSize(width, height)
        // Twice as many frames do not need twice the data, because they are more alike.
        val frames = 30 * (savedRate(original) / 30.0).pow(0.7)
        return (savedWidth.toDouble() * savedHeight * frames * quality.bits * format.need)
            .coerceIn(MIN_BITS, MAX_BITS).roundToInt()
    }

    /** A rough file size in bytes. */
    fun estimatedBytes(width: Int, height: Int, original: Float, length: Long, hasSound: Boolean): Long {
        val sound = if (hasSound) SOUND_BITS else 0
        return ((bitsPerSecond(width, height, original) + sound) / 8.0 * length / SECOND).toLong()
    }

    companion object {
        const val SOUND_BITS = 192_000
        private const val MIN_BITS = 500_000.0
        private const val MAX_BITS = 120_000_000.0
    }
}
