package io.github.lsk0522.gyeol

import android.graphics.Bitmap
import androidx.core.net.toUri
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.lsk0522.gyeol.core.edit.Adjustment
import io.github.lsk0522.gyeol.core.edit.Edits
import io.github.lsk0522.gyeol.edit.Draft
import io.github.lsk0522.gyeol.edit.DraftStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class DraftStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val brighter = Edits().with(Adjustment.EXPOSURE, 35)
    private val directory get() = folder.root.resolve("drafts")

    @After
    fun tearDown() = scope.cancel()

    @Test
    fun editsComeBackAfterTheAppWasClosed() = runBlocking<Unit> {
        val store = DraftStore(directory, scope)
        store.put(Draft("content://a/1".toUri(), brighter, editedAt = 1, takenAt = 7))
        store.await { it.size == 1 }
        store.put(Draft("content://a/2".toUri(), brighter, editedAt = 2, isSaved = true))
        store.await { it.size == 2 }
        awaitFiles(2)

        val again = DraftStore(directory, scope).await { true }
        assertEquals(store.drafts.value, again)
        assertEquals(listOf("content://a/2", "content://a/1"), again.map { it.uri.toString() })
    }

    @Test
    fun goingBackToTheOriginalForgetsThePhoto() = runBlocking<Unit> {
        val store = DraftStore(directory, scope)
        val uri = "content://a/1".toUri()
        store.put(Draft(uri, brighter, editedAt = 1))
        store.await { it.size == 1 }
        store.putPicture(uri) { Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888) }
        withTimeout(TIMEOUT) { store.picturesMade.first { it == 1 } }
        assertNotNull(store.picture(uri))

        store.put(Draft(uri, Edits(), editedAt = 2))
        store.await { it.isEmpty() }
        awaitFiles(0)
        assertNull(store.picture(uri))
    }

    @Test
    fun damagedFilesAreSkippedAndOldOnesLeave() = runBlocking<Unit> {
        directory.mkdirs()
        directory.resolve("broken.txt").writeText("nothing useful")
        val store = DraftStore(directory, scope)
        assertEquals(emptyList<Draft>(), store.await { true })
        repeat(55) {
            store.put(Draft("content://a/$it".toUri(), brighter, editedAt = it.toLong()))
            store.await { drafts -> drafts.firstOrNull()?.editedAt == it.toLong() }
        }
        assertEquals(50, store.drafts.value!!.size)
        awaitFiles(51)
        assertNull(store.find("content://a/0".toUri()))
    }

    @Test
    fun theLastOfManyQuickChangesIsKept() = runBlocking<Unit> {
        val store = DraftStore(directory, scope)
        repeat(100) { store.put(Draft("content://a/1".toUri(), brighter.with(Adjustment.CONTRAST, it), editedAt = it.toLong())) }
        store.await { it.singleOrNull()?.editedAt == 99L }
        delay(100)
        assertEquals(99, store.drafts.value!!.single().edits[Adjustment.CONTRAST])
    }

    private suspend fun DraftStore.await(condition: (List<Draft>) -> Boolean): List<Draft> =
        withTimeout(TIMEOUT) { drafts.filterNotNull().first(condition) }

    private suspend fun awaitFiles(count: Int) = withTimeout(TIMEOUT) {
        while (directory.list().orEmpty().count { !it.endsWith(".new") } != count) delay(10)
    }

    private companion object {
        const val TIMEOUT = 10_000L
    }
}
