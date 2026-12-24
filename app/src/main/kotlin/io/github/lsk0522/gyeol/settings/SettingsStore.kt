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
import io.github.lsk0522.gyeol.core.auto.AutoSettings
import io.github.lsk0522.gyeol.core.auto.Style
import io.github.lsk0522.gyeol.core.auto.Taste
import io.github.lsk0522.gyeol.core.edit.SaveFormat
import io.github.lsk0522.gyeol.core.edit.SaveOptions
import io.github.lsk0522.gyeol.core.edit.SaveQuality
import io.github.lsk0522.gyeol.core.edit.SaveSize
import io.github.lsk0522.gyeol.core.edit.Watermark
import io.github.lsk0522.gyeol.core.edit.ToolList
import io.github.lsk0522.gyeol.core.video.ExportOptions
import io.github.lsk0522.gyeol.core.video.VideoFormat
import io.github.lsk0522.gyeol.core.video.VideoQuality
import io.github.lsk0522.gyeol.core.video.VideoRate
import io.github.lsk0522.gyeol.core.video.VideoSize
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
                    keepsHdr = saved[SAVE_HDR] ?: default.keepsHdr,
                    keepsDetails = saved[SAVE_DETAILS] ?: default.keepsDetails,
                    watermark = Watermark.decode(saved[SAVE_WATERMARK].orEmpty()),
                )
            },
            exportOptions = ExportOptions().let { default ->
                ExportOptions(
                    size = VideoSize.entries.find { it.id == saved[VIDEO_SIZE] } ?: default.size,
                    rate = VideoRate.entries.find { it.id == saved[VIDEO_RATE] } ?: default.rate,
                    quality = VideoQuality.entries.find { it.id == saved[VIDEO_QUALITY] } ?: default.quality,
                    format = VideoFormat.entries.find { it.id == saved[VIDEO_FORMAT] } ?: default.format,
                    keepLocation = saved[VIDEO_LOCATION] ?: default.keepLocation,
                )
            },
            auto = AutoSettings(
                usesAi = saved[AUTO_AI] ?: true,
                appliesAtOnce = saved[AUTO_AT_ONCE] ?: false,
                style = Style.entries.find { it.id == saved[AUTO_STYLE] },
                learns = saved[AUTO_LEARNS] ?: true,
                taste = Taste.decode(saved[AUTO_TASTE].orEmpty()),
                correctsNew = saved[AUTO_NEW] ?: false,
            ),
            tools = ToolList.decode(saved[TOOLS]),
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
            prefs[SAVE_HDR] = settings.saveOptions.keepsHdr
            prefs[SAVE_DETAILS] = settings.saveOptions.keepsDetails
            prefs[SAVE_WATERMARK] = settings.saveOptions.watermark.encode()
            prefs[VIDEO_SIZE] = settings.exportOptions.size.id
            prefs[VIDEO_RATE] = settings.exportOptions.rate.id
            prefs[VIDEO_QUALITY] = settings.exportOptions.quality.id
            prefs[VIDEO_FORMAT] = settings.exportOptions.format.id
            prefs[VIDEO_LOCATION] = settings.exportOptions.keepLocation
            prefs[AUTO_AI] = settings.auto.usesAi
            prefs[AUTO_AT_ONCE] = settings.auto.appliesAtOnce
            prefs[AUTO_STYLE] = settings.auto.style?.id.orEmpty()
            prefs[AUTO_LEARNS] = settings.auto.learns
            prefs[AUTO_NEW] = settings.auto.correctsNew
            prefs[AUTO_TASTE] = settings.auto.taste.encode()
            prefs[TOOLS] = settings.tools.encode()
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
        val SAVE_HDR = booleanPreferencesKey("save_hdr")
        val SAVE_DETAILS = booleanPreferencesKey("save_details")
        val SAVE_WATERMARK = stringPreferencesKey("save_watermark")
        val VIDEO_SIZE = stringPreferencesKey("video_size")
        val VIDEO_RATE = stringPreferencesKey("video_rate")
        val VIDEO_QUALITY = stringPreferencesKey("video_quality")
        val VIDEO_FORMAT = stringPreferencesKey("video_format")
        val VIDEO_LOCATION = booleanPreferencesKey("video_location")
        val SAVE_FORMAT = stringPreferencesKey("save_format")
        val SAVE_QUALITY = stringPreferencesKey("save_quality")
        val SAVE_SIZE = stringPreferencesKey("save_size")
        val SAVE_LOCATION = booleanPreferencesKey("save_location")
        val AUTO_AI = booleanPreferencesKey("auto_ai")
        val AUTO_AT_ONCE = booleanPreferencesKey("auto_at_once")
        val AUTO_STYLE = stringPreferencesKey("auto_style")
        val AUTO_LEARNS = booleanPreferencesKey("auto_learns")
        val AUTO_TASTE = stringPreferencesKey("auto_taste")
        val AUTO_NEW = booleanPreferencesKey("auto_new")
        val TOOLS = stringPreferencesKey("tools")
        fun sceneKey(scene: Scene) = stringPreferencesKey("scene_color_${scene.id}")
    }
}
