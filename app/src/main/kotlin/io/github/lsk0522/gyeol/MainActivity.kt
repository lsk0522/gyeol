package io.github.lsk0522.gyeol

import android.app.ActivityManager
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import android.os.PowerManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.content.getSystemService
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.lsk0522.gyeol.ui.GyeolRoot
import io.github.lsk0522.gyeol.ui.GyeolTheme

class MainActivity : ComponentActivity() {
    private val app get() = application as GyeolApp

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) follow(intent)
        val store = app.settingsStore
        setContent {
            val settings by store.settings.collectAsStateWithLifecycle()
            // Nothing is drawn until the saved mode is known, so the wrong one never flashes.
            settings?.let { current ->
                val dark = current.themeMode.isDark(isSystemInDarkTheme())
                LaunchedEffect(dark) { styleSystemBars(dark) }
                LaunchedEffect(current.auto.correctsNew) { app.newPhotos.follow() }
                val arrival by app.arrival.collectAsStateWithLifecycle()
                GyeolTheme(dark) {
                    GyeolRoot(
                        current, app.library, app.thumbnails, app.autoTools, app.videoTools,
                        arrival, onArrived = { app.arrival.value = null }, store::update,
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        follow(intent)
    }

    /** The notifications lead to what is being saved. Other apps can send photos. */
    private fun follow(intent: Intent) {
        when (intent.action) {
            SHOW_SAVING -> app.batchSaver.show()
            SHOW_VIDEO_SAVING -> app.videoSaver.show()
        }
        Arrival.from(intent, packageName)?.let { app.arrival.value = it }
    }

    override fun onStart() {
        super.onStart()
        app.isOnScreen = true
    }

    override fun onResume() {
        super.onResume()
        app.library.checkAccess()
    }

    override fun onStop() {
        super.onStop()
        app.isOnScreen = false
        if (!hasLeftTheApp()) return
        updateLauncherIcon()
        app.library.markSeen()
    }

    /** False while turning the screen, picking a file in another app or with the display off. */
    private fun hasLeftTheApp(): Boolean {
        if (isChangingConfigurations || getSystemService<PowerManager>()?.isInteractive != true) return false
        val top = getSystemService<ActivityManager>()?.appTasks?.firstOrNull()?.taskInfo?.topActivity
        return top == null || top.className == MainActivity::class.java.name
    }

    private fun updateLauncherIcon() {
        val settings = app.settingsStore.settings.value ?: return
        val night = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        val dark = settings.themeMode.isDark(night == Configuration.UI_MODE_NIGHT_YES)
        LauncherIcon(this).show(settings.icon.icon, settings.icon.isDark(dark))
    }

    /** The app's own mode can differ from the system's, so the bar icons follow the app. */
    private fun styleSystemBars(dark: Boolean) {
        val style = if (dark) {
            SystemBarStyle.dark(Color.TRANSPARENT)
        } else {
            // Android 7 cannot draw dark icons, so it gets a dark strip behind the white ones.
            SystemBarStyle.light(Color.TRANSPARENT, Color.argb(0x80, 0x12, 0x14, 0x17))
        }
        enableEdgeToEdge(style, style)
    }

    companion object {
        const val SHOW_VIDEO_SAVING = "io.github.lsk0522.gyeol.SHOW_VIDEO_SAVING"
        const val SHOW_SAVING = "io.github.lsk0522.gyeol.SHOW_SAVING"
    }
}
