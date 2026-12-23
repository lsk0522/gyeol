package io.github.lsk0522.gyeol.ui

import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import io.github.lsk0522.gyeol.edit.PhotoSaver

/**
 * @property isDenied whether the user said no to something that saving cannot do without
 * @property start asks for what is missing, and then saves
 */
class SaveRequest(val isDenied: Boolean, val start: () -> Unit)

/**
 * @param keepsLocation whether the photos can have a place that should be kept, which Android asks about
 * @param notifies whether saving goes on in the background and shows a notification
 */
@Composable
fun rememberSaveRequest(keepsLocation: Boolean, notifies: Boolean = false, save: () -> Unit): SaveRequest {
    val context = LocalContext.current
    var isDenied by rememberSaveable { mutableStateOf(false) }
    // Only saving to the gallery itself has to be allowed. A photo without its place is still worth saving.
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        isDenied = PhotoSaver.permissionToSave(context) != null
        if (!isDenied) save()
    }
    return SaveRequest(isDenied) {
        val missing = listOfNotNull(
            PhotoSaver.permissionToSave(context),
            PhotoSaver.permissionForLocation(context).takeIf { keepsLocation },
            NOTIFICATIONS.takeIf {
                notifies && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
            },
        )
        if (missing.isEmpty()) save() else launcher.launch(missing.toTypedArray())
    }
}

private const val NOTIFICATIONS = "android.permission.POST_NOTIFICATIONS"
