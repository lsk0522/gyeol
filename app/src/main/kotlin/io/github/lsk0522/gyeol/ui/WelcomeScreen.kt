package io.github.lsk0522.gyeol.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.AppIcon
import io.github.lsk0522.gyeol.library.LibraryStore

/** Seen once: says why the app needs the gallery before Android asks. */
@Composable
fun WelcomeScreen(library: LibraryStore, onDone: () -> Unit) {
    val request = rememberLibraryRequest(library, onAnswer = onDone)
    val colors = LocalColors.current
    Box(
        Modifier.fillMaxSize().background(colors.background).windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(Modifier.widthIn(max = 480.dp).fillMaxSize().padding(horizontal = 28.dp)) {
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 24.dp),
                verticalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                IconPicture(AppIcon.SILK, colors.isDark, 96.dp)
                Text(
                    stringResource(R.string.welcome_title),
                    Modifier.padding(bottom = 8.dp).semantics { heading() },
                    size = 30.sp, weight = FontWeight.Bold, align = TextAlign.Center,
                )
                Reason(R.drawable.ic_arrows_clockwise, R.string.welcome_live, R.string.welcome_live_detail)
                Reason(R.drawable.ic_device_mobile, R.string.welcome_private, R.string.welcome_private_detail)
                Reason(R.drawable.ic_images, R.string.welcome_original, R.string.welcome_original_detail)
            }
            MainKey(stringResource(R.string.library_connect), request.ask, Modifier.padding(top = 12.dp))
            TextKey(
                stringResource(R.string.welcome_later),
                onDone,
                Modifier.padding(top = 4.dp, bottom = 8.dp).fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun Reason(@DrawableRes icon: Int, @StringRes title: Int, @StringRes detail: Int) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, size = 36.dp, color = LocalColors.current.tint)
        Column {
            Text(stringResource(title), weight = FontWeight.SemiBold)
            Text(stringResource(detail), size = 15.sp, color = LocalColors.current.muted)
        }
    }
}
