package io.github.lsk0522.gyeol.library

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlin.coroutines.resume
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine

/** The album that saved videos go to. */
class Album(private val context: Context) {
    /**
     * Puts a copy of [file] into the gallery and returns where it is. Canceling leaves nothing behind.
     *
     * @throws IOException when the phone is full, or refuses for another reason
     */
    suspend fun addVideo(file: File, name: String): Uri =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) insert(file, name) else insertLegacy(file, name)

    @RequiresApi(Build.VERSION_CODES.Q)
    private suspend fun insert(file: File, name: String): Uri {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "$name.${file.extension}")
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/$NAME")
            // Hidden from other apps until it is complete.
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("The gallery refused a new video")
        var isFinished = false
        try {
            resolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyAllTo(out) } }
                ?: throw IOException("The gallery gave nothing to write to")
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            isFinished = true
            return uri
        } finally {
            if (!isFinished) resolver.delete(uri, null, null)
        }
    }

    @Suppress("DEPRECATION") // The only way before Android 10.
    private suspend fun insertLegacy(file: File, name: String): Uri {
        val album = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), NAME)
        if (!album.isDirectory && !album.mkdirs()) throw IOException("Could not make $album")
        val target = generateSequence(0) { it + 1 }
            .map { File(album, if (it == 0) "$name.${file.extension}" else "$name ($it).${file.extension}") }
            .first { !it.exists() }
        var isFinished = false
        try {
            file.inputStream().use { from -> target.outputStream().use { from.copyAllTo(it) } }
            isFinished = true
        } finally {
            if (!isFinished) target.delete()
        }
        return suspendCancellableCoroutine { result ->
            MediaScannerConnection.scanFile(context, arrayOf(target.path), null) { _, uri ->
                result.resume(uri ?: Uri.fromFile(target))
            }
        }
    }

    /** Videos are large enough to change one's mind on the way. */
    private suspend fun InputStream.copyAllTo(out: OutputStream) {
        val buffer = ByteArray(1 shl 18)
        while (true) {
            currentCoroutineContext().ensureActive()
            val count = read(buffer)
            if (count < 0) return
            out.write(buffer, 0, count)
        }
    }

    private companion object {
        const val NAME = "Gyeol"
    }
}
