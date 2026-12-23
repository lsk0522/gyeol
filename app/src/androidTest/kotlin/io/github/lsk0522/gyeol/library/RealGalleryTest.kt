package io.github.lsk0522.gyeol.library

import android.content.Context
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.lsk0522.gyeol.GyeolApp
import io.github.lsk0522.gyeol.core.LibraryAccess
import io.github.lsk0522.gyeol.core.MediaKind
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith

/** Uses the gallery of the device or emulator itself. */
@RunWith(AndroidJUnit4::class)
class RealGalleryTest {
    private val app = ApplicationProvider.getApplicationContext<Context>() as GyeolApp

    @Test
    fun aPictureSavedByAnotherProgramAppearsWhileWatching() = runBlocking<Unit> {
        LibraryPermissions.toRequest.forEach { shell("pm grant ${app.packageName} $it") }
        app.library.refresh()
        val photos = app.library.library(MediaKind.PHOTO)
        val screen = launch { photos.collect {} }
        val before = withTimeout(TIMEOUT) { photos.filterNotNull().first { it.access == LibraryAccess.ALL } }

        val file = "/sdcard/Pictures/gyeol-test-${System.currentTimeMillis()}.png"
        shell("mkdir -p /sdcard/Pictures")
        shell("screencap -p $file")
        // Android 7 only looks for new files when told to. A camera app does the same.
        shell("am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file://$file")
        val started = SystemClock.elapsedRealtime()
        val after = withTimeout(TIMEOUT) { photos.filterNotNull().first { it.arrived.isNotEmpty() } }
        println("Appeared after ${SystemClock.elapsedRealtime() - started} ms")

        assertEquals(before.items.size + 1, after.items.size)
        assertNotNull(app.thumbnails.load(after.items.single { it.id in after.arrived }))
        screen.cancel()
        shell("rm $file")
    }

    /** Waits until the command is done, and returns what it printed. */
    private fun shell(command: String): String {
        val output = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        return ParcelFileDescriptor.AutoCloseInputStream(output).bufferedReader().use { it.readText() }
    }

    private companion object {
        const val TIMEOUT = 20_000L
    }
}
