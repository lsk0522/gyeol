package io.github.lsk0522.gyeol.core.file

/**
 * A few rows of a picture with 16 bits for each red, green and blue, lowest byte first.
 *
 * All parts but the last one of a picture have equally many rows.
 */
typealias Rows = Sequence<ByteArray>

/** What to say about a photo besides its pixels: general things, and what the EXIF standard keeps in lists of its own. */
class PhotoFacts(val general: TiffTags = TiffTags(), val exposure: TiffTags? = null, val location: TiffTags? = null)

/** Writes a picture with 16 bits for each colour. Returns what belongs into the hole at [TiffWriter.START_AT]. */
fun writeTiff(
    width: Int, height: Int, rowsPerPart: Int, rows: Rows, colors: PictureColors, facts: PhotoFacts,
    pack: (ByteArray) -> ByteArray, sink: (ByteArray) -> Unit,
): ByteArray {
    val writer = TiffWriter(sink)
    // Differences between neighbours are small and pack better.
    val parts = rows.map { part -> pack(differences(part, width)).let { writer.add(it) to it.size.toLong() } }.toList()
    val tags = facts.general.also { facts.addTo(it, writer) }
    tags.picture(width, height, rowsPerPart, parts, compression = 8)
    tags.shorts(PHOTOMETRIC, 2)
    tags.shorts(317, 2)
    tags.data(34675, colors.profile())
    return writer.start(writer.add(tags))
}

/**
 * Writes a photo that raw converters can go on with: evenly counted light, reaching up to [headroom] times white.
 *
 * Returns what belongs into the hole at [TiffWriter.START_AT].
 *
 * @param rows light from 0 to 65535, where the largest number stands for [headroom]
 * @param preview the same as a JPG file, for galleries
 */
fun writeDng(
    width: Int, height: Int, rowsPerPart: Int, rows: Rows, headroom: Float, colors: PictureColors,
    preview: ByteArray, previewWidth: Int, previewHeight: Int, facts: PhotoFacts, sink: (ByteArray) -> Unit,
): ByteArray {
    val writer = TiffWriter(sink)
    val shown = writer.add(preview) to preview.size.toLong()
    val parts = rows.map { writer.add(it) to it.size.toLong() }.toList()

    val main = TiffTags()
    main.longs(SUBFILE_TYPE, 0)
    main.picture(width, height, rowsPerPart, parts, compression = 1)
    main.shorts(PHOTOMETRIC, 34892)
    main.longs(50717, 65535, 65535, 65535)
    val subList = writer.add(main)

    val tags = facts.general.also { facts.addTo(it, writer) }
    tags.longs(SUBFILE_TYPE, 1)
    tags.picture(previewWidth, previewHeight, previewHeight, listOf(shown), compression = 7, bits = 8)
    tags.shorts(PHOTOMETRIC, 6)
    tags.longs(330, subList)
    tags.bytes(50706, 1, 4, 0, 0)
    tags.bytes(50707, 1, 1, 0, 0)
    tags.text(50708, GYEOL_CAMERA)
    tags.decimals(50721, *colors.fromLight)
    tags.decimals(50728, 1f, 1f, 1f)
    tags.decimals(50730, kotlin.math.log2(headroom))
    // Daylight.
    tags.shorts(50778, 21)
    return writer.start(writer.add(tags))
}

/** How photos call themselves that this app has made out of others. Their light needs no guessing. */
const val GYEOL_CAMERA = "Gyeol"

private const val SUBFILE_TYPE = 254
private const val PHOTOMETRIC = 262

private fun PhotoFacts.addTo(tags: TiffTags, writer: TiffWriter) {
    exposure?.let { tags.longs(34665, writer.add(it)) }
    location?.let { tags.longs(34853, writer.add(it)) }
}

private fun TiffTags.picture(
    width: Int, height: Int, rowsPerPart: Int, parts: List<Pair<Long, Long>>, compression: Int, bits: Int = 16,
) {
    longs(256, width.toLong())
    longs(257, height.toLong())
    shorts(258, bits, bits, bits)
    shorts(259, compression)
    longs(273, *parts.map { it.first }.toLongArray())
    shorts(274, 1)
    shorts(277, 3)
    longs(278, rowsPerPart.toLong())
    longs(279, *parts.map { it.second }.toLongArray())
    shorts(284, 1)
}

/** Each number minus the one to the left of it, for rows of [width] pixels. */
private fun differences(rows: ByteArray, width: Int): ByteArray {
    val result = rows.copyOf()
    val row = width * 6
    for (start in rows.indices step row) {
        for (at in start + 6 until minOf(start + row, rows.size) step 2) {
            val here = (rows[at].toInt() and 0xFF) or (rows[at + 1].toInt() shl 8)
            val left = (rows[at - 6].toInt() and 0xFF) or (rows[at - 5].toInt() shl 8)
            val apart = here - left
            result[at] = apart.toByte()
            result[at + 1] = (apart shr 8).toByte()
        }
    }
    return result
}
