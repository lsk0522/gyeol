package io.github.lsk0522.gyeol.edit

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.lsk0522.gyeol.GyeolApp
import io.github.lsk0522.gyeol.core.edit.Adjustment
import io.github.lsk0522.gyeol.core.edit.Crop
import io.github.lsk0522.gyeol.core.edit.Edits
import io.github.lsk0522.gyeol.core.edit.SaveFormat
import io.github.lsk0522.gyeol.core.edit.SaveOptions
import io.github.lsk0522.gyeol.core.edit.SaveSize
import io.github.lsk0522.gyeol.library.LibraryPermissions
import io.github.lsk0522.gyeol.library.shell
import java.io.File
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Saves into the real gallery of the device or emulator. */
@RunWith(AndroidJUnit4::class)
class PhotoSaverTest {
    private val app = ApplicationProvider.getApplicationContext<Context>() as GyeolApp
    private val resolver = app.contentResolver
    private val made = mutableListOf<Uri>()
    private lateinit var original: Uri
    private val edits = Edits().with(Adjustment.EXPOSURE, 50).with(Crop().turned(right = true))

    @Before
    fun putAPhotoInTheGallery() {
        LibraryPermissions.toRequest.forEach { shell("pm grant ${app.packageName} $it") }
        if (Build.VERSION.SDK_INT >= 29) shell("pm grant ${app.packageName} android.permission.ACCESS_MEDIA_LOCATION")
        else shell("pm grant ${app.packageName} android.permission.WRITE_EXTERNAL_STORAGE")

        val file = File(app.cacheDir, "original.jpg")
        file.outputStream().use { drawTestPicture(600, 400).compress(Bitmap.CompressFormat.JPEG, 95, it) }
        ExifInterface(file).apply {
            setLatLong(37.5, 127.0)
            setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, "2026:12:20 10:11:12")
            setAttribute(ExifInterface.TAG_MODEL, "Test camera")
            saveAttributes()
        }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "gyeol-original.jpg")
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT < 29) {
                @Suppress("DEPRECATION")
                val folder = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
                folder.mkdirs()
                @Suppress("DEPRECATION")
                put(MediaStore.MediaColumns.DATA, File(folder, "gyeol-original-${System.nanoTime()}.jpg").path)
            }
        }
        original = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)!!
        made += original
        resolver.openOutputStream(original)!!.use { out -> file.inputStream().use { it.copyTo(out) } }
    }

    @After
    fun tidyUp() = made.forEach { resolver.delete(it, null, null) }

    private fun bytes(uri: Uri) = resolver.openInputStream(uri)!!.use { it.readBytes() }

    private fun details(uri: Uri): ExifInterface {
        val whole = if (Build.VERSION.SDK_INT >= 29 && uri.authority == MediaStore.AUTHORITY) MediaStore.setRequireOriginal(uri) else uri
        return resolver.openInputStream(whole)!!.use { ExifInterface(it) }
    }

    private fun save(options: SaveOptions) = runBlocking { app.photoSaver.save(original, edits, options) }.also { made += it }

    @Test
    fun aCopyIsSavedAndTheOriginalStays() {
        val before = bytes(original)
        val saved = save(SaveOptions())
        assertArrayEquals(before, bytes(original))

        val bitmap = bytes(saved).let { BitmapFactory.decodeByteArray(it, 0, it.size) }
        assertEquals(400 to 600, bitmap.width to bitmap.height)
        assertTrue(resolver.nameOf(saved)!!.contains("_Gyeol"))
        with(details(saved)) {
            assertEquals("2026:12:20 10:11:12", getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL))
            assertEquals("Test camera", getAttribute(ExifInterface.TAG_MODEL))
            assertEquals(ExifInterface.ORIENTATION_NORMAL, getAttributeInt(ExifInterface.TAG_ORIENTATION, 0))
            assertNotNull(latLong)
            assertEquals(37.5, latLong!![0], 0.001)
        }
        // Saving the same photo again must not replace the first copy.
        val second = save(SaveOptions(keepLocation = false))
        assertTrue(second != saved && bytes(saved).isNotEmpty())
        assertNull(details(second).latLong)
    }

    @Test
    fun formatAndSizeAreAsChosen() {
        val bytes = bytes(save(SaveOptions(format = SaveFormat.PNG, size = SaveSize.HALF)))
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        assertEquals("image/png", options.outMimeType)
        assertEquals(200 to 300, options.outWidth to options.outHeight)
    }

    @Test
    fun whatIsSharedNeverSaysWhere() {
        val shared = runBlocking { app.photoSaver.copyToShare(original, edits, SaveOptions(keepLocation = true)) }
        assertNull(details(shared).latLong)
        assertEquals("Test camera", details(shared).getAttribute(ExifInterface.TAG_MODEL))
        assertEquals("image/jpeg", resolver.getType(shared))
    }

    @Test
    fun cancelingLeavesNothingBehind() = runBlocking<Unit> {
        fun count() = resolver.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, null, null, null, null)!!.use { it.count }
        val before = count()
        var last = 0f
        lateinit var job: Job
        job = launch(start = CoroutineStart.LAZY) {
            app.photoSaver.save(original, edits, SaveOptions()) { part ->
                last = part
                if (part > 0.1f) job.cancel()
            }
        }
        job.join()
        assertTrue("Stopped at $last", job.isCancelled && last < 1f)
        assertEquals(before, count())
        assertTrue(File(app.cacheDir, "saving").list().orEmpty().isEmpty())
    }

    @Test
    fun aMissingPhotoIsExplained() {
        val gone = Uri.withAppendedPath(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "987654321")
        val problem = runCatching { runBlocking { app.photoSaver.save(gone, edits, SaveOptions()) } }.exceptionOrNull()
        assertEquals(SaveProblem.UNREADABLE, (problem as SaveException).problem)
    }
}
