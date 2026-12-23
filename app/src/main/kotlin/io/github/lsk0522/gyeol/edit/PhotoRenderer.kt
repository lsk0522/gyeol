package io.github.lsk0522.gyeol.edit

import android.content.res.Resources
import android.graphics.Bitmap
import android.opengl.GLES30
import android.opengl.GLUtils
import androidx.annotation.RawRes
import androidx.compose.ui.geometry.Rect
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.edit.ABERRATION_STEP
import io.github.lsk0522.gyeol.core.edit.Adjustment
import io.github.lsk0522.gyeol.core.edit.ColorCube
import io.github.lsk0522.gyeol.core.edit.ColorTables
import io.github.lsk0522.gyeol.core.edit.Edits
import io.github.lsk0522.gyeol.core.edit.Exposure
import io.github.lsk0522.gyeol.core.edit.GlowMap
import io.github.lsk0522.gyeol.core.edit.LocalMaps
import io.github.lsk0522.gyeol.core.edit.NoisePass
import io.github.lsk0522.gyeol.core.edit.Picture
import io.github.lsk0522.gyeol.core.edit.Placement
import io.github.lsk0522.gyeol.core.edit.ToneTable
import io.github.lsk0522.gyeol.core.edit.WhiteBalance
import io.github.lsk0522.gyeol.core.edit.noisePasses
import io.github.lsk0522.gyeol.core.edit.recoloring
import io.github.lsk0522.gyeol.core.edit.withFilterEffects
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt

/** A part of a picture, measured against its width and height: 0 is left or top, 1 is right or bottom. */
data class Region(val left: Float, val top: Float, val width: Float, val height: Float) {
    companion object {
        val All = Region(0f, 0f, 1f, 1f)
    }
}

/**
 * One rectangle to draw of an edited photo.
 *
 * @property placement where the result comes from in the photo
 * @property region the part of the result to draw, into [width] x [height] pixels
 * @property scale drawn pixels for each pixel of the full photo
 * @property frame the part of the result that is kept, when its surroundings are drawn too
 */
data class Tile(
    val placement: Placement, val region: Region, val width: Int, val height: Int, val scale: Float,
    val frame: Region = Region.All,
)

/**
 * Applies [Edits] to a photo on the graphics chip. The screen and saved files both come from here, so they match.
 *
 * Must be made, used and forgotten on one thread with a [GlContext].
 *
 * @param colorFiles finds a colour file that the user has opened
 */
class PhotoRenderer(private val resources: Resources, colorFiles: (String) -> ColorCube?) {
    private val frame = Program(R.raw.frame)
    private val denoise = Program(R.raw.denoise)
    private val develop = Program(R.raw.develop)
    private val show = Program(R.raw.show)

    /** The largest picture this chip can hold, along each side. */
    val largestTexture: Int = IntArray(1).also { GLES30.glGetIntegerv(GLES30.GL_MAX_TEXTURE_SIZE, it, 0) }[0]

    private var photo: Texture? = null
    private var photoPart = Region.All
    private var tones: Texture? = null
    private var details: Texture? = null
    private var haze = FloatArray(3)

    /** A small copy of the photo, for effects that spread over it. */
    private var picture: Picture? = null

    private var table: Texture? = null
    private var tableEdits: Edits? = null
    private val colorTables = ColorTables(colorFiles)
    private var recolor: Texture? = null
    private var recolorEdits: Edits? = null
    private var glow: Texture? = null
    private var glowSettings: Edits? = null

    // The photo cut to size and free of noise, kept while only light and colour change.
    private var framed: Texture? = null
    private var framedFor: FramedFor? = null
    private var spare: Texture? = null
    private var developed: Texture? = null
    private var result: Texture? = null

    private data class FramedFor(val tile: Tile, val passes: List<NoisePass>, val fringe: Pair<Float, Float>)

    /** Uses [bitmap], which holds [part] of the photo. [shrinks] says whether it will be drawn much smaller. */
    fun setPhoto(bitmap: Bitmap, part: Region = Region.All, shrinks: Boolean = false) {
        photo?.delete()
        val texture = Texture(bitmap.width, bitmap.height)
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bitmap, 0)
        if (shrinks) {
            GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
        }
        photo = texture
        photoPart = part
        framedFor = null
        checkGl("load the photo")
    }

    /** Uses the texture [id], which belongs to somebody else and holds all of a picture with its top row first. */
    fun setPicture(id: Int, width: Int, height: Int) {
        photo?.delete()
        photo = Texture(width, height, id)
        photoPart = Region.All
        framedFor = null
    }

    /** @param picture the small copy that [maps] were made from */
    fun setMaps(maps: LocalMaps, picture: Picture) {
        this.picture = picture
        glowSettings = null
        tones?.delete()
        details?.delete()
        tones = floats(maps.width, maps.height, maps.tones)
        details = floats(maps.width, maps.height, maps.details)
        haze = maps.haze
        checkGl("load the maps")
    }

    /** Frees everything that belongs to one photo. */
    fun forget() {
        listOf(photo, tones, details, table, recolor, glow, framed, spare, developed).forEach { it?.delete() }
        photo = null
        tones = null
        details = null
        table = null
        tableEdits = null
        recolor = null
        recolorEdits = null
        glow = null
        glowSettings = null
        picture = null
        framed = null
        framedFor = null
        spare = null
        developed = null
        result = null
    }

    /** Moves the grain. A video needs another place for each frame, or the grain would stick to the screen. */
    var grainPlace = 0f to 0f

    /** Draws [tile] off screen. [read] and [show] then use it. */
    fun draw(edits: Edits, tile: Tile) = drawAll(edits.withFilterEffects(), tile)

    private fun drawAll(edits: Edits, tile: Tile) {
        val source = checkNotNull(photo) { "No photo" }
        val fringe = if (edits[Adjustment.ABERRATION] == 0) {
            0f to 0f
        } else {
            edits[Adjustment.ABERRATION_RED] * ABERRATION_STEP to edits[Adjustment.ABERRATION_BLUE] * ABERRATION_STEP
        }
        val passes = edits.noisePasses(tile.scale)
        val wanted = FramedFor(tile, passes, fringe)
        if (wanted != framedFor) {
            var target = fitting(framed, tile).also { framed = it }
            frame.run(target, "photo" to source) {
                place(tile)
                region("loaded", photoPart)
                floats("fringe", floatArrayOf(fringe.first, fringe.second))
            }
            for (pass in passes) {
                val next = fitting(spare, tile).also { spare = it }
                denoise.run(next, "photo" to target) {
                    int("reach", pass.reach)
                    float("brightnessLimit", pass.brightnessLimit)
                    float("colorLimit", pass.colorLimit)
                    float("colorEdge", pass.colorEdge)
                }
                spare = target
                framed = next
                target = next
            }
            framedFor = wanted
        }
        val ready = checkNotNull(framed)
        // Without the maps there is nothing to judge the surroundings by, so the photo waits as it is.
        result = if (edits.changesColors && tones != null) develop(edits, tile, ready) else ready
        checkGl("draw")
    }

    private fun develop(edits: Edits, tile: Tile, from: Texture): Texture {
        if (tableEdits != edits) {
            table?.delete()
            table = floats(ToneTable.SIZE, 1, ToneTable(edits).values)
            tableEdits = edits
        }
        val recoloring = edits.recoloring
        if (recolor == null || recoloring != recolorEdits) {
            recolor?.delete()
            recolor = cube(recoloring?.let(colorTables::of) ?: ColorCube(2, FloatArray(24)))
            recolorEdits = recoloring
        }
        val glows = edits[Adjustment.GLOW] > 0
        if (glows) {
            val settings = GlowMap.settings(edits)
            if (settings != glowSettings) {
                val map = GlowMap.of(picture!!, settings)
                glow?.delete()
                glow = floats(map.width, map.height, map.light)
                glowSettings = settings
            }
        }
        val target = fitting(developed, tile).also { developed = it }
        val exposure = Exposure(edits[Adjustment.EXPOSURE])
        develop.run(
            target, "photo" to from, "tones" to tones!!, "details" to details!!, "table" to table!!,
            "recolor" to recolor!!, "glow" to (glow ?: tones!!),
        ) {
            place(tile)
            int("recolors", if (recoloring != null) 1 else 0)
            float("glowAmount", if (glows) 1.5f * edits.amount(Adjustment.GLOW) else 0f)
            float("curveSaturation", edits.amount(Adjustment.CURVE_SATURATION))
            placeEffects(edits, tile)
            floats("haze", haze)
            floats("balance", WhiteBalance(edits[Adjustment.TEMPERATURE], edits[Adjustment.TINT]).gains())
            float("gain", exposure.gain)
            float("rollOff", exposure.rollOff)
            float("dehaze", edits.amount(Adjustment.DEHAZE))
            float("clarity", edits.amount(Adjustment.CLARITY))
            float("textureAmount", edits.amount(Adjustment.TEXTURE))
            float("vibrance", edits.amount(Adjustment.VIBRANCE))
            float("saturation", edits.amount(Adjustment.SATURATION))
            float("sharpen", edits.amount(Adjustment.SHARPEN))
            float("sharpenRadius", edits[Adjustment.SHARPEN_RADIUS] / 10f * tile.scale)
            float("sharpenDetail", edits.amount(Adjustment.SHARPEN_DETAIL))
            float("sharpenMask", edits.amount(Adjustment.SHARPEN_MASK))
            // Whole pixels from the corner of the result.
            val left = (tile.region.left * tile.width / tile.region.width).roundToInt()
            val top = (tile.region.top * tile.height / tile.region.height).roundToInt()
            floats("ditherStart", floatArrayOf(left.toFloat(), top.toFloat()))
        }
        return target
    }

    private fun Program.placeEffects(edits: Edits, tile: Tile) {
        val width = tile.width / tile.region.width / tile.scale
        val height = tile.height / tile.region.height / tile.scale
        float("scale", tile.scale)
        floats("size", floatArrayOf(width, height))
        region("frame", tile.frame)
        fun reach(range: Adjustment) = 1 - cos((15 + 45 * edits.amount(range)) * PI.toFloat() / 180)
        floats(
            "defringe", floatArrayOf(edits.amount(Adjustment.DEFRINGE_PURPLE), edits.amount(Adjustment.DEFRINGE_GREEN)),
        )
        floats(
            "defringeReach",
            floatArrayOf(reach(Adjustment.DEFRINGE_PURPLE_RANGE), reach(Adjustment.DEFRINGE_GREEN_RANGE)),
        )
        float("defringeRadius", (4 * tile.scale).coerceAtLeast(1f))
        float("vignette", edits.amount(Adjustment.VIGNETTE))
        float("vignetteMiddle", edits.amount(Adjustment.VIGNETTE_MIDDLE))
        float("vignetteRoundness", edits.amount(Adjustment.VIGNETTE_ROUNDNESS))
        float("vignetteFeather", edits.amount(Adjustment.VIGNETTE_FEATHER))
        float("vignetteHighlights", edits.amount(Adjustment.VIGNETTE_HIGHLIGHTS))
        float("grain", edits.amount(Adjustment.GRAIN))
        // Measured against the photo, so that it looks alike on photos with few and with many pixels.
        float("grainCell", maxOf(width, height) * (0.0003f + 0.0022f * edits.amount(Adjustment.GRAIN_SIZE)))
        floats("grainPlace", floatArrayOf(grainPlace.first, grainPlace.second))
        float("grainRoughness", edits.amount(Adjustment.GRAIN_ROUGHNESS))
    }

    /**
     * Puts the last drawn tile into [area] of the current window, which is [width] x [height] pixels.
     *
     * @param window a framebuffer that is used in place of the window
     */
    fun show(
        width: Int, height: Int, area: Region, background: FloatArray, isWide: Boolean, warnings: Boolean, window: Int = 0,
    ) {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, window)
        GLES30.glViewport(0, 0, width, height)
        show.draw("photo" to checkNotNull(result) { "Nothing drawn" }) {
            region("area", area)
            floats("background", background)
            int("isWide", if (isWide) 1 else 0)
            int("warnings", if (warnings) 1 else 0)
            int("toScreen", 1)
            float("corner", 0f)
        }
        checkGl("show")
    }

    /** Lays the last drawn tile over what is there, in [area] of a window that is [height] pixels high. */
    fun showOnTop(height: Int, area: Rect, corner: Float, background: FloatArray, isWide: Boolean) {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(
            area.left.roundToInt(), height - area.bottom.roundToInt(), area.width.roundToInt(), area.height.roundToInt(),
        )
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFuncSeparate(
            GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA, GLES30.GL_ZERO, GLES30.GL_ONE,
        )
        show.draw("photo" to checkNotNull(result) { "Nothing drawn" }) {
            region("area", Region.All)
            floats("background", background)
            int("isWide", if (isWide) 1 else 0)
            int("warnings", 0)
            int("toScreen", 1)
            float("corner", corner)
            floats("shape", floatArrayOf(area.width, area.height))
        }
        GLES30.glDisable(GLES30.GL_BLEND)
        checkGl("show on top")
    }

    /** The last drawn tile as pixels, row by row from the top, four bytes each: red, green, blue, alpha. */
    fun read(): ByteBuffer {
        val drawn = checkNotNull(result) { "Nothing drawn" }
        // The working format has finer colours than a photo, so the chip rounds them on the way out.
        val target = Texture(drawn.width, drawn.height)
        GLES30.glTexStorage2D(GLES30.GL_TEXTURE_2D, 1, GLES30.GL_RGBA8, drawn.width, drawn.height)
        show.run(target, "photo" to drawn) {
            region("area", Region.All)
            // Places that the photo does not reach are saved as white paper.
            floats("background", floatArrayOf(1f, 1f, 1f))
            int("isWide", 0)
            int("warnings", 0)
            int("toScreen", 0)
            float("corner", 0f)
        }
        checkGl("round")
        val pixels = ByteBuffer.allocateDirect(drawn.width * drawn.height * 4).order(ByteOrder.nativeOrder())
        GLES30.glReadPixels(0, 0, drawn.width, drawn.height, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, pixels)
        target.delete()
        checkGl("read")
        return pixels
    }

    /** @param values four numbers for each place, or three */
    private fun floats(width: Int, height: Int, values: FloatArray): Texture {
        val texture = Texture(width, height)
        val hasFour = values.size == width * height * 4
        GLES30.glTexImage2D(
            GLES30.GL_TEXTURE_2D, 0, if (hasFour) GLES30.GL_RGBA16F else GLES30.GL_RGB16F, width, height, 0,
            if (hasFour) GLES30.GL_RGBA else GLES30.GL_RGB, GLES30.GL_FLOAT, FloatBuffer.wrap(values),
        )
        return texture
    }

    /** The layers of a cube one below the other, because older chips lose all but the first layer of a real one. */
    private fun cube(cube: ColorCube): Texture = floats(cube.size, cube.size * cube.size, cube.moves())

    /** [old] when it has the right size, or else a new one in its place. */
    private fun fitting(old: Texture?, tile: Tile): Texture {
        if (old != null && old.width == tile.width && old.height == tile.height) return old
        old?.delete()
        val texture = Texture(tile.width, tile.height)
        GLES30.glTexStorage2D(GLES30.GL_TEXTURE_2D, 1, GLES30.GL_RGB10_A2, tile.width, tile.height)
        return texture
    }

    /** A picture on the graphics chip. Making one also selects it, so it can be filled right away. */
    private class Texture(val width: Int, val height: Int, private val borrowed: Int = 0) {
        val id = if (borrowed != 0) borrowed else IntArray(1).also { GLES30.glGenTextures(1, it, 0) }[0]

        init {
            if (borrowed == 0) prepare()
        }

        private fun prepare() {
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, id)
            for (side in intArrayOf(GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_TEXTURE_WRAP_T)) {
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, side, GLES30.GL_CLAMP_TO_EDGE)
            }
            for (filter in intArrayOf(GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_TEXTURE_MAG_FILTER)) {
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, filter, GLES30.GL_LINEAR)
            }
        }

        /** Each picture that is drawn into has its own, because pictures take turns being read and drawn. */
        private var target = 0

        /** Everything drawn from now on ends up in this picture. */
        fun drawInto() {
            if (target != 0) {
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, target)
            } else {
                target = IntArray(1).also { GLES30.glGenFramebuffers(1, it, 0) }[0]
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, target)
                GLES30.glFramebufferTexture2D(
                    GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, id, 0,
                )
            }
            GLES30.glViewport(0, 0, width, height)
        }

        fun delete() {
            if (target != 0) GLES30.glDeleteFramebuffers(1, intArrayOf(target), 0)
            if (borrowed == 0) GLES30.glDeleteTextures(1, intArrayOf(id), 0)
        }
    }

    private inner class Program(@RawRes fragment: Int) {
        private val id = GLES30.glCreateProgram()
        private val places = HashMap<String, Int>()

        init {
            for ((type, source) in listOf(
                GLES30.GL_VERTEX_SHADER to R.raw.whole_picture,
                GLES30.GL_FRAGMENT_SHADER to fragment,
            )) {
                val shader = GLES30.glCreateShader(type)
                GLES30.glShaderSource(shader, text(source).replace(INCLUDE, text(R.raw.placement)))
                GLES30.glCompileShader(shader)
                val state = IntArray(1)
                GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, state, 0)
                if (state[0] == 0) {
                    throw GlException("${resources.getResourceEntryName(source)}: ${GLES30.glGetShaderInfoLog(shader)}")
                }
                GLES30.glAttachShader(id, shader)
                GLES30.glDeleteShader(shader)
            }
            GLES30.glLinkProgram(id)
            val state = IntArray(1)
            GLES30.glGetProgramiv(id, GLES30.GL_LINK_STATUS, state, 0)
            if (state[0] == 0) throw GlException(GLES30.glGetProgramInfoLog(id))
        }

        private fun text(@RawRes file: Int) = resources.openRawResource(file).bufferedReader().use { it.readText() }

        /** Fills [output] with what this program makes of [inputs]. */
        fun run(output: Texture, vararg inputs: Pair<String, Texture>, values: Program.() -> Unit) {
            output.drawInto()
            draw(*inputs, values = values)
        }

        /** Like [run], for the target that is already chosen. */
        fun draw(vararg inputs: Pair<String, Texture>, values: Program.() -> Unit) {
            GLES30.glUseProgram(id)
            inputs.forEachIndexed { slot, (name, texture) ->
                GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + slot)
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texture.id)
                int(name, slot)
            }
            values()
            GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        }

        private fun at(name: String) = places.getOrPut(name) { GLES30.glGetUniformLocation(id, name) }

        fun int(name: String, value: Int) = GLES30.glUniform1i(at(name), value)

        fun float(name: String, value: Float) = GLES30.glUniform1f(at(name), value)

        fun floats(name: String, values: FloatArray) = when (values.size) {
            2 -> GLES30.glUniform2fv(at(name), 1, values, 0)
            3 -> GLES30.glUniform3fv(at(name), 1, values, 0)
            else -> error("$name has ${values.size} values")
        }

        fun region(name: String, region: Region) =
            GLES30.glUniform4f(at(name), region.left, region.top, region.width, region.height)

        fun place(tile: Tile) {
            val p = tile.placement
            // Column by column.
            val matrix = floatArrayOf(p.a, p.d, p.g, p.b, p.e, p.h, p.c, p.f, 1f)
            GLES30.glUniformMatrix3fv(at("placement"), 1, false, matrix, 0)
            floats("lens", floatArrayOf(p.bend, p.aspect))
            region("region", tile.region)
        }
    }

    private companion object {
        /** Stands in a shader where placement.glsl belongs. */
        const val INCLUDE = "#pragma placement"
    }

    private fun checkGl(what: String) {
        val error = GLES30.glGetError()
        if (error != GLES30.GL_NO_ERROR) throw GlException("Could not $what: OpenGL error 0x${error.toString(16)}")
    }
}
