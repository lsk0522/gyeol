package io.github.lsk0522.gyeol.edit

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.opengl.GLES30
import android.opengl.GLUtils
import androidx.core.graphics.createBitmap
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.edit.Cover
import io.github.lsk0522.gyeol.core.edit.Motion
import java.nio.ByteBuffer

/**
 * Draws the pictures of a [Motion] into whatever is the target now. Needs a [GlContext], and goes away with it.
 *
 * @param depth how near everything in the photo is, for motions that need to know
 */
class MotionDrawer(private val resources: Resources, photo: Bitmap, depth: Cover?) {
    private val program = GLES30.glCreateProgram()

    init {
        for ((type, source) in listOf(GLES30.GL_VERTEX_SHADER to R.raw.whole_picture, GLES30.GL_FRAGMENT_SHADER to R.raw.motion)) {
            val shader = GLES30.glCreateShader(type)
            GLES30.glShaderSource(shader, resources.openRawResource(source).bufferedReader().use { it.readText() })
            GLES30.glCompileShader(shader)
            GLES30.glAttachShader(program, shader)
        }
        GLES30.glLinkProgram(program)
        val state = IntArray(1)
        GLES30.glGetProgramiv(program, GLES30.GL_LINK_STATUS, state, 0)
        if (state[0] == 0) throw GlException(GLES30.glGetProgramInfoLog(program))
        GLES30.glUseProgram(program)
        GLES30.glUniform1i(at("nearness"), 1)
        GLES30.glUniform1i(at("toScreen"), 1)

        texture(0, GLES30.GL_LINEAR_MIPMAP_LINEAR)
        // Videos hold usual colours, so a photo with wide ones is turned into those by drawing it.
        val plain = createBitmap(photo.width, photo.height)
        Canvas(plain).drawBitmap(photo, 0f, 0f, null)
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, plain, 0)
        plain.recycle()
        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)

        texture(1, GLES30.GL_LINEAR)
        val near = depth ?: Cover(1, 1)
        val bytes = ByteBuffer.allocateDirect(near.values.size)
        for (value in near.values) bytes.put((value * 255 + 0.5f).toInt().coerceIn(0, 255).toByte())
        bytes.rewind()
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
        GLES30.glTexImage2D(
            GLES30.GL_TEXTURE_2D, 0, GLES30.GL_R8, near.width, near.height, 0, GLES30.GL_RED, GLES30.GL_UNSIGNED_BYTE, bytes,
        )
    }

    private fun at(name: String) = GLES30.glGetUniformLocation(program, name)

    private fun texture(slot: Int, shrinking: Int) {
        val id = IntArray(1)
        GLES30.glGenTextures(1, id, 0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + slot)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, id[0])
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, shrinking)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
    }

    fun draw(view: Motion.View, width: Int, height: Int) {
        GLES30.glViewport(0, 0, width, height)
        GLES30.glUniform3f(at("view"), view.x, view.y, view.size)
        GLES30.glUniform2f(at("pixel"), view.size / width, view.size / height)
        GLES30.glUniform2f(at("tilt"), view.tilt, view.lift)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        val error = GLES30.glGetError()
        if (error != GLES30.GL_NO_ERROR) throw GlException("Could not draw the motion: OpenGL error 0x${error.toString(16)}")
    }
}
