package io.github.lsk0522.gyeol.auto

import android.app.NotificationManager
import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.MediaStore
import androidx.core.content.getSystemService
import androidx.core.net.toUri
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.lsk0522.gyeol.GyeolApp
import io.github.lsk0522.gyeol.MainActivity
import io.github.lsk0522.gyeol.ai.Models
import io.github.lsk0522.gyeol.core.auto.AutoSettings
import io.github.lsk0522.gyeol.core.auto.Problem
import io.github.lsk0522.gyeol.core.auto.Subject
import io.github.lsk0522.gyeol.core.edit.Adjustment
import io.github.lsk0522.gyeol.core.edit.Edits
import io.github.lsk0522.gyeol.core.edit.Picture
import io.github.lsk0522.gyeol.core.edit.SaveOptions
import io.github.lsk0522.gyeol.library.shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** The parts that only a real Android has: the image models, the graphics chip, the gallery and the notification. */
@RunWith(AndroidJUnit4::class)
class AutoOnDeviceTest {
    private val app = ApplicationProvider.getApplicationContext<Context>() as GyeolApp
    private val files = mutableListOf<File>()

    @Before
    fun allow() {
        listOf("READ_EXTERNAL_STORAGE", "WRITE_EXTERNAL_STORAGE", "POST_NOTIFICATIONS").forEach {
            shell("pm grant ${app.packageName} android.permission.$it") // Each exists only on some versions.
        }
    }

    @After
    fun cleanUp() {
        files.forEach { it.delete() }
        // Otherwise the next test would find its screen covered.
        app.batchSaver.stop()
        app.batchSaver.hide()
    }

    /** The numbers come from the same models run on a computer. */
    @Test
    fun theModelsSeeWhatTheySawInTraining() = runBlocking<Unit> {
        val models = SceneModels(Models(app.assets), app.assets)
        val scenery = models.look(scenery())
        assertEquals(Subject.LANDSCAPE, scenery?.guess?.subject)
        assertEquals(0.896f, scenery!!.guess.confidence, 0.03f)
        assertTrue(scenery.faces.isEmpty())

        val face = models.look(face())!!.faces.single()
        assertEquals(0.5f, (face.left + face.right) / 2, 0.08f)
        assertTrue("$face", face.top in 0.1f..0.5f && face.bottom in 0.5f..0.95f && face.confidence > 0.8f)
    }

    @Test
    fun aDarkPhotoIsBrightenedSavedAndTakenBack() = runBlocking(Dispatchers.Main) {
        val photo = file(scenery(0.5f), scale = 8)
        val session = AutoSession(app.autoTools, photo, AutoSettings(), AutoMemory())
        await { session.plan != null && session.comparison?.let { it.before !== it.after } == true }
        val plan = session.plan!!
        assertTrue("$plan", plan.reading.has(Problem.DARK))
        assertTrue(plan.edits[Adjustment.EXPOSURE] > 0)
        val comparison = session.comparison!!
        assertBrighter(comparison.after, comparison.before)
        await { session.samples.size == 3 }

        session.save(SaveOptions())
        await { session.isSaved }
        val copy = session.memory.saved!!.uri
        val saved = app.contentResolver.openInputStream(copy)!!.use { BitmapFactory.decodeStream(it) }
        assertEquals(320 * 8 to 240 * 8, saved.width to saved.height)
        assertBrighter(saved, comparison.before)

        session.undoSave()
        assertNull(session.memory.saved)
        await { runCatching { app.contentResolver.openInputStream(copy)!!.close() }.isFailure }
        // The original is still as it was.
        assertNotNull(app.contentResolver.openInputStream(photo)?.use { BitmapFactory.decodeStream(it) })
        session.onRetired()
    }

    @Test
    fun manyPhotosAreSavedWithANotification() = runBlocking {
        val jobs = List(4) { SaveJob(file(scenery(0.5f + it / 10f), scale = 6), Edits().with(Adjustment.EXPOSURE, 40)) }
        val missing = SaveJob(File(app.cacheDir, "nothing.jpg").toUri(), Edits())
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { app.batchSaver.start(jobs + missing, SaveOptions()) }
            val notifications = app.getSystemService<NotificationManager>()!!
            var wasNotified = false
            await {
                wasNotified = wasNotified || notifications.activeNotifications.isNotEmpty()
                app.batchSaver.progress.value?.isFinished == true
            }
            val end = app.batchSaver.progress.value!!
            assertEquals(4, end.saved)
            assertEquals(1, end.failed)
            assertTrue("There was no notification", wasNotified)
            // Nothing is left behind for someone who watched.
            await { notifications.activeNotifications.isEmpty() }
            scenario.onActivity { app.batchSaver.hide() }
            assertNull(app.batchSaver.progress.value)
        }
    }

    /** Only what the camera takes after the switch was turned on, and only once. */
    @Test
    fun aNewPhotoIsCorrectedByItself() = runBlocking {
        listOf("READ_MEDIA_IMAGES", "ACCESS_MEDIA_LOCATION").forEach { shell("pm grant ${app.packageName} android.permission.$it") }
        await { app.settingsStore.settings.value != null }
        val name = "gyeol-new-${System.currentTimeMillis()}"
        // Where the shell may read it.
        val photo = File(app.getExternalFilesDir(null), "new.jpg").also { files += it }
        photo.writeBytes(File(file(scenery(0.5f), scale = 4).path!!).readBytes())
        val paths = listOf("/sdcard/DCIM/Camera/$name.jpg", "/sdcard/Download/$name-not.jpg")
        val notifications = app.getSystemService<NotificationManager>()!!
        app.settingsStore.update { it.copy(auto = it.auto.copy(correctsNew = true)) }
        try {
            app.newPhotos.follow()
            shell("mkdir -p /sdcard/DCIM/Camera /sdcard/Download")
            for (path in paths) {
                shell("cp $photo $path")
                shell("am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file://$path")
            }
            // Without a hint, so this also shows that Android tells about the photo.
            await(120) { copiesOf(name).isNotEmpty() }
            app.newPhotos.correct()
            assertEquals(1, copiesOf(name).size)
            assertEquals(0, copiesOf("$name-not").size)
            await { notifications.activeNotifications.isNotEmpty() }
        } finally {
            app.settingsStore.update { it.copy(auto = it.auto.copy(correctsNew = false)) }
            app.newPhotos.follow()
            notifications.cancelAll() // It stays until someone looks at it.
            for (path in paths) {
                shell("rm $path")
                shell("content delete --uri content://media/external/images/media --where _data='${path.replace("/sdcard", "/storage/emulated/0")}'")
            }
            copiesOf(name).forEach { app.contentResolver.delete(it, null, null) }
        }
    }

    private fun copiesOf(name: String): List<Uri> {
        val images = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val title = MediaStore.MediaColumns.DISPLAY_NAME
        return app.contentResolver.query(images, arrayOf("_id"), "$title LIKE ?", arrayOf("${name}_Gyeol%"), null)!!.use {
            buildList { while (it.moveToNext()) add(ContentUris.withAppendedId(images, it.getLong(0))) }
        }
    }

    private suspend fun await(seconds: Long = 60, check: suspend () -> Boolean) {
        // Made here, because after the wait nobody knows anymore which line asked for it.
        val late = AssertionError("Still not so after $seconds s")
        withTimeoutOrNull(seconds * 1000) {
            while (!check()) delay(20)
            true
        } ?: throw late
    }

    private fun picture(color: (Int, Int) -> Triple<Int, Int, Int>) = Picture(WIDTH, HEIGHT, IntArray(WIDTH * HEIGHT) {
        val (r, g, b) = color(it % WIDTH, it / WIDTH)
        (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    })

    /** Sky over the sea. */
    private fun scenery(light: Float = 1f) = picture { x, y ->
        val (r, g, b) = if (y < 130) Triple(90 + y, 130 + y / 2, 220 - y / 3)
        else Triple(20 + (240 - y) / 4, 60 + (240 - y) / 3, 110 + (x + y * 3) % 17)
        Triple((r * light).toInt(), (g * light).toInt(), (b * light).toInt())
    }

    private fun face() = picture { x, y ->
        fun within(cx: Int, cy: Int, a: Int, b: Int): Boolean {
            val dx = (x - cx).toFloat() / a
            val dy = (y - cy).toFloat() / b
            return dx * dx + dy * dy <= 1
        }
        fun either(apart: Int, cy: Int, a: Int, b: Int) = within(160 - apart, cy, a, b) || within(160 + apart, cy, a, b)
        when {
            within(160, 152, 20, 6) -> Triple(180, 80, 80)
            within(160, 127, 6, 11) -> Triple(205, 155, 125)
            either(22, 91, 14, 3) -> Triple(70, 45, 35)
            either(22, 105, 5, 5) -> Triple(40, 30, 30)
            either(22, 105, 11, 6) -> Triple(250, 250, 250)
            within(160, 120, 55, 75) -> Triple(225, 180, 150)
            within(160, 110, 68, 88) -> Triple(60, 40, 30)
            else -> Triple(120, 150, 170)
        }
    }

    private fun file(picture: Picture, scale: Int): Uri {
        val small = Bitmap.createBitmap(picture.pixels, picture.width, picture.height, Bitmap.Config.ARGB_8888)
        val large = Bitmap.createScaledBitmap(small, picture.width * scale, picture.height * scale, true)
        val file = File(app.cacheDir, "auto-${System.nanoTime()}.jpg").also(files::add)
        file.outputStream().use { large.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        return file.toUri()
    }

    /** The sky gets much lighter and the sea a little darker, which together is about 1.3 times the light. */
    private fun assertBrighter(corrected: Bitmap, original: Bitmap) {
        val before = brightness(original)
        val after = brightness(corrected)
        assertTrue("It went from $before to $after", after > before * 1.2f)
    }

    private fun brightness(bitmap: Bitmap): Float {
        val pixels = Bitmap.createScaledBitmap(bitmap, 32, 24, true).toPicture().pixels
        return pixels.sumOf { (it shr 16 and 0xFF) + (it shr 8 and 0xFF) + (it and 0xFF) } / 3f / pixels.size
    }

    private companion object {
        const val WIDTH = 320
        const val HEIGHT = 240
    }
}
