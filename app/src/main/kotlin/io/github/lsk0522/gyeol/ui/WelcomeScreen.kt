package io.github.lsk0522.gyeol.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.library.LibraryStore

private const val PICTURE_SHARE = 0.43f

/** Seen once: says why the app needs the gallery before Android asks. */
@Composable
fun WelcomeScreen(library: LibraryStore, onDone: () -> Unit) {
    val request = rememberLibraryRequest(library, onAnswer = onDone)
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val pictureHeight = maxHeight * PICTURE_SHARE
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Image(
                    painterResource(if (LocalColors.current.isDark) R.drawable.silk_dark else R.drawable.silk_light),
                    contentDescription = null,
                    Modifier.fillMaxWidth().height(pictureHeight),
                    contentScale = ContentScale.Crop,
                )
                Column(Modifier.sides().padding(top = 22.dp, bottom = 8.dp)) {
                    Text(
                        stringResource(R.string.welcome_title),
                        Modifier.padding(bottom = 10.dp).semantics { heading() },
                        size = 28.sp, weight = FontWeight.ExtraBold,
                    )
                    ListRow(
                        R.drawable.ic_arrows_clockwise,
                        stringResource(R.string.welcome_live),
                        detail = stringResource(R.string.welcome_live_detail),
                    )
                    Divider()
                    ListRow(
                        R.drawable.ic_device_mobile,
                        stringResource(R.string.welcome_private),
                        detail = stringResource(R.string.welcome_private_detail),
                    )
                    Divider()
                    ListRow(
                        R.drawable.ic_images,
                        stringResource(R.string.welcome_original),
                        detail = stringResource(R.string.welcome_original_detail),
                    )
                }
            }
            Column(
                Modifier
                    .sides()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
                    .padding(top = 8.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                MainKey(stringResource(R.string.library_connect), request.ask)
                BareKey(onDone, Modifier.fillMaxWidth()) {
                    Text(
                        stringResource(R.string.welcome_later),
                        weight = FontWeight.Bold, color = LocalColors.current.muted,
                    )
                }
            }
        }
    }
}

@Composable
private fun Modifier.sides(): Modifier = this
    .widthIn(max = 600.dp)
    .fillMaxWidth()
    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
    .padding(horizontal = SideSpace)
