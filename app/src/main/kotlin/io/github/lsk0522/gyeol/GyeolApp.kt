package io.github.lsk0522.gyeol

import android.app.Application
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.preferencesDataStoreFile
import io.github.lsk0522.gyeol.library.LibraryStore
import io.github.lsk0522.gyeol.library.Thumbnails
import io.github.lsk0522.gyeol.settings.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.map

class GyeolApp : Application() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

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
}
