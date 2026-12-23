package io.github.lsk0522.gyeol.core

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/** An opaque sRGB colour stored as 0xRRGGBB. */
data class Rgb(val value: Int) {
    init {
        require(value in 0..0xFFFFFF) { "Not a 24-bit colour: $value" }
    }

    val red: Int get() = value shr 16
    val green: Int get() = value shr 8 and 0xFF
    val blue: Int get() = value and 0xFF

    fun toHex(): String = "#" + value.toString(16).uppercase().padStart(6, '0')

    /** Keeps [fraction] of each channel, which darkens the colour. */
    fun darken(fraction: Float): Rgb = of(red * fraction / 255f, green * fraction / 255f, blue * fraction / 255f)

    /** WCAG contrast ratio, from 1 (same) to 21 (black on white). */
    fun contrastWith(other: Rgb): Double {
        val a = luminance()
        val b = other.luminance()
        return (max(a, b) + 0.05) / (min(a, b) + 0.05)
    }

    private fun luminance(): Double {
        fun linear(channel: Int): Double {
            val c = channel / 255.0
            return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * linear(red) + 0.7152 * linear(green) + 0.0722 * linear(blue)
    }

    companion object {
        /** Builds a colour from channels between 0 and 1. */
        fun of(red: Float, green: Float, blue: Float): Rgb {
            fun channel(v: Float) = (v * 255).roundToInt().coerceIn(0, 255)
            return Rgb(channel(red) shl 16 or (channel(green) shl 8) or channel(blue))
        }

        /** Reads "#0B7A4B" or "0b7a4b"; null for anything else. */
        fun parse(text: String): Rgb? {
            val digits = text.trim().removePrefix("#")
            if (digits.length != 6 || digits.any { it.digitToIntOrNull(16) == null }) return null
            return Rgb(digits.toInt(16))
        }
    }
}

/** Hue in degrees, saturation and value between 0 and 1: the form the colour picker works in. */
data class Hsv(val hue: Float, val saturation: Float, val value: Float) {
    fun toRgb(): Rgb {
        val chroma = value * saturation
        return fromHue(hue, chroma, value - chroma)
    }
}

/** Hue in degrees, saturation and lightness between 0 and 1: used to change lightness and keep the hue. */
internal data class Hsl(val hue: Float, val saturation: Float, val lightness: Float) {
    fun toRgb(): Rgb {
        val chroma = (1 - abs(2 * lightness - 1)) * saturation
        return fromHue(hue, chroma, lightness - chroma / 2)
    }
}

fun Rgb.toHsv(): Hsv {
    val high = maxOf(red, green, blue) / 255f
    val low = minOf(red, green, blue) / 255f
    return Hsv(hue(), if (high == 0f) 0f else (high - low) / high, high)
}

internal fun Rgb.toHsl(): Hsl {
    val high = maxOf(red, green, blue) / 255f
    val low = minOf(red, green, blue) / 255f
    val lightness = (high + low) / 2
    val saturation = if (high == low) 0f else (high - low) / (1 - abs(2 * lightness - 1))
    return Hsl(hue(), saturation, lightness)
}

private fun Rgb.hue(): Float {
    val high = maxOf(red, green, blue)
    val spread = (high - minOf(red, green, blue)).toFloat()
    if (spread == 0f) return 0f
    val sector = when (high) {
        red -> (green - blue) / spread
        green -> (blue - red) / spread + 2
        else -> (red - green) / spread + 4
    }
    return (sector * 60 + 360) % 360
}

private fun fromHue(hue: Float, chroma: Float, base: Float): Rgb {
    val sector = (hue % 360 + 360) % 360 / 60
    val middle = chroma * (1 - abs(sector % 2 - 1))
    val (r, g, b) = when (sector.toInt()) {
        0 -> Triple(chroma, middle, 0f)
        1 -> Triple(middle, chroma, 0f)
        2 -> Triple(0f, chroma, middle)
        3 -> Triple(0f, middle, chroma)
        4 -> Triple(middle, 0f, chroma)
        else -> Triple(chroma, 0f, middle)
    }
    return Rgb.of(r + base, g + base, b + base)
}
