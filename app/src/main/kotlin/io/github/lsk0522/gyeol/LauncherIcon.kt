package io.github.lsk0522.gyeol

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import io.github.lsk0522.gyeol.core.AppIcon

/**
 * The icon on the home screen.
 *
 * Android has no way to swap an app's icon, so the manifest lists one launcher entry per picture
 * and exactly one of them is enabled.
 */
class LauncherIcon(context: Context) {
    private val app = context.applicationContext
    private val packages = app.packageManager

    private data class Entry(val icon: AppIcon, val dark: Boolean) {
        val name = "io.github.lsk0522.gyeol.icon." +
            icon.name.lowercase().replaceFirstChar(Char::uppercase) + if (dark) "Dark" else "Light"
    }

    private val entries = AppIcon.entries.flatMap { listOf(Entry(it, dark = true), Entry(it, dark = false)) }

    /**
     * Shows [icon] on the home screen, and does nothing when it is there already.
     *
     * Android may close the app's window when the entry it was opened from goes away, so call this
     * only when the user has left.
     */
    fun show(icon: AppIcon, dark: Boolean) {
        val (wanted, others) = entries.partition { it == Entry(icon, dark) }
        // The new entry comes first, so there is never a moment without any.
        wanted.filterNot(::isEnabled).forEach { set(it, PackageManager.COMPONENT_ENABLED_STATE_ENABLED) }
        others.filter(::isEnabled).forEach { set(it, PackageManager.COMPONENT_ENABLED_STATE_DISABLED) }
    }

    private fun component(entry: Entry) = ComponentName(app.packageName, entry.name)

    private fun isEnabled(entry: Entry): Boolean = when (packages.getComponentEnabledSetting(component(entry))) {
        PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
        PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> entry == InManifest
        else -> false
    }

    private fun set(entry: Entry, state: Int) =
        packages.setComponentEnabledSetting(component(entry), state, PackageManager.DONT_KILL_APP)

    private companion object {
        /** The one entry the manifest starts with. */
        val InManifest = Entry(AppIcon.SILK, dark = true)
    }
}
