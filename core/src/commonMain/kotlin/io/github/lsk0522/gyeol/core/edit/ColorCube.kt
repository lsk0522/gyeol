package io.github.lsk0522.gyeol.core.edit

/**
 * What becomes of every colour, known for [size] steps of red, green and blue.
 *
 * @property values red, green and blue for each step, with red going fastest
 */
class ColorCube(val size: Int, val values: FloatArray) {
    init {
        require(size in 2..MAX_SIZE && values.size == size * size * size * 3) { "$size steps, ${values.size} values" }
    }

    /** Changes [color] in place. It has to lie within 0..1. */
    fun apply(color: FloatArray) {
        val last = size - 1
        val r = color[0] * last
        val g = color[1] * last
        val b = color[2] * last
        val r0 = r.toInt().coerceIn(0, last - 1)
        val g0 = g.toInt().coerceIn(0, last - 1)
        val b0 = b.toInt().coerceIn(0, last - 1)
        val fr = r - r0
        val fg = g - g0
        val fb = b - b0
        val here = (r0 + size * (g0 + size * b0)) * 3
        val stepG = size * 3
        val stepB = size * size * 3
        // Between the four corners of a tetrahedron, which keeps greys grey.
        val far = here + 3 + stepG + stepB
        val second: Int
        val third: Int
        val high: Float
        val middle: Float
        val low: Float
        if (fr >= fg) {
            when {
                fg >= fb -> { second = here + 3; third = here + 3 + stepG; high = fr; middle = fg; low = fb }
                fr >= fb -> { second = here + 3; third = here + 3 + stepB; high = fr; middle = fb; low = fg }
                else -> { second = here + stepB; third = here + 3 + stepB; high = fb; middle = fr; low = fg }
            }
        } else {
            when {
                fb >= fg -> { second = here + stepB; third = here + stepG + stepB; high = fb; middle = fg; low = fr }
                fb >= fr -> { second = here + stepG; third = here + stepG + stepB; high = fg; middle = fb; low = fr }
                else -> { second = here + stepG; third = here + 3 + stepG; high = fg; middle = fr; low = fb }
            }
        }
        for (i in 0..2) {
            color[i] = values[here + i] * (1 - high) + values[second + i] * (high - middle) +
                values[third + i] * (middle - low) + values[far + i] * low
        }
    }

    /** How far each step moves, four numbers each. Small numbers survive the coarse format of the graphics chip. */
    fun moves(): FloatArray {
        val moves = FloatArray(size * size * size * 4)
        var at = 0
        for (b in 0 until size) for (g in 0 until size) for (r in 0 until size) {
            moves[at * 4] = values[at * 3] - r / (size - 1f)
            moves[at * 4 + 1] = values[at * 3 + 1] - g / (size - 1f)
            moves[at * 4 + 2] = values[at * 3 + 2] - b / (size - 1f)
            at++
        }
        return moves
    }

    /** Two bytes for each value, after one for the size. */
    fun toBytes(): ByteArray {
        val bytes = ByteArray(1 + values.size * 2)
        bytes[0] = size.toByte()
        values.forEachIndexed { index, value ->
            val whole = (value * 65535 + 0.5f).toInt()
            bytes[1 + index * 2] = (whole shr 8).toByte()
            bytes[2 + index * 2] = whole.toByte()
        }
        return bytes
    }

    companion object {
        /** Null when they were not made by [toBytes]. */
        fun ofBytes(bytes: ByteArray): ColorCube? {
            val size = bytes.firstOrNull()?.toInt() ?: return null
            if (size !in 2..MAX_SIZE || bytes.size != 1 + size * size * size * 6) return null
            return ColorCube(
                size,
                FloatArray(size * size * size * 3) {
                    ((bytes[1 + it * 2].toInt() and 0xFF shl 8) or (bytes[2 + it * 2].toInt() and 0xFF)) / 65535f
                },
            )
        }

        const val MAX_SIZE = 65

        /**
         * Reads a ".cube" file, the kind that most programs exchange. Null when it is something else or damaged.
         *
         * Files with one curve for each colour work too.
         */
        fun parse(text: String): ColorCube? {
            var size = 0
            var curves = 0
            var low = floatArrayOf(0f, 0f, 0f)
            var high = floatArrayOf(1f, 1f, 1f)
            val values = ArrayList<Float>()
            for (line in text.lineSequence()) {
                val words = line.trim().split(' ', '\t').filter { it.isNotEmpty() }
                val first = words.firstOrNull() ?: continue
                if (first.startsWith("#")) continue
                fun three(from: Int): FloatArray? {
                    if (words.size < from + 3) return null
                    val numbers = List(3) { words[from + it].toFloatOrNull()?.takeIf(Float::isFinite) ?: return null }
                    return numbers.toFloatArray()
                }
                when (first) {
                    "LUT_3D_SIZE" -> size = words.getOrNull(1)?.toIntOrNull() ?: return null
                    "LUT_1D_SIZE" -> curves = words.getOrNull(1)?.toIntOrNull() ?: return null
                    "DOMAIN_MIN" -> low = three(1) ?: return null
                    "DOMAIN_MAX" -> high = three(1) ?: return null
                    else -> if (first[0].isDigit() || first[0] in "-+.") {
                        if (values.size > MAX_SIZE * MAX_SIZE * MAX_SIZE * 3) return null
                        three(0)?.forEach { values += it } ?: return null
                    }
                }
            }
            if ((0..2).any { high[it] <= low[it] }) return null
            return when {
                size in 2..MAX_SIZE && values.size == size * size * size * 3 -> {
                    val cube = ColorCube(size, FloatArray(values.size) { values[it].coerceIn(0f, 1f) })
                    if (low.all { it == 0f } && high.all { it == 1f }) cube else cube.stretched(low, high)
                }
                size == 0 && curves in 2..MAX_CURVE && values.size == curves * 3 -> ofCurves(curves, values, low, high)
                else -> null
            }
        }

        private const val MAX_CURVE = 65536

        /** Makes [change] of every step. */
        internal inline fun of(size: Int, change: (FloatArray) -> Unit): ColorCube {
            val values = FloatArray(size * size * size * 3)
            val color = FloatArray(3)
            var at = 0
            for (b in 0 until size) for (g in 0 until size) for (r in 0 until size) {
                color[0] = r / (size - 1f)
                color[1] = g / (size - 1f)
                color[2] = b / (size - 1f)
                change(color)
                color.copyInto(values, at)
                at += 3
            }
            return ColorCube(size, values)
        }

        private fun ofCurves(size: Int, values: List<Float>, low: FloatArray, high: FloatArray) = of(MAX_SIZE) { color ->
            for (i in 0..2) {
                val at = ((color[i] - low[i]) / (high[i] - low[i])).coerceIn(0f, 1f) * (size - 1)
                val step = at.toInt().coerceAtMost(size - 2)
                val before = values[step * 3 + i]
                color[i] = (before + (values[step * 3 + 3 + i] - before) * (at - step)).coerceIn(0f, 1f)
            }
        }

        /** The same for colours from 0 to 1, when the file was made for [low] to [high]. */
        private fun ColorCube.stretched(low: FloatArray, high: FloatArray) = of(size) { color ->
            for (i in 0..2) color[i] = ((color[i] - low[i]) / (high[i] - low[i])).coerceIn(0f, 1f)
            apply(color)
        }
    }
}
