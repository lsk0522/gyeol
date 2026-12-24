package io.github.lsk0522.gyeol.core.edit

import kotlin.math.roundToInt

/** The bits of [value] as a floating point number of 16 bits, which graphics chips read. Too large ones become the largest. */
fun toHalf(value: Float): Short {
    val bits = value.toRawBits()
    val sign = bits ushr 16 and 0x8000
    val size = bits and 0x7FFFFFFF
    val half = when {
        size >= 0x477FE000 -> 0x7BFF
        // Half of the last bit is added for rounding. The exponents of both kinds start at different numbers.
        size >= 0x38800000 -> size - 0x38000000 + 0x1000 ushr 13
        // Too small for an exponent of its own: counted in steps of 2^-24.
        else -> (Float.fromBits(size) * 16777216f + 0.5f).toInt()
    }
    return (sign or half).toShort()
}

/** The number that the [bits] of a floating point number of 16 bits stand for. */
fun fromHalf(bits: Short): Float {
    val all = bits.toInt() and 0xFFFF
    val exponent = all ushr 10 and 0x1F
    val rest = all and 0x3FF
    val size = when (exponent) {
        0 -> rest / 16777216f
        31 -> if (rest == 0) Float.POSITIVE_INFINITY else Float.NaN
        else -> Float.fromBits((exponent + 112 shl 23) or (rest shl 13))
    }
    return if (all and 0x8000 == 0) size else -size
}

/** Both ways between the [RawTone.fine] and the [RawTone.plain] look of the same photo. */
object HeldBack {
    /** The byte for each half float. */
    fun plainOfFine(headroom: Float): ByteArray {
        val rolled = Exposure(0, headroom)
        return ByteArray(RawTone.STEPS) {
            val value = fromHalf(it.toShort())
            if (value > 0 && value < 65536) (toValue(rolled(toLight(value))) * 255).roundToInt().coerceIn(0, 255).toByte() else 0
        }
    }

    /** The half float for each byte. */
    fun fineOfPlain(headroom: Float): ShortArray {
        val rolled = Exposure(0, headroom)
        return ShortArray(256) { toHalf(toValue(rolled.undo(toLight(it / 255f)).coerceAtMost(headroom))) }
    }
}
