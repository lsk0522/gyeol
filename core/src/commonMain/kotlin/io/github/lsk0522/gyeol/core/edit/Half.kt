package io.github.lsk0522.gyeol.core.edit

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
