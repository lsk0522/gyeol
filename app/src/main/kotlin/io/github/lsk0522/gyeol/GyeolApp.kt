package io.github.lsk0522.gyeol

import android.app.Application
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.preferencesDataStoreFile
import io.github.lsk0522.gyeol.auto.AutoTools
import io.github.lsk0522.gyeol.auto.BatchSaver
import io.github.lsk0522.gyeol.auto.NewPhotos
import io.github.lsk0522.gyeol.auto.PhotoReader
import io.github.lsk0522.gyeol.auto.SavingService
import io.github.lsk0522.gyeol.auto.SceneModels
import io.github.lsk0522.gyeol.edit.ColorFileStore
import io.github.lsk0522.gyeol.edit.DraftStore
import io.github.lsk0522.gyeol.edit.EditorTools
import io.github.lsk0522.gyeol.edit.HistoryStore
import io.github.lsk0522.gyeol.edit.PhotoEngine
import io.github.lsk0522.gyeol.edit.PhotoSaver
import io.github.lsk0522.gyeol.edit.PresetStore
import io.github.lsk0522.gyeol.library.LibraryStore
import io.github.lsk0522.gyeol.library.Thumbnails
import io.github.lsk0522.gyeol.settings.SettingsStore
import io.github.lsk0522.gyeol.video.Filmstrips
import io.github.lsk0522.gyeol.video.VideoDrafts
import io.github.lsk0522.gyeol.video.VideoExporter
import io.github.lsk0522.gyeol.video.VideoFiles
import io.github.lsk0522.gyeol.video.VideoSaver
import io.github.lsk0522.gyeol.video.VideoSavingService
import io.github.lsk0522.gyeol.video.VideoTools
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

class GyeolApp : Application() {
    internal val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** One per process: DataStore does not allow two readers of the same file. */
    val settingsStore by lazy {
        SettingsStore(
            PreferenceDataStoreFactory.create { preferencesDataStoreFile("settings") },
            scope,
        )
    }
    val library by lazy {
        LibraryStore(this, scope, live = settingsStore.settings.map { it?.liveLibrary ?: true })
    }
    val thumbnails by lazy { Thumbnails(this) }
    val drafts by lazy { DraftStore(File(filesDir, "drafts"), scope) }
    private val colorFiles by lazy { ColorFileStore(File(filesDir, "colors"), scope) }
    val presets by lazy { PresetStore(File(filesDir, "presets.txt"), colorFiles, scope) }
    val photoEngine by lazy { PhotoEngine(resources, colorFiles::cube) }
    val photoSaver by lazy { PhotoSaver(this, photoEngine, makeRoom = thumbnails::forget) }
    val editorTools by lazy {
        EditorTools(
            contentResolver, resources, drafts, photoEngine, photoSaver,
            HistoryStore(File(filesDir, "history"), scope), presets, colorFiles,
        )
    }
    val batchSaver by lazy {
        BatchSaver(
            scope,
            save = { job, options, onProgress -> photoSaver.save(job.uri, job.edits, options, onProgress) },
            onStart = { SavingService.start(this) },
        )
    }
    val autoTools by lazy { AutoTools(editorTools, PhotoReader(contentResolver, SceneModels(assets)), batchSaver) }

    private val videoFiles by lazy { VideoFiles(this) }
    private val videoDrafts by lazy { VideoDrafts(File(filesDir, "videos"), scope) }
    private val videoExporter by lazy { VideoExporter(this, colorFiles::cube, videoFiles) }
    val videoSaver by lazy {
        VideoSaver(
            this, scope, videoExporter::write,
            onStart = { VideoSavingService.start(this) },
            onSaved = { job -> videoDrafts.markSaved(job.draft, job.edits) },
        )
    }
    val videoTools by lazy {
        VideoTools(videoFiles, Filmstrips(this, videoFiles), videoDrafts, videoSaver, videoExporter::hasPlace)
    }

    val newPhotos by lazy { NewPhotos(this, autoTools, settingsStore.settings) }

    /** What another app has sent here and nobody has opened yet. */
    val arrival = MutableStateFlow<Arrival?>(null)

    /** Whether the user can see the app right now. */
    var isOnScreen = false
}
