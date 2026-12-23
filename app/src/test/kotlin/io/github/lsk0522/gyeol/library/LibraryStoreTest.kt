package io.github.lsk0522.gyeol.library

import android.Manifest.permission.READ_EXTERNAL_STORAGE
import android.Manifest.permission.READ_MEDIA_IMAGES
import android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.lsk0522.gyeol.core.Library
import io.github.lsk0522.gyeol.core.LibraryAccess
import io.github.lsk0522.gyeol.core.MediaKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class LibraryStoreTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val scope = CoroutineScope(Dispatchers.Default + Job())
    private lateinit var gallery: FakeGallery

    @Before
    fun setUp() {
        gallery = Robolectric.setupContentProvider(FakeGallery::class.java, "media")
        gallery.rows += FakeGallery.Row(id = 1, taken = 1_000)
    }

    @After
    fun tearDown() = scope.cancel()

    @Test
    fun aNewPhotoAppearsByItself() = runBlocking {
        val store = allowedStore()
        val screen = show(store)
        store.awaitPhotos { it.items.size == 1 }

        add(FakeGallery.Row(id = 2, taken = 2_000))
        val library = store.awaitPhotos { it.items.size == 2 }
        assertEquals(listOf(2L, 1L), library.items.map { it.id })
        assertEquals(setOf(2L), library.arrived)
        screen.cancel()
    }

    @Test
    fun photosTakenWhileAwayAreCountedOnReturn() = runBlocking {
        val store = allowedStore()
        val screen = show(store)
        store.awaitPhotos { it.items.size == 1 }
        screen.cancel()
        store.markSeen()

        add(FakeGallery.Row(id = 2, taken = 2_000))
        add(FakeGallery.Row(id = 3, taken = 3_000))
        val again = show(store)
        assertEquals(setOf(2L, 3L), store.awaitPhotos { it.items.size == 3 }.arrived)
        store.markSeen()
        assertEquals(emptySet<Long>(), store.awaitPhotos { it.items.size == 3 }.arrived)
        again.cancel()
    }

    @Test
    fun nothingIsReadWithoutPermission() = runBlocking {
        val store = LibraryStore(app, scope)
        val screen = show(store)
        assertEquals(Library(LibraryAccess.NONE), store.awaitPhotos { true })
        assertEquals(0, gallery.reads)

        allow()
        store.refresh()
        val library = store.awaitPhotos { it.items.isNotEmpty() }
        assertEquals(LibraryAccess.ALL, library.access)
        assertEquals(emptySet<Long>(), library.arrived)
        screen.cancel()
    }

    @Test
    fun aPhotoWithoutADateUsesItsFileDate() = runBlocking {
        gallery.rows.clear()
        gallery.rows += FakeGallery.Row(id = 7, taken = null, modified = 50)
        val store = allowedStore()
        val screen = show(store)
        assertEquals(50_000L, store.awaitPhotos { it.items.isNotEmpty() }.items.single().takenAt)
        screen.cancel()
    }

    @Test
    @Config(sdk = [36])
    fun allowingSomePhotosIsNotFullAccess() {
        shadowOf(app).grantPermissions(READ_MEDIA_VISUAL_USER_SELECTED)
        assertEquals(LibraryAccess.SELECTED, LibraryPermissions.current(app))
        shadowOf(app).grantPermissions(*LibraryPermissions.toRequest)
        assertEquals(LibraryAccess.ALL, LibraryPermissions.current(app))
    }

    @Test
    fun asksOnlyForWhatThisAndroidVersionKnows() {
        val old = android.os.Build.VERSION.SDK_INT < 33
        assertEquals(old, READ_EXTERNAL_STORAGE in LibraryPermissions.toRequest)
        assertEquals(!old, READ_MEDIA_IMAGES in LibraryPermissions.toRequest)
    }

    private fun allow() = shadowOf(app).grantPermissions(*LibraryPermissions.toRequest)

    private fun allowedStore(): LibraryStore {
        allow()
        return LibraryStore(app, scope)
    }

    /** Stands in for a screen that is showing the photos. */
    private suspend fun show(store: LibraryStore): Job {
        val screen = scope.launch { store.library(MediaKind.PHOTO).collect {} }
        delay(50)
        return screen
    }

    private suspend fun LibraryStore.awaitPhotos(check: (Library) -> Boolean): Library =
        withTimeout(5_000) { library(MediaKind.PHOTO).filterNotNull().first(check) }

    private fun add(row: FakeGallery.Row) {
        gallery.rows += row
        app.contentResolver.notifyChange(MediaKind.PHOTO.collection, null)
    }
}

/** Answers like Android's own gallery database. */
class FakeGallery : ContentProvider() {
    data class Row(val id: Long, val taken: Long?, val modified: Long = 1, val duration: Long = 0)

    val rows = java.util.concurrent.CopyOnWriteArrayList<Row>()

    @Volatile
    var reads = 0

    override fun query(uri: Uri, columns: Array<String>?, where: String?, args: Array<String>?, order: String?): Cursor {
        reads++
        return MatrixCursor(columns!!).apply {
            rows.forEach { row ->
                addRow(
                    columns.map {
                        when (it) {
                            "_id" -> row.id
                            "datetaken" -> row.taken
                            "date_modified" -> row.modified
                            "duration" -> row.duration
                            else -> error("Unknown column $it")
                        }
                    },
                )
            }
        }
    }

    override fun onCreate() = true
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, where: String?, args: Array<String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, where: String?, args: Array<String>?) = 0
}
