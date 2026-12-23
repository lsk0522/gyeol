package io.github.lsk0522.gyeol.edit

import androidx.exifinterface.media.ExifInterface
import io.github.lsk0522.gyeol.core.file.PhotoFacts
import io.github.lsk0522.gyeol.core.file.TiffTags

/**
 * What [original] says about a photo, for files that Android cannot write such things into.
 *
 * @param original null to say only which program made the file
 */
internal fun factsFrom(original: ExifInterface?, withLocation: Boolean): PhotoFacts {
    val general = TiffTags().apply { text(305, "Gyeol") }
    if (original == null) return PhotoFacts(general)
    // Not called text, or the text of TiffTags would be taken instead of this one.
    fun TiffTags.copied(tag: Int, name: String) = original.getAttribute(name)?.takeIf { it.isNotBlank() }?.let { text(tag, it) }
    fun TiffTags.fraction(tag: Int, name: String) = original.getAttribute(name)?.let(::fractionsIn)?.firstOrNull()?.let { fractions(tag, it) }
    fun TiffTags.short(tag: Int, name: String) =
        original.getAttribute(name)?.toIntOrNull()?.takeIf { it in 0..65535 }?.let { shorts(tag, it) }
    general.copied(271, ExifInterface.TAG_MAKE)
    general.copied(272, ExifInterface.TAG_MODEL)
    general.copied(306, ExifInterface.TAG_DATETIME)
    general.copied(315, ExifInterface.TAG_ARTIST)
    general.copied(33432, ExifInterface.TAG_COPYRIGHT)
    val exposure = TiffTags().apply {
        data(36864, "0232".encodeToByteArray())
        // Android gives times as decimals, however they were written.
        original.getAttribute(ExifInterface.TAG_EXPOSURE_TIME)?.toDoubleOrNull()?.takeIf { it > 0 }?.let {
            fractions(33434, if (it < 1) 1_000_000L to (1_000_000 / it).toLong() else (it * 1000).toLong() to 1000L)
        }
        original.getAttribute(ExifInterface.TAG_F_NUMBER)?.toDoubleOrNull()?.takeIf { it > 0 }?.let {
            fractions(33437, (it * 100).toLong() to 100L)
        }
        short(34855, ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)
        copied(36867, ExifInterface.TAG_DATETIME_ORIGINAL)
        copied(36868, ExifInterface.TAG_DATETIME_DIGITIZED)
        copied(36880, ExifInterface.TAG_OFFSET_TIME)
        copied(36881, ExifInterface.TAG_OFFSET_TIME_ORIGINAL)
        fraction(37386, ExifInterface.TAG_FOCAL_LENGTH)
        short(41989, ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM)
        copied(42035, ExifInterface.TAG_LENS_MAKE)
        copied(42036, ExifInterface.TAG_LENS_MODEL)
    }
    val place = original.latLong?.takeIf { withLocation }?.let { (latitude, longitude) ->
        TiffTags().apply {
            bytes(0, 2, 3, 0, 0)
            text(1, if (latitude < 0) "S" else "N")
            fractions(2, *degrees(latitude))
            text(3, if (longitude < 0) "W" else "E")
            fractions(4, *degrees(longitude))
            val altitude = original.getAltitude(Double.NaN)
            if (!altitude.isNaN()) {
                bytes(5, if (altitude < 0) 1 else 0)
                fractions(6, (Math.abs(altitude) * 100).toLong() to 100L)
            }
        }
    }
    return PhotoFacts(general, exposure, place)
}

private fun fractionsIn(text: String): List<Pair<Long, Long>> = text.split(',').mapNotNull { one ->
    val top = one.substringBefore('/').trim().toLongOrNull()
    val bottom = one.substringAfter('/', "").trim().toLongOrNull()
    if (top != null && bottom != null && bottom != 0L && top >= 0) top to bottom else null
}

private fun degrees(value: Double): Array<Pair<Long, Long>> {
    val seconds = Math.round(Math.abs(value) * 3600 * 10_000)
    val whole = 3600 * 10_000L
    return arrayOf(seconds / whole to 1L, seconds % whole / 600_000 to 1L, seconds % 600_000 to 10_000L)
}
