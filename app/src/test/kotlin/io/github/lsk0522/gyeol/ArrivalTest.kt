package io.github.lsk0522.gyeol

import android.content.Intent
import android.net.Uri
import androidx.core.net.toUri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [24, 36])
class ArrivalTest {
    private val one = "content://media/external/images/media/1".toUri()
    private val two = "content://media/external/images/media/2".toUri()

    private fun arrival(intent: Intent) = Arrival.from(intent, "io.github.lsk0522.gyeol")

    @Test
    fun takesWhatIsSharedOrEdited() {
        assertEquals(Arrival(listOf(one), false), arrival(Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, one)))
        val many = Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, arrayListOf(one, two, one))
        assertEquals(Arrival(listOf(one, two), false), arrival(many))
        assertEquals(Arrival(listOf(one), true), arrival(Intent(Intent.ACTION_EDIT, one)))
    }

    @Test
    fun neverOpensTheAppsOwnFiles() {
        for (uri in listOf(
            "file:///data/data/io.github.lsk0522.gyeol/files/presets.txt",
            "content://io.github.lsk0522.gyeol.files/shared/a.jpg",
        )) {
            assertNull(arrival(Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uri.toUri())))
        }
        assertNull(arrival(Intent(Intent.ACTION_MAIN)))
        assertNull(arrival(Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, "text")))
        assertNull(arrival(Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, Uri.EMPTY)))
    }
}
