package io.github.lsk0522.gyeol.video

import android.content.res.Resources
import android.graphics.Bitmap
import android.opengl.GLES11Ext
import android.opengl.GLES30
import androidx.core.graphics.createBitmap
import io.github.lsk0522.gyeol.core.edit.ColorCube
import io.github.lsk0522.gyeol.core.edit.Edits
import io.github.lsk0522.gyeol.core.edit.LocalMaps
import io.github.lsk0522.gyeol.core.edit.Picture
import io.github.lsk0522.gyeol.core.video.SECOND
import io.github.lsk0522.gyeol.edit.GlException
import io.github.lsk0522.gyeol.edit.PhotoRenderer
import io.github.lsk0522.gyeol.edit.Tile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.roundToInt

/** How brightness is stored in a video. The numbers go into the shader. */
enum class Transfer { ORDINARY, HLG, PQ }

/**
 * Applies edits to the frames of a video, one after the other. The preview and saved videos both come from here.
 *
 * Must be made, used and forgotten on one thread with an OpenGL ES 3 context.
 */
class FrameDrawer(resources: Resources, colorFiles: (String) -> ColorCube?) {
    val renderer = PhotoRenderer(resources, colorFiles)
    private val fromDecoder = Copier(isExternal = true)
    private val fromPicture = Copier(isExternal = false)
    private var frame: Target? = null
    private var small: Target? = null

    /** The frame in a small size, once it is needed for measuring. */
    private var picture: Picture? = null
    private var hasMaps = false

    private var time = 0L
    private var hazeTime = NEVER
    private var haze = FloatArray(3)

    var width = 0
        private set
    var height = 0
        private set

    /**
     * Takes over a frame.
     *
     * @param texture holds the frame with its bottom row first, as everything but this app does
     * @param isExternal whether it comes straight from a decoder
     * @param turn what a decoder says about where the frame lies in its texture
     * @param width how large the copy is made that everything is drawn from
     * @param time when it is shown, in the result
     */
    fun load(
        texture: Int, isExternal: Boolean, turn: FloatArray, transfer: Transfer, width: Int, height: Int, time: Long,
    ) {
        this.width = width
        this.height = height
        this.time = time
        val target = fitting(frame, width, height, hasLevels = true).also { frame = it }
        (if (isExternal) fromDecoder else fromPicture).copy(texture, turn, transfer, target)
        // Drawn smaller, it needs the averages that the chip keeps of it.
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, target.id)
        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
        checkGl("shrink a frame")
        renderer.setPicture(target.id, width, height)
        picture = null
        hasMaps = false
        // Always the same for one moment, so that a video saved twice is the same twice.
        val step = floor(time * GRAINS_PER_SECOND / SECOND.toDouble()).toInt()
        renderer.grainPlace = (step * 127 % 1009).toFloat() to (step * 311 % 1013).toFloat()
    }

    /** Draws [tile] of the frame off screen, ready for [PhotoRenderer.show]. */
    fun draw(edits: Edits, tile: Tile) {
        if (edits.changesColors && !hasMaps) measure()
        renderer.draw(edits, tile)
    }

    private fun measure() {
        val picture = picture ?: read(MEASURE_EDGE).also { picture = it }
        val seen = LocalMaps.hazeColor(picture)
        val passed = time - hazeTime
        // The haze of a single frame jumps with every bright spot that comes into view. The air does not.
        haze = if (hazeTime == NEVER || abs(passed) > SECOND / 2) seen else {
            val part = 1 - exp(-abs(passed) / HAZE_SETTLES)
            FloatArray(3) { haze[it] + (seen[it] - haze[it]) * part }
        }
        hazeTime = time
        renderer.setMaps(LocalMaps.of(picture, haze), picture)
        hasMaps = true
    }

    /** Whatever was seen before has nothing to do with the next frame. */
    fun forgetPast() {
        hazeTime = NEVER
    }

    /** The unedited frame with its longer side at most [edge]. */
    fun still(edge: Int): Bitmap {
        val picture = read(edge)
        return createBitmap(picture.width, picture.height).also {
            it.setPixels(picture.pixels, 0, picture.width, 0, 0, picture.width, picture.height)
        }
    }

    private fun read(edge: Int): Picture {
        val scale = minOf(1f, edge.toFloat() / maxOf(width, height))
        val across = (width * scale).roundToInt().coerceAtLeast(1)
        val down = (height * scale).roundToInt().coerceAtLeast(1)
        val target = fitting(small, across, down, hasLevels = false).also { small = it }
        fromPicture.copy(checkNotNull(frame).id, TopFirst, Transfer.ORDINARY, target)
        val bytes = ByteBuffer.allocateDirect(across * down * 4).order(ByteOrder.LITTLE_ENDIAN)
        GLES30.glReadPixels(0, 0, across, down, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, bytes)
        checkGl("read a frame")
        val pixels = IntArray(across * down)
        bytes.asIntBuffer().get(pixels)
        // Red and blue change places on the way from the chip to a bitmap.
        for (i in pixels.indices) {
            val it = pixels[i]
            pixels[i] = (0xFF shl 24) or (it and 0xFF shl 16) or (it and 0xFF00) or (it shr 16 and 0xFF)
        }
        return Picture(across, down, pixels)
    }

    fun forget() {
        renderer.forget()
        frame?.delete()
        small?.delete()
        frame = null
        small = null
        fromDecoder.delete()
        fromPicture.delete()
    }

    private fun fitting(old: Target?, width: Int, height: Int, hasLevels: Boolean): Target {
        if (old != null && old.width == width && old.height == height) return old
        old?.delete()
        return Target(width, height, hasLevels)
    }

    private class Target(val width: Int, val height: Int, hasLevels: Boolean) {
        val id = IntArray(1).also { GLES30.glGenTextures(1, it, 0) }[0]
        val buffer = IntArray(1).also { GLES30.glGenFramebuffers(1, it, 0) }[0]

        init {
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, id)
            // Room for the levels comes with glGenerateMipmap. Older drivers cannot draw to a texture that got it before.
            GLES30.glTexImage2D(
                GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, width, height, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null,
            )
            for (side in intArrayOf(GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_TEXTURE_WRAP_T)) {
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, side, GLES30.GL_CLAMP_TO_EDGE)
            }
            val smaller = if (hasLevels) GLES30.GL_LINEAR_MIPMAP_LINEAR else GLES30.GL_LINEAR
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, smaller)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, buffer)
            GLES30.glFramebufferTexture2D(
                GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, id, 0,
            )
            val status = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER)
            if (status != GLES30.GL_FRAMEBUFFER_COMPLETE) throw GlException("No room for a frame: 0x${status.toString(16)}")
            checkGl("make room for a frame")
        }

        fun delete() {
            GLES30.glDeleteFramebuffers(1, intArrayOf(buffer), 0)
            GLES30.glDeleteTextures(1, intArrayOf(id), 0)
        }
    }

    /** Copies a whole picture into another one. In the oldest shader language, the only one all phones know here. */
    private class Copier(private val isExternal: Boolean) {
        private val id = GLES30.glCreateProgram()
        private val speck = IntArray(1).also { GLES30.glGenTextures(1, it, 0) }[0]

        init {
            val head = if (isExternal) "#extension GL_OES_EGL_image_external : require\n" else ""
            val kind = if (isExternal) "samplerExternalOES" else "sampler2D"
            for ((type, text) in listOf(
                GLES30.GL_VERTEX_SHADER to VERTEX,
                GLES30.GL_FRAGMENT_SHADER to head + FRAGMENT.replace("SAMPLER", kind),
            )) {
                val shader = GLES30.glCreateShader(type)
                GLES30.glShaderSource(shader, text)
                GLES30.glCompileShader(shader)
                val state = IntArray(1)
                GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, state, 0)
                if (state[0] == 0) throw GlException("video frame: ${GLES30.glGetShaderInfoLog(shader)}")
                GLES30.glAttachShader(id, shader)
                GLES30.glDeleteShader(shader)
            }
            GLES30.glBindAttribLocation(id, 0, "corner")
            GLES30.glLinkProgram(id)
            val state = IntArray(1)
            GLES30.glGetProgramiv(id, GLES30.GL_LINK_STATUS, state, 0)
            if (state[0] == 0) throw GlException("video frame: ${GLES30.glGetProgramInfoLog(id)}")
        }

        fun copy(texture: Int, turn: FloatArray, transfer: Transfer, target: Target) {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, target.buffer)
            GLES30.glViewport(0, 0, target.width, target.height)
            GLES30.glUseProgram(id)
            val slot = if (isExternal) DECODER_SLOT else 0
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + slot)
            val kind = if (isExternal) GLES11Ext.GL_TEXTURE_EXTERNAL_OES else GLES30.GL_TEXTURE_2D
            GLES30.glBindTexture(kind, texture)
            GLES30.glUniform1i(GLES30.glGetUniformLocation(id, "frame"), slot)
            GLES30.glUniform1i(GLES30.glGetUniformLocation(id, "transfer"), transfer.ordinal)
            GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(id, "turn"), 1, false, turn, 0)
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
            GLES30.glEnableVertexAttribArray(0)
            GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 0, Corners)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
            GLES30.glDisableVertexAttribArray(0)
            GLES30.glBindTexture(kind, 0)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            if (isExternal) {
                // Some older drivers refuse to shrink any texture after a decoder's was drawn, until one is filled.
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, speck)
                GLES30.glTexImage2D(
                    GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA, 1, 1, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null,
                )
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
            }
            checkGl("copy a frame")
        }

        fun delete() {
            GLES30.glDeleteProgram(id)
            GLES30.glDeleteTextures(1, intArrayOf(speck), 0)
        }
    }

    companion object {
        /**
         * Where textures of a decoder are bound, and nothing else. Some older drivers mix them up with the ordinary
         * textures of the same slot.
         */
        const val DECODER_SLOT = 7

        /** For a texture that has its bottom row first already. */
        val BottomFirst = floatArrayOf(1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f)
        private val TopFirst = floatArrayOf(1f, 0f, 0f, 0f, 0f, -1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 1f, 0f, 1f)

        /** Fine enough for light that depends on its surroundings, and quick enough for every frame. */
        const val MEASURE_EDGE = 384

        /** As in the cinema. More would blur into nothing. */
        private const val GRAINS_PER_SECOND = 24
        private const val HAZE_SETTLES = 600_000f
        private const val NEVER = Long.MIN_VALUE

        private val Corners: FloatBuffer = ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder()).asFloatBuffer()
            .put(floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f)).apply { position(0) }

        private const val VERTEX = """
attribute vec2 corner;
uniform mat4 turn;
varying vec2 place;
void main() {
    gl_Position = vec4(corner * 2.0 - 1.0, 0.0, 1.0);
    // The first row that is drawn is the top one.
    place = (turn * vec4(corner.x, 1.0 - corner.y, 0.0, 1.0)).xy;
}
"""

        /** HDR is made ordinary after ITU-R BT.2100, with white at 500 nits and everything brighter bent below it. */
        private const val FRAGMENT = """
precision highp float;
uniform SAMPLER frame;
uniform int transfer;
varying vec2 place;

vec3 fromHlg(vec3 value) {
    return mix(value * value / 3.0, (exp((value - 0.55991073) / 0.17883277) + 0.28466892) / 12.0, step(0.5, value));
}

vec3 fromPq(vec3 value) {
    vec3 root = pow(clamp(value, 0.0, 1.0), vec3(1.0 / 78.84375));
    return pow(max(root - 0.8359375, 0.0) / (18.8515625 - 18.6875 * root), vec3(1.0 / 0.1593017578125));
}

vec3 ordinary(vec3 value) {
    vec3 light;
    if (transfer == 1) {
        light = fromHlg(value);
        float bright = max(dot(light, vec3(0.2627, 0.6780, 0.0593)), 1e-6);
        light *= pow(bright, 0.0735674);
    } else {
        light = fromPq(value) * 20.0;
        float bright = max(max(light.r, light.g), max(light.b, 1e-6));
        float bent = bright < 0.75 ? bright : 0.75 + 0.25 * (1.0 - exp((0.75 - bright) * 4.0));
        light *= bent / bright;
    }
    // From the colours of BT.2020 to those of BT.709, column by column.
    light = mat3(1.6605, -0.1246, -0.0182, -0.5876, 1.1329, -0.1006, -0.0728, -0.0083, 1.1187) * light;
    return pow(clamp(light, 0.0, 1.0), vec3(1.0 / 2.2));
}

void main() {
    vec3 value = texture2D(frame, place).rgb;
    if (transfer != 0) value = ordinary(value);
    gl_FragColor = vec4(value, 1.0);
}
"""

        private fun checkGl(what: String) {
            val error = GLES30.glGetError()
            if (error != GLES30.GL_NO_ERROR) throw GlException("Could not $what: OpenGL error 0x${error.toString(16)}")
        }
    }
}
