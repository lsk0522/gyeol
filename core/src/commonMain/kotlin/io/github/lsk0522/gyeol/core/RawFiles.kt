package io.github.lsk0522.gyeol.core

/** How many bytes [couldBeRaw] wants to see. */
const val RAW_START = 16

/**
 * Whether a file that begins with [start] could hold what a sensor saw, instead of a finished picture.
 *
 * Most cameras use the shape of a TIFF file with their own content. Whether it can be read shows only when it is tried.
 */
fun couldBeRaw(start: ByteArray): Boolean {
    val text = start.decodeToString(throwOnInvalidSequence = false)
    fun number(at: Int) = start.getOrElse(at) { 0 }.toInt() and 0xFF
    return when {
        // 42 is the mark of TIFF. Olympus and Panasonic have marks of their own.
        text.startsWith("II") -> number(2) in setOf(0x2A, 0x52, 0x55) || text.startsWith("HEAPCCDR", 6)
        text.startsWith("MM") -> number(3) == 0x2A || number(2) == 0x4F
        text.startsWith("FUJIFILMCCD-RAW") -> true
        text.startsWith("ftypcrx", 4) -> true
        text.startsWith("FOVb") || text.startsWith("\u0000MRM") -> true
        else -> false
    }
}
