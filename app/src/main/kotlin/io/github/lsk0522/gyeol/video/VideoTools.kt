package io.github.lsk0522.gyeol.video

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.util.Log

/**
 * The parts of the app that work with videos.
 *
 * @property hasPlace whether the place where a video was taken can be read from it
 */
class VideoTools(
    val files: VideoFiles,
    val strips: Filmstrips,
    val drafts: VideoDrafts,
    val saver: VideoSaver,
    val hasPlace: suspend (String) -> Boolean,
)

/** Picked files stay readable after a restart only when that is asked for. */
internal fun ContentResolver.keepReadable(uri: Uri) = try {
    takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
} catch (e: SecurityException) {
    Log.d("Gyeol", "$uri needs no lasting permission, or does not offer it: ${e.message}")
}
