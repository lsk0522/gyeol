package io.github.lsk0522.gyeol.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.auto.BatchSession
import io.github.lsk0522.gyeol.core.auto.AutoSettings
import io.github.lsk0522.gyeol.core.auto.Style
import io.github.lsk0522.gyeol.core.auto.Taste

/**
 * Where automatic correction starts from the menu.
 *
 * @param onBack null when this is a tab of its own
 */
@Composable
internal fun AutoStartScreen(
    onBack: (() -> Unit)?, onOne: (Corrected) -> Unit, onMany: (Batch) -> Unit, onVideo: (Corrected) -> Unit,
    onSettings: () -> Unit,
) {
    val one = rememberLauncherForActivityResult(PickVisualMedia()) { uri -> if (uri != null) onOne(Corrected(uri)) }
    val many = rememberLauncherForActivityResult(PickMultipleVisualMedia(MOST_PICKED)) { uris ->
        when (uris.size) {
            0 -> Unit
            1 -> onOne(Corrected(uris.single()))
            // Older phones let any number be picked.
            else -> onMany(Batch(uris.take(BatchSession.MOST), hasPlaces = false))
        }
    }
    val video = rememberLauncherForActivityResult(PickVisualMedia()) { uri -> if (uri != null) onVideo(Corrected(uri)) }
    val photos = PickVisualMediaRequest(PickVisualMedia.ImageOnly)
    Screen(stringResource(R.string.tab_auto), onBack, R.string.tab_menu, hasLargeTitle = true) {
        Group {
            FeatureRow(
                R.drawable.ic_image, stringResource(R.string.auto_start_one), stringResource(R.string.auto_start_one_detail),
            ) { one.launch(photos) }
            Divider(start = 78.dp)
            FeatureRow(
                R.drawable.ic_images, stringResource(R.string.auto_start_many), stringResource(R.string.auto_start_many_detail),
            ) { many.launch(photos) }
            Divider(start = 78.dp)
            FeatureRow(
                R.drawable.ic_film_strip, stringResource(R.string.video_auto_pick), stringResource(R.string.video_auto_pick_detail),
            ) { video.launch(PickVisualMediaRequest(PickVisualMedia.VideoOnly)) }
        }
        Group(Modifier.padding(top = 20.dp)) { LinkRow(stringResource(R.string.auto_settings), onClick = onSettings) }
    }
}

/** Android's picker allows no more than this on some phones. */
internal const val MOST_PICKED = 100

/** The page for automatic correction in the settings. */
@Composable
internal fun AutoSettingsScreen(settings: AutoSettings, onBack: () -> Unit, update: ((AutoSettings) -> AutoSettings) -> Unit) {
    Screen(stringResource(R.string.tab_auto), onBack) {
        Group(Modifier.padding(top = 8.dp)) {
            SwitchRow(stringResource(R.string.auto_ai), settings.usesAi) { on -> update { it.copy(usesAi = on) } }
        }
        GroupNote(stringResource(R.string.auto_ai_detail))
        Group(Modifier.padding(top = 22.dp)) {
            SwitchRow(stringResource(R.string.auto_at_once), settings.appliesAtOnce) { on ->
                update { it.copy(appliesAtOnce = on) }
            }
        }
        GroupNote(stringResource(R.string.auto_at_once_detail))
        if (settings.appliesAtOnce) {
            GroupTitle(stringResource(R.string.auto_at_once_style))
            Group {
                Column(Modifier.selectableGroup()) {
                    (listOf(null) + Style.entries).forEachIndexed { index, style ->
                        if (index > 0) Divider(start = RowSpace)
                        ChoiceRow(
                            stringResource(style?.label ?: R.string.auto_style_taste), on = style == settings.style,
                        ) { update { it.copy(style = style) } }
                    }
                }
            }
        }
        Group(Modifier.padding(top = 22.dp)) {
            // Android asks for what is missing before the first photo comes.
            val request = rememberSaveRequest(keepsLocation = true, notifies = true) {
                update { it.copy(correctsNew = true) }
            }
            SwitchRow(stringResource(R.string.auto_new), settings.correctsNew) { on ->
                if (on) request.start() else update { it.copy(correctsNew = false) }
            }
        }
        GroupNote(stringResource(R.string.auto_new_detail))
        Spacer(Modifier.fillMaxWidth().height(22.dp))
        Group {
            SwitchRow(stringResource(R.string.auto_learn), settings.learns) { on -> update { it.copy(learns = on) } }
            Divider(start = RowSpace)
            val count = settings.taste.count
            val touch = rememberTouch()
            val colors = LocalColors.current
            ListRow(
                stringResource(R.string.auto_forget),
                Modifier.touchable(touch, enabled = count > 0) { update { it.copy(taste = Taste()) } }.pressedRow(touch),
                enabled = count > 0, color = colors.tint,
            ) { Text(pluralStringResource(R.plurals.auto_count, count, count), color = colors.muted) }
        }
        GroupNote(stringResource(R.string.auto_learn_detail))
    }
}

/** One of several rows, of which one is on. */
@Composable
private fun ChoiceRow(title: String, on: Boolean, onSelect: () -> Unit) {
    val touch = rememberTouch()
    ListRow(
        title,
        Modifier.selectable(on, touch.interaction, null, role = Role.RadioButton, onClick = onSelect).pressedRow(touch),
    ) { if (on) Icon(R.drawable.ic_check, size = 23.dp, color = LocalColors.current.tint) }
}
