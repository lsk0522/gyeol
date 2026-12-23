package io.github.lsk0522.gyeol.core.edit

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * A colour taken apart the way eyes see it (Björn Ottosson, "Oklab"): turning the hue keeps it equally bright.
 *
 * @property a from green to red
 * @property b from blue to yellow
 */
data class Oklab(val brightness: Float, val a: Float, val b: Float) {
    /** How strong the colour is. Grey is 0 and the strongest colours of a screen are near 0.3. */
    val strength: Float get() = hypot(a, b)

    /** In degrees, 0 until 360. Red is near 29, yellow near 110, green near 142 and blue near 264. */
    val hue: Float get() = (atan2(b, a) * 180 / PI.toFloat()).let { if (it < 0) it + 360 else it }

    /** Red, green and blue light. Can reach outside of 0..1 for colours a screen cannot show. */
    fun toLight(): FloatArray {
        val l = cube(brightness + 0.3963377774f * a + 0.2158037573f * b)
        val m = cube(brightness - 0.1055613458f * a - 0.0638541728f * b)
        val s = cube(brightness - 0.0894841775f * a - 1.2914855480f * b)
        return floatArrayOf(
            4.0767416621f * l - 3.3077115913f * m + 0.2309699292f * s,
            -1.2684380046f * l + 2.6097574011f * m - 0.3413193965f * s,
            -0.0041960863f * l - 0.7034186147f * m + 1.7076147010f * s,
        )
    }

    companion object {
        fun ofLight(red: Float, green: Float, blue: Float): Oklab {
            val l = cbrt(0.4122214708f * red + 0.5363325363f * green + 0.0514459929f * blue)
            val m = cbrt(0.2119034982f * red + 0.6806995451f * green + 0.1073969566f * blue)
            val s = cbrt(0.0883024619f * red + 0.2817188376f * green + 0.6299787005f * blue)
            return Oklab(
                0.2104542553f * l + 0.7936177850f * m - 0.0040720468f * s,
                1.9779984951f * l - 2.4285922050f * m + 0.4505937099f * s,
                0.0259040371f * l + 0.7827717662f * m - 0.8086757660f * s,
            )
        }

        fun of(brightness: Float, strength: Float, hue: Float): Oklab {
            val angle = hue * PI.toFloat() / 180
            return Oklab(brightness, strength * cos(angle), strength * sin(angle))
        }

        private fun cube(value: Float) = value * value * value
    }
}
