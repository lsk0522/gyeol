package io.github.lsk0522.gyeol.core.file

import kotlin.math.roundToInt

/**
 * The colours that the numbers of a picture stand for. Both kinds spread brightness in the same way.
 *
 * @property toProfile red, green and blue as light under the lamp that colour profiles are made for (D50)
 * @property fromLight from light under daylight (D65) to red, green and blue, row by row
 */
enum class PictureColors(val title: String, internal val toProfile: FloatArray, val fromLight: FloatArray) {
    SRGB(
        "sRGB",
        floatArrayOf(0.43607f, 0.22249f, 0.01392f, 0.38515f, 0.71687f, 0.09708f, 0.14307f, 0.06061f, 0.71410f),
        floatArrayOf(3.2405f, -1.5371f, -0.4985f, -0.9693f, 1.8760f, 0.0416f, 0.0556f, -0.2040f, 1.0572f),
    ),
    DISPLAY_P3(
        "Display P3",
        floatArrayOf(0.51512f, 0.24120f, -0.00105f, 0.29198f, 0.69225f, 0.04189f, 0.15710f, 0.06657f, 0.78407f),
        floatArrayOf(2.4935f, -0.9314f, -0.4027f, -0.8295f, 1.7627f, 0.0236f, 0.0358f, -0.0762f, 0.9569f),
    ),
    ;

    /** An ICC profile, which tells other programs about these colours. */
    fun profile(): ByteArray {
        val curve = text("para") + big(4, 0) + big(2, 3) + big(2, 0) +
            listOf(2.4f, 1 / 1.055f, 0.055f / 1.055f, 1 / 12.92f, 0.04045f).map(::fixed).reduce(ByteArray::plus)
        val tags = listOf(
            "desc" to words(title), "cprt" to words("Free to use"),
            "wtpt" to xyz(0.9642f, 1f, 0.8249f),
            "rXYZ" to xyz(toProfile[0], toProfile[1], toProfile[2]),
            "gXYZ" to xyz(toProfile[3], toProfile[4], toProfile[5]),
            "bXYZ" to xyz(toProfile[6], toProfile[7], toProfile[8]),
            "rTRC" to curve, "gTRC" to curve, "bTRC" to curve,
        )
        var list = big(4, tags.size)
        var data = ByteArray(0)
        val start = 128 + 4 + 12 * tags.size
        for ((name, value) in tags) {
            list += text(name) + big(4, start + data.size) + big(4, value.size)
            data += value + ByteArray(-value.size and 3)
        }
        val head = big(4, start + data.size) + big(4, 0) + big(4, 0x04300000) + text("mntrRGB XYZ ") +
            // Any valid date.
            listOf(2026, 1, 1, 0, 0, 0).map { big(2, it) }.reduce(ByteArray::plus) + text("acsp") + ByteArray(28) +
            fixed(0.9642f) + fixed(1f) + fixed(0.8249f)
        return head.copyOf(128) + list + data
    }

    private fun text(value: String) = value.encodeToByteArray()
    private fun big(count: Int, value: Int) = lowBytes(count, value.toLong()).reversedArray()
    private fun fixed(value: Float) = big(4, (value * 65536).roundToInt())
    private fun xyz(x: Float, y: Float, z: Float) = text("XYZ ") + big(4, 0) + fixed(x) + fixed(y) + fixed(z)

    private fun words(value: String) = text("mluc") + big(4, 0) + big(4, 1) + big(4, 12) + text("enUS") +
        big(4, value.length * 2) + big(4, 28) + value.map { big(2, it.code) }.reduce(ByteArray::plus)
}
