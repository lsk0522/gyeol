package io.github.lsk0522.gyeol.edit

import android.content.Context
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.view.Surface
import androidx.compose.ui.geometry.Rect
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.lsk0522.gyeol.core.edit.Edits
import io.github.lsk0522.gyeol.core.edit.placement
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.shadows.ShadowSystemClock

@RunWith(AndroidJUnit4::class)
class PreviewTest {
    /** Leaving the editor in the middle of drawing used to end the app on slow phones. */
    @Test
    fun nothingIsMeasuredAfterClosing() {
        val texture = SurfaceTexture(0).apply { setDefaultBufferSize(WIDTH, HEIGHT) }
        val surface = Surface(texture)
        val preview = SlowPreview()
        try {
            preview.attach(surface, WIDTH, HEIGHT)
            val area = Rect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat())
            preview.show(Look(Edits(), Edits().placement(WIDTH, HEIGHT), WIDTH, HEIGHT, area))
            assertTrue("Nothing was drawn", preview.isDrawing.await(TIMEOUT, TimeUnit.SECONDS))

            preview.close()
            preview.mayGoOn.countDown()
            preview.thread!!.join(TIMEOUT * 1000)
            assertFalse("The preview goes on", preview.thread!!.isAlive)
            assertNull(preview.problem)
            assertFalse(preview.hasFailed.value)
        } finally {
            surface.release()
            texture.release()
        }
    }

    /** Is still drawing when it is closed, and then takes longer to clean up than the histogram waits. */
    private class SlowPreview : Preview("slow preview") {
        val isDrawing = CountDownLatch(1)
        val mayGoOn = CountDownLatch(1)

        @Volatile
        var thread: Thread? = null

        @Volatile
        var problem: Throwable? = null

        override val fineness = 1f

        init {
            begin()
        }

        override fun prepare(): PhotoRenderer {
            thread = Thread.currentThread().also { it.setUncaughtExceptionHandler { _, e -> problem = e } }
            val context = ApplicationProvider.getApplicationContext<Context>()
            return PhotoRenderer(context.resources) { null }
                .also { it.setPhoto(Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)) }
        }

        override fun draw(renderer: PhotoRenderer, look: Look, tile: Tile) {
            isDrawing.countDown()
            mayGoOn.await(TIMEOUT, TimeUnit.SECONDS)
            super.draw(renderer, look, tile)
        }

        override fun discard() = ShadowSystemClock.advanceBy(Duration.ofMillis(500))
    }

    private companion object {
        const val WIDTH = 64
        const val HEIGHT = 48
        const val TIMEOUT = 40L
    }
}
