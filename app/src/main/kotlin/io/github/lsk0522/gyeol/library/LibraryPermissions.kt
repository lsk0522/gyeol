package io.github.lsk0522.gyeol.library

import android.Manifest.permission.READ_EXTERNAL_STORAGE
import android.Manifest.permission.READ_MEDIA_IMAGES
import android.Manifest.permission.READ_MEDIA_VIDEO
import android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import io.github.lsk0522.gyeol.core.LibraryAccess

/** The gallery permissions, which Android has split up twice since version 7. */
object LibraryPermissions {
    /** Asked for together, so the user sees one dialog for photos and videos. */
    val toRequest: Array<String> = when {
        // Naming the last one lets the user pick more photos later, whenever the app asks again.
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE ->
            arrayOf(READ_MEDIA_IMAGES, READ_MEDIA_VIDEO, READ_MEDIA_VISUAL_USER_SELECTED)
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> arrayOf(READ_MEDIA_IMAGES, READ_MEDIA_VIDEO)
        else -> arrayOf(READ_EXTERNAL_STORAGE)
    }

    /** Read from the system every time: the user can change it in the phone's settings. */
    fun current(context: Context): LibraryAccess {
        val granted = toRequest.filter {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }
        return when {
            granted.isEmpty() -> LibraryAccess.NONE
            granted.containsAll(toRequest.filter { it != READ_MEDIA_VISUAL_USER_SELECTED }) -> LibraryAccess.ALL
            else -> LibraryAccess.SELECTED
        }
    }
}
