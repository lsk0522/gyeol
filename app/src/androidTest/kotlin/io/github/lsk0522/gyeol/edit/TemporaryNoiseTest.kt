package io.github.lsk0522.gyeol.edit

import android.content.Context
import android.opengl.GLES30.*
import android.opengl.GLUtils
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.lsk0522.gyeol.R
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.pow
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TemporaryNoiseTest {
    private val res = ApplicationProvider.getApplicationContext<Context>().resources
    private fun raw(id: Int) = res.openRawResource(id).bufferedReader().use { it.readText() }
    private val w = 900
    private val h = 600

    private fun program(fragment: String): Int {
        val p = glCreateProgram()
        for ((type, text) in listOf(GL_VERTEX_SHADER to raw(R.raw.whole_picture), GL_FRAGMENT_SHADER to fragment)) {
            val s = glCreateShader(type)
            glShaderSource(s, text); glCompileShader(s)
            glGetShaderInfoLog(s).takeIf { it.isNotBlank() }?.let { println("LOG $it") }
            glAttachShader(p, s)
        }
        glLinkProgram(p)
        return p
    }

    private fun texture(format: Int): Pair<Int, Int> {
        val t = IntArray(1).also { glGenTextures(1, it, 0) }[0]
        glActiveTexture(GL_TEXTURE0)
        glBindTexture(GL_TEXTURE_2D, t)
        for (f in intArrayOf(GL_TEXTURE_MIN_FILTER, GL_TEXTURE_MAG_FILTER)) glTexParameteri(GL_TEXTURE_2D, f, GL_LINEAR)
        for (f in intArrayOf(GL_TEXTURE_WRAP_S, GL_TEXTURE_WRAP_T)) glTexParameteri(GL_TEXTURE_2D, f, GL_CLAMP_TO_EDGE)
        if (format == 0) GLUtils.texImage2D(GL_TEXTURE_2D, 0, picture, 0) else glTexStorage2D(GL_TEXTURE_2D, 1, format, w, h)
        val f = IntArray(1).also { glGenFramebuffers(1, it, 0) }[0]
        glBindFramebuffer(GL_FRAMEBUFFER, f)
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, t, 0)
        return t to f
    }

    private val picture = drawTestPicture(w, h)

    private fun run(name: String, fragment: String, format: Int = GL_RGB10_A2, fresh: Boolean = false, finish: Boolean = false, reverse: Boolean = false): String {
        val p = program(fragment)
        var from = texture(0).first
        val pair = arrayOf(texture(format), texture(format))
        val before = picture.pixels()
        val out = StringBuilder(name)
        for (round in 0 until 4) {
            val to = if (fresh) texture(format) else pair[round % 2]
            glBindFramebuffer(GL_FRAMEBUFFER, to.second)
            glViewport(0, 0, w, h)
            glUseProgram(p)
            glActiveTexture(GL_TEXTURE0)
            glBindTexture(GL_TEXTURE_2D, from)
            glUniform1i(glGetUniformLocation(p, "photo"), 0)
            glUniform1i(glGetUniformLocation(p, "reach"), 1 shl round)
            glUniform1f(glGetUniformLocation(p, "brightnessLimit"), 0.08f * 0.6f.pow(round) + 1e-4f)
            glUniform1f(glGetUniformLocation(p, "colorLimit"), if (reverse) 0.01f else 1e-4f)
            glUniform1f(glGetUniformLocation(p, "colorEdge"), 0.225f)
            glDrawArrays(GL_TRIANGLE_STRIP, 0, 4)
            if (finish) glFinish()
            val pixels = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder())
            glReadPixels(0, 0, w, h, GL_RGBA, if (format == GL_RGBA8) GL_UNSIGNED_BYTE else GL_UNSIGNED_INT_2_10_10_10_REV, pixels)
            var most = 0f; var sum = 0.0
            for (i in before.indices) {
                val red = if (format == GL_RGBA8) (pixels.getInt(i * 4) and 255).toFloat() else (pixels.getInt(i * 4) and 1023) / 1023f * 255
                val d = abs(red - (before[i] shr 16 and 255)); most = maxOf(most, d); sum += d
            }
            out.append(" | $most ${(sum / before.size).toFloat()}")
            from = to.first
        }
        return "$out e${glGetError()}\n"
    }

    @Test
    fun noise() {
        GlContext()
        val s = raw(R.raw.denoise)
        val limits = IntArray(1).also { glGetIntegerv(GL_MAX_TEXTURE_SIZE, it, 0) }[0]
        error(
            "\n${glGetString(GL_RENDERER)} ${glGetString(GL_VERSION)} $limits\n" + run("same", s) + run("rgba8", s, GL_RGBA8) + run("fresh", s, fresh = true) + run("finish", s, finish = true) +
                run("limit", s, reverse = true) +
                run("weights", s.replace("weights[abs(x)] * weights[abs(y)]", "(abs(x) == 0 ? 0.375 : abs(x) == 1 ? 0.25 : 0.0625) * (abs(y) == 0 ? 0.375 : abs(y) == 1 ? 0.25 : 0.0625)")) +
                run("size", s.replace("textureSize(photo, 0) - 1", "ivec2(899, 599)")) +
                run("sampler", s.replace("uniform sampler2D photo", "uniform highp sampler2D photo")) +
                run("copy", "#version 300 es\nprecision highp float;uniform sampler2D photo;out vec4 color;void main(){color=texelFetch(photo,ivec2(gl_FragCoord.xy),0);}"),
        )
    }
}
