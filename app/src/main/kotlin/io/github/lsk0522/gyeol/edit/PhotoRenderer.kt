package io.github.lsk0522.gyeol.edit

import android.content.res.Resources
import android.graphics.Bitmap
import android.opengl.GLES30
import android.opengl.GLUtils
import androidx.annotation.RawRes
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.edit.Adjustment
import io.github.lsk0522.gyeol.core.edit.Edits
import io.github.lsk0522.gyeol.core.edit.Exposure
import io.github.lsk0522.gyeol.core.edit.LocalMaps
import io.github.lsk0522.gyeol.core.edit.NoisePass
import io.github.lsk0522.gyeol.core.edit.Placement
import io.github.lsk0522.gyeol.core.edit.ToneTable
import io.github.lsk0522.gyeol.core.edit.WhiteBalance
import io.github.lsk0522.gyeol.core.edit.noisePasses
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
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
 */
data class Tile(val placement: Placement, val region: Region, val width: Int, val height: Int, val scale: Float)

/**
 * Applies [Edits] to a photo on the graphics chip. The screen and saved files both come from here, so they match.
 *
 * Must be made, used and forgotten on one thread with a [GlContext].
 */
class PhotoRenderer(private val resources: Resources) {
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

    private var table: Texture? = null
    private var tableEdits: Edits? = null

    // The photo cut to size and free of noise, kept while only light and colour change.
    private var framed: Texture? = null
    private var framedFor: FramedFor? = null
    private var spare: Texture? = null
    private var developed: Texture? = null
    private var result: Texture? = null

    private data class FramedFor(val tile: Tile, val passes: List<NoisePass>)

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

    fun setMaps(maps: LocalMaps) {
        tones?.delete()
        details?.delete()
        tones = floats(maps.width, maps.height, maps.tones)
        details = floats(maps.width, maps.height, maps.details)
        haze = maps.haze
        checkGl("load the maps")
    }

    /** Frees everything that belongs to one photo. */
    fun forget() {
        listOf(photo, tones, details, table, framed, spare, developed).forEach { it?.delete() }
        photo = null
        tones = null
        details = null
        table = null
        tableEdits = null
        framed = null
        framedFor = null
        spare = null
        developed = null
        result = null
    }

    /** Draws [tile] off screen. [read] and [show] then use it. */
    fun draw(edits: Edits, tile: Tile) {
        val source = checkNotNull(photo) { "No photo" }
        val passes = edits.noisePasses(tile.scale)
        val wanted = FramedFor(tile, passes)
        if (wanted != framedFor) {
            var target = fitting(framed, tile).also { framed = it }
            frame.run(target, "photo" to source) {
                place(tile)
                region("loaded", photoPart)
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
        val target = fitting(developed, tile).also { developed = it }
        val exposure = Exposure(edits[Adjustment.EXPOSURE])
        develop.run(target, "photo" to from, "tones" to tones!!, "details" to details!!, "table" to table!!) {
            place(tile)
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
            floats("grainStart", floatArrayOf(left.toFloat(), top.toFloat()))
        }
        return target
    }

    /** Puts the last drawn tile into [area] of the current window, which is [width] x [height] pixels. */
    fun show(width: Int, height: Int, area: Region, background: FloatArray, isWide: Boolean, warnings: Boolean) {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, width, height)
        show.draw("photo" to checkNotNull(result) { "Nothing drawn" }) {
            region("area", area)
            floats("background", background)
            int("isWide", if (isWide) 1 else 0)
            int("warnings", if (warnings) 1 else 0)
            int("toScreen", 1)
        }
        checkGl("show")
    }

    /** The last drawn tile as pixels, row by row from the top, four bytes each: red, green, blue, alpha. */
    fun read(): ByteBuffer {
        val drawn = checkNotNull(result) { "Nothing drawn" }
        // The working format has finer colours than a photo, so the chip rounds them on the way out.
        val target = Texture(drawn.width, drawn.height)
        GLES30.glTexStorage2D(GLES30.GL_TEXTURE_2D, 1, GLES30.GL_RGBA8, drawn.width, drawn.height)
        show.run(target, "photo" to drawn) {
            region("area", Region.All)
            int("isWide", 0)
            int("warnings", 0)
        }
        checkGl("round")
        val pixels = ByteBuffer.allocateDirect(drawn.width * drawn.height * 4).order(ByteOrder.nativeOrder())
        GLES30.glReadPixels(0, 0, drawn.width, drawn.height, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, pixels)
        target.delete()
        checkGl("read")
        return pixels
    }

    private fun floats(width: Int, height: Int, values: FloatArray): Texture {
        val texture = Texture(width, height)
        GLES30.glTexImage2D(
            GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA16F, width, height, 0,
            GLES30.GL_RGBA, GLES30.GL_FLOAT, FloatBuffer.wrap(values),
        )
        return texture
    }

    /** [old] when it has the right size, or else a new one in its place. */
    private fun fitting(old: Texture?, tile: Tile): Texture {
        if (old != null && old.width == tile.width && old.height == tile.height) return old
        old?.delete()
        val texture = Texture(tile.width, tile.height)
        GLES30.glTexStorage2D(GLES30.GL_TEXTURE_2D, 1, GLES30.GL_RGB10_A2, tile.width, tile.height)
        return texture
    }

    /** A picture on the graphics chip. Making one also selects it, so it can be filled right away. */
    private class Texture(val width: Int, val height: Int) {
        val id = IntArray(1).also { GLES30.glGenTextures(1, it, 0) }[0]

        init {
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
            GLES30.glDeleteTextures(1, intArrayOf(id), 0)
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
                GLES30.glShaderSource(shader, resources.openRawResource(source).bufferedReader().use { it.readText() })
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
            val matrix = floatArrayOf(p.a, p.d, 0f, p.b, p.e, 0f, p.c, p.f, 1f)
            GLES30.glUniformMatrix3fv(at("placement"), 1, false, matrix, 0)
            region("region", tile.region)
        }
    }

    private fun checkGl(what: String) {
        val error = GLES30.glGetError()
        if (error != GLES30.GL_NO_ERROR) throw GlException("Could not $what: OpenGL error 0x${error.toString(16)}")
    }
}
