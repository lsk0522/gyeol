package io.github.lsk0522.gyeol.video

import android.content.Context
import android.graphics.Color
import android.graphics.SurfaceTexture
import android.net.Uri
import android.view.Surface
import androidx.compose.ui.geometry.Rect
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.lsk0522.gyeol.GyeolApp
import io.github.lsk0522.gyeol.core.edit.Adjustment
import io.github.lsk0522.gyeol.core.edit.Edits
import io.github.lsk0522.gyeol.core.edit.placement
import io.github.lsk0522.gyeol.core.video.SECOND
import io.github.lsk0522.gyeol.core.video.VideoEdits
import io.github.lsk0522.gyeol.edit.Look
import java.io.File
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VideoPreviewTest {
    private val app = ApplicationProvider.getApplicationContext<Context>() as GyeolApp

    /** Something else can want the picture drawn again before the player has brought another frame. */
    @Test
    fun aFrameOfARemovedPieceIsNotDrawnAgain() {
        val file = File(app.cacheDir, "preview.mp4")
        TestVideo.write(file, frames = 60) { Color.rgb(90, 90, 90) }
        val source = runBlocking { app.videoTools.files.open(Uri.fromFile(file)) }!!
        val whole = VideoEdits(source).split(SECOND)
        val scope = MainScope()
        val texture = SurfaceTexture(0).apply { setDefaultBufferSize(320, 240) }
        val surface = Surface(texture)
        val player = onMain { VideoPlayer(app, { null }, app.videoTools.files, whole, scope) }
        try {
            player.preview.attach(surface, 320, 240)
            val look = Look(Edits(), Edits().placement(320, 240), 320, 240, Rect(0f, 0f, 320f, 240f))
            player.preview.show(look)
            onMain { player.seek(SECOND * 3 / 2) }
            waitFor { onMain { player.shown }?.moment?.clip == 1 }

            // Only the preview is told, so no other frame can come to help.
            player.preview.update(whole.remove(1))
            player.preview.show(look.copy(background = Triple(1f, 1f, 1f)))
            player.preview.update(whole.remove(1).with(0, Edits().with(Adjustment.EXPOSURE, 100)))
            player.preview.resize(320, 240)

            // It goes on with the next one.
            onMain { player.update(whole.remove(1), SECOND / 2) }
            waitFor { onMain { player.shown }?.let { it.moment.clip == 0 && it.time < SECOND } == true }
            assertNotNull(runBlocking { withTimeout(TIMEOUT) { player.preview.still(64) } })
            assertFalse(player.preview.hasFailed.value)
        } finally {
            onMain { player.close() }
            scope.cancel()
            surface.release()
            texture.release()
            file.delete()
        }
    }

    private fun waitFor(isThere: () -> Boolean) {
        val end = System.currentTimeMillis() + TIMEOUT
        while (!isThere()) {
            assertTrue("It did not happen in time", System.currentTimeMillis() < end)
            Thread.sleep(50)
        }
    }

    private fun <T> onMain(work: () -> T): T {
        var result: Result<T>? = null
        InstrumentationRegistry.getInstrumentation().runOnMainSync { result = runCatching(work) }
        return result!!.getOrThrow()
    }

    private companion object {
        const val TIMEOUT = 40_000L
    }
}
