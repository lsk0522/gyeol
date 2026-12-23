package io.github.lsk0522.gyeol.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.Destination

/** Stands in for a tab whose feature is not built yet. */
@Composable
fun PlaceholderScreen(destination: Destination) {
    val message = when (destination) {
        Destination.PHOTO -> R.string.placeholder_photo
        Destination.VIDEO -> R.string.placeholder_video
        Destination.EXPERT -> R.string.placeholder_expert
        Destination.FILTER -> R.string.placeholder_filter
        Destination.AUTO -> R.string.placeholder_auto
        Destination.RECENT -> R.string.placeholder_recent
        Destination.MENU, Destination.SETTINGS -> error("$destination has its own screen")
    }
    Screen(stringResource(destination.label)) {
        Card {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 40.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(destination.icon, size = 40.dp)
                Text(stringResource(R.string.coming_soon), size = 18.sp, weight = FontWeight.Bold)
                Text(stringResource(message), color = LocalColors.current.muted, align = TextAlign.Center)
            }
        }
    }
}
