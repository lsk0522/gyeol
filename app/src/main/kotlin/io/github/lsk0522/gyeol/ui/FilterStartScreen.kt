package io.github.lsk0522.gyeol.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.lsk0522.gyeol.R

/** Picks a photo to lay a filter over. */
@Composable
internal fun FilterStartScreen(onBack: (() -> Unit)?, onEdit: (Edited) -> Unit) {
    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null) onEdit(Edited(uri, tool = ToolStart(Panel.FILTERS)))
    }
    Screen(stringResource(R.string.tab_filter), onBack, R.string.tab_menu, hasLargeTitle = true) {
        Group {
            FeatureRow(
                R.drawable.ic_image, stringResource(R.string.expert_pick), stringResource(R.string.filter_start_detail),
            ) { picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }
        }
    }
}
