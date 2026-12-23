@file:OptIn(UnstableApi::class)

package io.github.lsk0522.gyeol.video

import android.content.Context
import android.content.res.Resources
import android.opengl.GLES30
import androidx.annotation.OptIn
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import io.github.lsk0522.gyeol.core.edit.ColorCube
import io.github.lsk0522.gyeol.core.video.Run
import io.github.lsk0522.gyeol.core.video.VideoEdits
import io.github.lsk0522.gyeol.edit.GlException

/**
 * Draws every frame of one [run] with its edits, as large as the saved video is.
 *
 * @param size the size of the saved video in pixels
 */
class FrameEffect(
    private val resources: Resources,
    private val colorFiles: (String) -> ColorCube?,
    private val edits: VideoEdits,
    private val run: Run,
    private val size: Pair<Int, Int>,
    private val transfer: Transfer,
) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram = Frames()

    // Never the same as the original, even when nothing seems to change.
    override fun isNoOp(inputWidth: Int, inputHeight: Int) = false

    private inner class Frames : BaseGlShaderProgram(false, 1) {
        private var drawer: FrameDrawer? = null
        private var width = 0
        private var height = 0

        override fun configure(inputWidth: Int, inputHeight: Int): Size {
            width = inputWidth
            height = inputHeight
            return Size(size.first, size.second)
        }

        override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) = try {
            val window = IntArray(1).also { GLES30.glGetIntegerv(GLES30.GL_FRAMEBUFFER_BINDING, it, 0) }[0]
            val drawer = drawer ?: FrameDrawer(resources, colorFiles).also { drawer = it }
            val time = presentationTimeUs.coerceIn(run.start, run.end - 1)
            val moment = edits.at(run, time)
            val clip = edits.clips[moment.clip]
            val look = clip.editsAt(moment.sourceTime)
            val source = edits.sources[clip.source]
            drawer.load(inputTexId, false, FrameDrawer.BottomFirst, transfer, width, height, time)
            val place = fitted(look.crop.resultSize(source.width, source.height), edits.size)
            drawer.draw(look, tileOf(source, look, place, size))
            drawer.renderer.show(size.first, size.second, place, Black, isWide = false, warnings = false, window)
        } catch (e: GlException) {
            throw VideoFrameProcessingException(e, presentationTimeUs)
        }

        override fun release() {
            drawer?.forget()
            super.release()
        }
    }

    private companion object {
        val Black = floatArrayOf(0f, 0f, 0f)
    }
}
