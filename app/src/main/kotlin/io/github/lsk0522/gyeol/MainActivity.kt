package io.github.lsk0522.gyeol

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.lsk0522.gyeol.ui.GyeolRoot
import io.github.lsk0522.gyeol.ui.GyeolTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val store = (application as GyeolApp).settingsStore
        setContent {
            val settings by store.settings.collectAsStateWithLifecycle()
            // Nothing is drawn until the saved mode is known, so the wrong one never flashes.
            settings?.let { current ->
                val dark = current.themeMode.isDark(isSystemInDarkTheme())
                LaunchedEffect(dark) { styleSystemBars(dark) }
                GyeolTheme(dark) { GyeolRoot(current, store::update) }
            }
        }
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
}
