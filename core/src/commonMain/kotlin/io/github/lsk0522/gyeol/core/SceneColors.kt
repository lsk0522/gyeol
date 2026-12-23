package io.github.lsk0522.gyeol.core

/** What the app sees in a photo. [id] is what gets saved, so never change an existing one. */
enum class Scene(val id: String, val light: Rgb, val dark: Rgb) {
    LANDSCAPE("landscape", Rgb(0x0B7A4B), Rgb(0x4FD698)),
    PORTRAIT("portrait", Rgb(0xC2314F), Rgb(0xFF93A6)),
    NIGHT("night", Rgb(0x4038B8), Rgb(0xABA6FF)),
    LOW_LIGHT("low_light", Rgb(0x7A3E9D), Rgb(0xDBA6F7)),
    OVEREXPOSED("overexposed", Rgb(0xA85400), Rgb(0xFFB65E)),
    OTHER("other", Rgb(0x4B525A), Rgb(0xC3C8CE)),
}

/** A colour ready to draw: the fill, its solid bottom edge and the text on top of it. */
data class Accent(val fill: Rgb, val edge: Rgb, val content: Rgb)

/** The colour of each scene. Only the scenes the user changed are in [custom]. */
data class SceneColors(val custom: Map<Scene, Rgb> = emptyMap()) {

    /** The colour as picked, before it is adjusted for the screen mode. */
    fun picked(scene: Scene): Rgb = custom[scene] ?: scene.light

    fun with(scene: Scene, color: Rgb): SceneColors = SceneColors(custom + (scene to color))

    fun accent(scene: Scene, dark: Boolean): Accent {
        val fill = custom[scene]?.let { readable(it, dark) } ?: if (dark) scene.dark else scene.light
        return Accent(
            fill = fill,
            edge = fill.darken(if (dark) DARK_EDGE else LIGHT_EDGE),
            content = if (dark) DARK_CONTENT else LIGHT_CONTENT,
        )
    }

    companion object {
        private val LIGHT_CONTENT = Rgb(0xFFFFFF)
        private val DARK_CONTENT = Rgb(0x121417)
        private const val LIGHT_EDGE = 0.62f
        private const val DARK_EDGE = 0.58f

        /** 4.5 is the WCAG AA minimum for text. Dark screens use a softer, brighter fill. */
        private const val LIGHT_CONTRAST = 4.5
        private const val DARK_CONTRAST = 8.6
        private const val STEP = 0.005f

        /** Suggested colours, already dark enough for white text. */
        val Palette: List<Rgb> = listOf(
            0f to .7f, 15f to .8f, 32f to .95f, 48f to .95f, 75f to .8f, 110f to .6f,
            150f to .8f, 172f to .85f, 192f to .86f, 208f to .8f, 225f to .65f, 245f to .55f,
            265f to .5f, 285f to .45f, 310f to .5f, 335f to .62f, 25f to .3f, 215f to .12f,
        ).map { (hue, saturation) -> adjust(Hsl(hue, saturation, .6f), LIGHT_CONTENT, 5.3, -STEP) }

        /** Changes only the lightness of [color], and only as far as text on it needs. */
        fun readable(color: Rgb, dark: Boolean): Rgb {
            val content = if (dark) DARK_CONTENT else LIGHT_CONTENT
            val target = if (dark) DARK_CONTRAST else LIGHT_CONTRAST
            if (color.contrastWith(content) >= target) return color
            return adjust(color.toHsl(), content, target, if (dark) STEP else -STEP)
        }

        private fun adjust(start: Hsl, content: Rgb, target: Double, step: Float): Rgb {
            var lightness = start.lightness
            var color = start.toRgb()
            while (color.contrastWith(content) < target && lightness in 0f..1f) {
                lightness += step
                color = start.copy(lightness = lightness.coerceIn(0f, 1f)).toRgb()
            }
            return color
        }
    }
}
