package io.github.lsk0522.gyeol.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.AppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val PROJECT = "https://github.com/lsk0522/gyeol"

/** Which version this is, where newer ones are, and what it is made with. */
@Composable
internal fun AboutScreen(
    settings: AppSettings, onBack: () -> Unit, onIntroduction: () -> Unit, onOpen: (SettingsPage) -> Unit,
) {
    val context = LocalContext.current
    val colors = LocalColors.current
    var hasNoBrowser by remember { mutableStateOf(false) }
    val open = { page: String -> hasNoBrowser = !context.openPage("$PROJECT/$page") }
    Screen(stringResource(R.string.settings_about), onBack) {
        Column(
            Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            IconPicture(settings.icon.icon, settings.icon.isDark(colors.isDark), 84.dp)
            Text(
                stringResource(R.string.app_name), Modifier.padding(top = 10.dp),
                size = 22.sp, weight = FontWeight.Bold,
            )
            Text(stringResource(R.string.about_version, remember(context) { context.version }), color = colors.muted)
        }
        Group(Modifier.padding(bottom = 22.dp)) {
            LinkRow(stringResource(R.string.about_introduction), R.drawable.ic_sparkle, onClick = onIntroduction)
        }
        Group {
            LinkRow(stringResource(R.string.about_update), R.drawable.ic_arrows_clockwise) { open("releases") }
            Divider()
            LinkRow(stringResource(R.string.about_report), R.drawable.ic_clipboard_text) { open("issues") }
        }
        GroupNote(stringResource(if (hasNoBrowser) R.string.about_no_browser else R.string.about_browser))
        Group(Modifier.padding(top = 22.dp)) {
            LinkRow(stringResource(R.string.about_licenses), R.drawable.ic_list) { onOpen(SettingsPage.LICENSES) }
        }
        GroupTitle(stringResource(R.string.welcome_private))
        Group {
            Text(
                stringResource(R.string.about_private), Modifier.padding(horizontal = RowSpace, vertical = 14.dp),
                size = 15.5.sp,
            )
        }
    }
}

/** What others made that is part of this app. Touching one shows its licence. */
@Composable
internal fun LicensesScreen(onBack: () -> Unit) {
    var read by remember { mutableStateOf<License?>(null) }
    val shown = read
    if (shown != null) {
        LicenseScreen(shown) { read = null }
        return
    }
    Screen(stringResource(R.string.about_licenses), onBack, R.string.settings_about) {
        License.entries.forEachIndexed { index, license ->
            GroupTitle(license.title, first = index == 0)
            Group {
                Credits.filter { it.license == license }.forEach { credit ->
                    Column(Modifier.fillMaxWidth().padding(horizontal = RowSpace, vertical = 10.dp)) {
                        Text(credit.name)
                        Text(credit.by, size = 14.sp, color = LocalColors.current.muted)
                    }
                    Divider(start = RowSpace)
                }
                LinkRow(stringResource(R.string.about_read_license)) { read = license }
            }
        }
    }
}

@Composable
private fun LicenseScreen(license: License, onBack: () -> Unit) {
    val context = LocalContext.current
    androidx.activity.compose.BackHandler(onBack = onBack)
    val text by produceState("", license) {
        value = withContext(Dispatchers.IO) { context.assets.open(license.file).bufferedReader().use { it.readText() } }
    }
    Screen(license.title, onBack, R.string.back, Backdrop.PHOTO) {
        // Its paragraphs fit any width once the line breaks inside them are gone.
        SelectionContainer { Text(remember(text) { text.withoutLineBreaks() }, size = 13.5.sp) }
    }
}

private fun String.withoutLineBreaks() = trim().replace(Regex("(?<=\\S)\\r?\\n[ \\t]*(?=[^\\s\\-(])"), " ")

private val Context.version: String
    get() = packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()

/** False when nothing on the phone can show it. */
private fun Context.openPage(address: String) = try {
    startActivity(Intent(Intent.ACTION_VIEW, address.toUri()))
    true
} catch (_: ActivityNotFoundException) {
    false
}
