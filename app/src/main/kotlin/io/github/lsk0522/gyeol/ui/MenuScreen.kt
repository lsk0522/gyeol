package io.github.lsk0522.gyeol.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.Destination

/** One feature in the menu. Without a [destination] it is listed but not built yet. */
private class Feature(@StringRes val label: Int, @DrawableRes val icon: Int, val destination: Destination? = null)

private fun Destination.asFeature() = Feature(label, icon, this)

private val Sections = listOf(
    R.string.menu_shortcuts to listOf(
        Destination.PHOTO, Destination.VIDEO, Destination.EXPERT, Destination.SETTINGS,
        Destination.FILTER, Destination.RECENT,
    ).map { it.asFeature() },
    R.string.menu_photo_tools to listOf(
        Destination.AUTO.asFeature(),
        Feature(R.string.tool_crop, R.drawable.ic_crop),
        Feature(R.string.tool_erase, R.drawable.ic_eraser),
        Feature(R.string.tool_portrait, R.drawable.ic_user_focus),
        Feature(R.string.tool_blur, R.drawable.ic_aperture),
        Feature(R.string.tool_batch, R.drawable.ic_images),
    ),
    R.string.menu_video_tools to listOf(
        Feature(R.string.tool_trim, R.drawable.ic_scissors),
        Feature(R.string.tool_speed, R.drawable.ic_speedometer),
        Feature(R.string.tool_stabilize, R.drawable.ic_vibrate),
    ),
)

@Composable
fun MenuScreen(onOpen: (Destination) -> Unit) {
    val search = rememberTextFieldState()
    val query = search.text.trim()
    Screen(stringResource(R.string.tab_menu)) {
        SearchField(search)
        val found = Sections.map { (title, features) ->
            title to features.filter { stringResource(it.label).contains(query, ignoreCase = true) }
        }.filter { (_, features) -> features.isNotEmpty() }

        found.forEach { (title, features) ->
            val unfinished = features.any { it.destination == null }
            SectionTitle(stringResource(title), if (unfinished) stringResource(R.string.coming_soon) else null)
            FeatureGrid(features, onOpen)
        }
        if (found.isEmpty()) {
            Text(
                stringResource(R.string.menu_no_results),
                Modifier.fillMaxWidth().padding(top = 40.dp),
                color = LocalColors.current.muted,
                align = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun SearchField(state: TextFieldState) {
    val colors = LocalColors.current
    val hint = stringResource(R.string.menu_search)
    BasicTextField(
        state,
        Modifier.fillMaxWidth().semantics { contentDescription = hint },
        textStyle = TextStyle(colors.ink, 16.sp, FontWeight.Medium, fontFamily = Pretendard),
        lineLimits = TextFieldLineLimits.SingleLine,
        cursorBrush = SolidColor(colors.ink),
        decorator = { field ->
            Row(
                Modifier.raised(colors.surfaceTone).heightIn(min = 50.dp).padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(R.drawable.ic_magnifying_glass, color = colors.muted)
                Box(Modifier.weight(1f)) {
                    if (state.text.isEmpty()) Text(hint, color = colors.muted, maxLines = 1)
                    field()
                }
            }
        },
    )
}

@Composable
private fun FeatureGrid(features: List<Feature>, onOpen: (Destination) -> Unit) {
    val columns = if (hasLargeText()) 3 else 4
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        features.chunked(columns).forEach { row ->
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                row.forEach { feature ->
                    Key(
                        onClick = { feature.destination?.let(onOpen) },
                        modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 72.dp),
                        enabled = feature.destination != null,
                    ) {
                        Column(
                            Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(feature.icon)
                            Text(
                                stringResource(feature.label),
                                size = 13.sp,
                                weight = FontWeight.Bold,
                                align = TextAlign.Center,
                                maxLines = 2,
                            )
                        }
                    }
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}
