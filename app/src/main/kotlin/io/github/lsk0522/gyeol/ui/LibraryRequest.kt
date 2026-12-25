package io.github.lsk0522.gyeol.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.util.Log
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.app.ActivityCompat
import io.github.lsk0522.gyeol.core.LibraryAccess
import io.github.lsk0522.gyeol.library.LibraryPermissions
import io.github.lsk0522.gyeol.library.LibraryStore

/** @property blocked true once Android stopped showing its question, which leaves only the phone's settings */
class LibraryRequest(val blocked: Boolean, val ask: () -> Unit)

/**
 * Shows Android's question about the gallery. [onAnswer] comes after any answer, also a no.
 *
 * @param more permissions to ask for right after it
 */
@Composable
fun rememberLibraryRequest(
    library: LibraryStore, more: List<String> = emptyList(), onAnswer: () -> Unit = {},
): LibraryRequest {
    val activity = LocalActivity.current
    var blocked by rememberSaveable { mutableStateOf(false) }
    // Android only tells apart "no" and "never ask again" by whether an explanation is due, before and after.
    var explainedBefore by rememberSaveable { mutableStateOf(false) }
    fun explanationIsDue() = activity != null &&
        ActivityCompat.shouldShowRequestPermissionRationale(activity, LibraryPermissions.toRequest.first())

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        library.refresh()
        blocked = activity != null && LibraryPermissions.current(activity) == LibraryAccess.NONE &&
            !explainedBefore && !explanationIsDue()
        onAnswer()
    }
    return LibraryRequest(blocked) {
        explainedBefore = explanationIsDue()
        launcher.launch(LibraryPermissions.toRequest + more)
    }
}

/** Opens this app's page in the phone's settings, where its permissions are. */
fun Context.openAppSettings() {
    try {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
    } catch (e: ActivityNotFoundException) {
        Log.w("Gyeol", "This phone has no settings page for apps", e)
    }
}
