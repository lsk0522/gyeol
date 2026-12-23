package io.github.lsk0522.gyeol.settings

import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.lsk0522.gyeol.core.AppIcon
import io.github.lsk0522.gyeol.core.AppSettings
import io.github.lsk0522.gyeol.core.BottomBar
import io.github.lsk0522.gyeol.core.IconChoice
import io.github.lsk0522.gyeol.core.Rgb
import io.github.lsk0522.gyeol.core.Scene
import io.github.lsk0522.gyeol.core.SceneColors
import io.github.lsk0522.gyeol.core.ThemeMode
import io.github.lsk0522.gyeol.core.edit.SaveFormat
import io.github.lsk0522.gyeol.core.edit.SaveOptions
import io.github.lsk0522.gyeol.core.edit.SaveQuality
import io.github.lsk0522.gyeol.core.edit.SaveSize
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The app's settings, kept on the device between launches.
 *
 * It lives as long as the app does, so closing the screen right after a change still saves it.
 */
class SettingsStore(private val dataStore: DataStore<Preferences>, scope: CoroutineScope) {
    private val state = MutableStateFlow<AppSettings?>(null)

    /** Null only while the saved settings are being read. */
    val settings: StateFlow<AppSettings?> = state.asStateFlow()

    init {
        scope.launch {
            val saved = load()
            state.value = saved
            // Dragging changes settings many times a second; only the latest value needs saving.
            state.filterNotNull().dropWhile { it == saved }.conflate().collect { settings ->
                try {
                    save(settings)
                } catch (e: IOException) {
                    Log.w("Gyeol", "Could not save settings", e)
                }
            }
        }
    }

    /** Applies at once on screen, then saves in the background. */
    fun update(change: (AppSettings) -> AppSettings) {
        state.update { it?.let(change) }
    }

    /** Reads what is on the device right now. */
    suspend fun load(): AppSettings {
        // An unreadable file must not stop the app from opening.
        val saved = dataStore.data
            .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
            .first()
        return AppSettings(
            bottomBar = BottomBar.decode(saved[BOTTOM_BAR]),
            themeMode = ThemeMode.decode(saved[THEME_MODE]),
            sceneColors = SceneColors(
                Scene.entries.mapNotNull { scene ->
                    saved[sceneKey(scene)]?.let(Rgb::parse)?.let { scene to it }
                }.toMap(),
            ),
            touchVibration = saved[TOUCH_VIBRATION] ?: true,
            icon = IconChoice(AppIcon.decode(saved[ICON]), ThemeMode.decode(saved[ICON_MODE])),
            liveLibrary = saved[LIVE_LIBRARY] ?: true,
            welcomed = saved[WELCOMED] ?: false,
            saveOptions = SaveOptions().let { default ->
                SaveOptions(
                    format = SaveFormat.entries.find { it.id == saved[SAVE_FORMAT] } ?: default.format,
                    quality = SaveQuality.entries.find { it.id == saved[SAVE_QUALITY] } ?: default.quality,
                    size = SaveSize.entries.find { it.id == saved[SAVE_SIZE] } ?: default.size,
                    keepLocation = saved[SAVE_LOCATION] ?: default.keepLocation,
                )
            },
        )
    }

    private suspend fun save(settings: AppSettings) {
        dataStore.edit { prefs ->
            prefs[BOTTOM_BAR] = settings.bottomBar.encode()
            prefs[THEME_MODE] = settings.themeMode.id
            prefs[TOUCH_VIBRATION] = settings.touchVibration
            prefs[ICON] = settings.icon.icon.id
            prefs[ICON_MODE] = settings.icon.mode.id
            prefs[LIVE_LIBRARY] = settings.liveLibrary
            prefs[WELCOMED] = settings.welcomed
            prefs[SAVE_FORMAT] = settings.saveOptions.format.id
            prefs[SAVE_QUALITY] = settings.saveOptions.quality.id
            prefs[SAVE_SIZE] = settings.saveOptions.size.id
            prefs[SAVE_LOCATION] = settings.saveOptions.keepLocation
            Scene.entries.forEach { scene ->
                val color = settings.sceneColors.custom[scene]
                if (color == null) prefs.remove(sceneKey(scene)) else prefs[sceneKey(scene)] = color.toHex()
            }
        }
    }

    private companion object {
        val BOTTOM_BAR = stringPreferencesKey("bottom_bar")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val TOUCH_VIBRATION = booleanPreferencesKey("touch_vibration")
        val ICON = stringPreferencesKey("app_icon")
        val ICON_MODE = stringPreferencesKey("app_icon_mode")
        val LIVE_LIBRARY = booleanPreferencesKey("live_library")
        val WELCOMED = booleanPreferencesKey("welcomed")
        val SAVE_FORMAT = stringPreferencesKey("save_format")
        val SAVE_QUALITY = stringPreferencesKey("save_quality")
        val SAVE_SIZE = stringPreferencesKey("save_size")
        val SAVE_LOCATION = booleanPreferencesKey("save_location")
        fun sceneKey(scene: Scene) = stringPreferencesKey("scene_color_${scene.id}")
    }
}
