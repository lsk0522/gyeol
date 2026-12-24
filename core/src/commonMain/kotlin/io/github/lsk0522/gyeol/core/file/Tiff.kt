package io.github.lsk0522.gyeol.core.file

import kotlin.math.roundToInt

/**
 * Writes the kind of file that TIFF pictures and DNG photos are, from front to back.
 *
 * Pictures come before the lists that describe them, so their size need not be known beforehand. That leaves one hole:
 * the four bytes from [START_AT] have to be filled with [start] at the end.
 */
class TiffWriter(private val sink: (ByteArray) -> Unit) {
    private var length = 0L

    init {
        put(byteArrayOf(0x49, 0x49, 0x2A, 0, 0, 0, 0, 0))
    }

    private fun put(bytes: ByteArray) {
        sink(bytes)
        length += bytes.size
    }

    /** Appends [bytes] and tells where they are. */
    fun add(bytes: ByteArray): Long {
        if (length % 2 == 1L) put(ByteArray(1))
        // The places in such a file are numbers of 32 bits.
        if (length + bytes.size > 0xFFFFFFFFL) throw FileTooLargeException()
        return length.also { put(bytes) }
    }

    /** Appends a list of what is known about a picture and tells where it is. */
    fun add(tags: TiffTags): Long {
        val entries = tags.all.entries.sortedBy { it.key }.map { (tag, value) ->
            // Up to four bytes stand in the list itself.
            val place = if (value.bytes.size <= 4) value.bytes.copyOf(4) else lowBytes(4, add(value.bytes))
            lowBytes(2, tag.toLong()) + lowBytes(2, value.type.toLong()) + lowBytes(4, value.count.toLong()) + place
        }
        return add(lowBytes(2, entries.size.toLong()) + entries.fold(ByteArray(0), ByteArray::plus) + ByteArray(4))
    }

    /** The four bytes that say where the [first] list is. */
    fun start(first: Long): ByteArray = lowBytes(4, first)

    companion object {
        const val START_AT = 4L
    }
}

class FileTooLargeException : Exception("The picture is too large for this kind of file")

/** What is known about a picture, by the numbers that the TIFF, EXIF and DNG standards give to everything. */
class TiffTags {
    internal class Value(val type: Int, val count: Int, val bytes: ByteArray)

    internal val all = HashMap<Int, Value>()

    fun bytes(tag: Int, vararg values: Int) = set(tag, 1, values.size, values.map { it.toByte() }.toByteArray())

    fun text(tag: Int, value: String) = (value.encodeToByteArray() + 0).let { set(tag, 2, it.size, it) }

    fun shorts(tag: Int, vararg values: Int) = set(tag, 3, values.size, joined(values.map { lowBytes(2, it.toLong()) }))

    fun longs(tag: Int, vararg values: Long) = set(tag, 4, values.size, joined(values.map { lowBytes(4, it) }))

    /** Fractions, each as the number above and the number below the line. */
    fun fractions(tag: Int, vararg values: Pair<Long, Long>) =
        set(tag, 5, values.size, joined(values.map { lowBytes(4, it.first) + lowBytes(4, it.second) }))

    /** Numbers with four digits after the point, which can be below zero. */
    fun decimals(tag: Int, vararg values: Float) =
        set(tag, 10, values.size, joined(values.map { lowBytes(4, (it * 10000).roundToInt().toLong()) + lowBytes(4, 10000) }))

    /** Anything else. */
    fun data(tag: Int, value: ByteArray) = set(tag, 7, value.size, value)

    private fun set(tag: Int, type: Int, count: Int, bytes: ByteArray) {
        all[tag] = Value(type, count, bytes)
    }

    private fun joined(parts: List<ByteArray>): ByteArray {
        val result = ByteArray(parts.sumOf { it.size })
        parts.fold(0) { at, part -> part.copyInto(result, at).let { at + part.size } }
        return result
    }
}

/** The lowest [count] bytes of [value], lowest first. */
internal fun lowBytes(count: Int, value: Long) = ByteArray(count) { (value shr 8 * it).toByte() }
