package io.github.lsk0522.gyeol.edit

import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.view.Surface
import java.io.Closeable

/** The graphics chip refused something. Its message says what. */
class GlException(message: String) : RuntimeException(message)

/**
 * A connection to the graphics chip. It belongs to the thread that made it, and draws off screen until [use].
 *
 * @param records whether what is drawn goes to a video encoder
 */
class GlContext(records: Boolean = false) : Closeable {
    private val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
    private val config: EGLConfig
    private val context: android.opengl.EGLContext
    private val offScreen: EGLSurface

    init {
        val version = IntArray(2)
        check(EGL14.eglInitialize(display, version, 0, version, 1), "start")
        val configs = arrayOfNulls<EGLConfig>(1)
        val wanted = intArrayOf(
            EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT or EGL14.EGL_PBUFFER_BIT,
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
            if (records) EGLExt.EGL_RECORDABLE_ANDROID else EGL14.EGL_NONE, 1,
            EGL14.EGL_NONE,
        )
        check(EGL14.eglChooseConfig(display, wanted, 0, configs, 0, 1, IntArray(1), 0), "choose a format")
        config = configs[0] ?: throw GlException("This phone has no OpenGL ES 3")
        context = EGL14.eglCreateContext(
            display, config, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0,
        )
        check(context != EGL14.EGL_NO_CONTEXT, "make a context")
        val smallest = intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE)
        offScreen = EGL14.eglCreatePbufferSurface(display, config, smallest, 0)
        check(offScreen != EGL14.EGL_NO_SURFACE, "make a surface")
        use(null)
    }

    fun windowFor(surface: Surface): EGLSurface {
        val window = EGL14.eglCreateWindowSurface(display, config, surface, intArrayOf(EGL14.EGL_NONE), 0)
        check(window != EGL14.EGL_NO_SURFACE, "draw to the screen")
        return window
    }

    /** Draws to [window] from now on, or off screen when null. */
    fun use(window: EGLSurface?) {
        val target = window ?: offScreen
        check(EGL14.eglMakeCurrent(display, target, target, context), "switch the target")
    }

    /** False when the screen is no longer there to show it. */
    fun present(window: EGLSurface): Boolean = EGL14.eglSwapBuffers(display, window)

    /** Says when in the video the next picture is to be seen, in billionths of a second. */
    fun time(window: EGLSurface, at: Long) = EGLExt.eglPresentationTimeANDROID(display, window, at)

    fun release(window: EGLSurface) {
        use(null)
        EGL14.eglDestroySurface(display, window)
    }

    override fun close() {
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        EGL14.eglDestroySurface(display, offScreen)
        EGL14.eglDestroyContext(display, context)
        // The display is shared with the rest of the app, so it is not shut down.
        EGL14.eglReleaseThread()
    }

    private fun check(worked: Boolean, what: String) {
        if (!worked) throw GlException("Could not $what: EGL error 0x${EGL14.eglGetError().toString(16)}")
    }
}
