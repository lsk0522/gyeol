package io.github.lsk0522.gyeol

import androidx.core.net.toUri
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.lsk0522.gyeol.core.edit.Adjustment
import io.github.lsk0522.gyeol.core.edit.EditHistory
import io.github.lsk0522.gyeol.core.edit.Edits
import io.github.lsk0522.gyeol.core.edit.LookChoice
import io.github.lsk0522.gyeol.core.edit.Part
import io.github.lsk0522.gyeol.core.edit.Preset
import io.github.lsk0522.gyeol.core.edit.PresetBackup
import io.github.lsk0522.gyeol.core.edit.Presets
import io.github.lsk0522.gyeol.core.edit.Version
import io.github.lsk0522.gyeol.edit.ColorFileStore
import io.github.lsk0522.gyeol.edit.HistoryStore
import io.github.lsk0522.gyeol.edit.PresetStore
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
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

/** What the user made for later has to be there after the app was closed. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class ExpertStoresTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val scopes = mutableListOf<CoroutineScope>()
    private val brighter = Edits().with(Adjustment.EXPOSURE, 35)
    private val photo = "content://a/1".toUri()

    /** The app as it is after a start, on the files in [name]. */
    private inner class Started(name: String = "phone") {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default).also(scopes::add)
        private val root = File(folder.root, name)
        val presetFile = root.resolve("presets.txt")
        val colorFiles = ColorFileStore(root.resolve("colors"), scope)
        val presets = PresetStore(presetFile, colorFiles, scope)
        val histories = HistoryStore(root.resolve("history"), scope)

        suspend fun all() = presets.presets.first { it != null }!!.all
    }

    @After
    fun tearDown() = scopes.forEach { it.cancel() }

    @Test
    fun presetsAreStillThereAfterARestart() = test {
        val app = Started()
        assertEquals(emptyList<Preset>(), app.all())
        repeat(12) { place -> app.presets.update { it.plus(preset("내 색 $place", brighter)) } }
        app.presets.update { it.without(0) }
        val expected = List(9) { preset("내 색 ${it + 1}", brighter) }
        assertEquals(expected, app.all())
        until { app.presetFile.exists() && Presets.decode(app.presetFile.readText()).all == expected }
        assertEquals(expected, Started().all())
    }

    @Test
    fun aBackupTakesTheColorFilesAlong() = test {
        val old = Started("old")
        val file = checkNotNull(old.colorFiles.open("Warm.cube", CUBE))
        val preset = preset("영화", brighter.withProfile(LookChoice(file.id, 70)))
        old.all()
        old.presets.update { it.plus(preset) }
        val text = old.presets.backup().encode()

        val new = Started("new")
        val merged = new.presets.restore(checkNotNull(PresetBackup.decode(text)))
        assertEquals(1, merged.added)
        assertEquals(listOf(preset), new.all())
        assertNotNull(new.colorFiles.cube(file.id))
        assertEquals(1, new.presets.restore(checkNotNull(PresetBackup.decode(text))).alreadyThere)
        assertEquals("Warm.cube", Started("new").colorFiles.files.first { it.isNotEmpty() }.single().name)
    }

    @Test
    fun openedColorFilesAreKeptOnceUntilRemoved() = test {
        val app = Started()
        val file = checkNotNull(app.colorFiles.open("a.cube", CUBE))
        assertEquals(file.id, app.colorFiles.open("b.cube", CUBE)?.id)
        assertNull(app.colorFiles.open("c.cube", "not a colour file"))
        val again = Started().colorFiles
        assertEquals(1, again.files.first { it.isNotEmpty() }.size)
        again.remove(file.id)
        assertNull(Started().colorFiles.cube(file.id))
    }

    @Test
    fun stepsAndVersionsAreStillThereAfterARestart() = test {
        val app = Started()
        assertNull(app.histories.history(photo))
        val history = EditHistory(Edits()).change(brighter).commit().change(brighter.with(Adjustment.CONTRAST, 8)).commit()
        val versions = listOf(Version("밝게", brighter, 1_000))
        app.histories.put(photo, history)
        app.histories.put(photo, versions)
        assertEquals(history, app.histories.history(photo))

        val again = Started().histories
        assertEquals(history, again.history(photo))
        assertEquals(versions, again.versions(photo))
        assertEquals(emptyList<Version>(), again.versions("content://a/2".toUri()))
    }

    @Test
    fun forgettingAPhotoKeepsItsVersions() = test {
        val app = Started()
        val versions = listOf(Version("밝게", brighter, 1_000))
        app.histories.put(photo, EditHistory(Edits()).change(brighter).commit())
        app.histories.put(photo, versions)
        app.histories.forget(photo)
        assertNull(app.histories.history(photo))
        assertEquals(versions, app.histories.versions(photo))
        assertNull(Started().histories.history(photo))
    }

    private fun preset(name: String, edits: Edits) = Preset.of(name, edits, Part.entries.toSet())

    private fun test(body: suspend () -> Unit) = runBlocking<Unit> { withTimeout(10_000) { body() } }

    private suspend fun until(condition: () -> Boolean) {
        while (!condition()) delay(10)
    }

    private companion object {
        val CUBE = "LUT_3D_SIZE 2\n" + List(8) { "${it and 1} ${(it shr 1 and 1) * 0.9} ${(it shr 2) * 0.8}" }.joinToString("\n")
    }
}
