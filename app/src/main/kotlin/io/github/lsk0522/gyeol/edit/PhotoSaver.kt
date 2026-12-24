package io.github.lsk0522.gyeol.edit

import android.Manifest.permission.ACCESS_MEDIA_LOCATION
import android.Manifest.permission.READ_EXTERNAL_STORAGE
import android.Manifest.permission.WRITE_EXTERNAL_STORAGE
import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.graphics.Bitmap
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import io.github.lsk0522.gyeol.core.edit.Adjustment
import io.github.lsk0522.gyeol.core.edit.Edits
import io.github.lsk0522.gyeol.core.edit.SaveFormat
import io.github.lsk0522.gyeol.core.edit.SaveOptions
import io.github.lsk0522.gyeol.core.edit.repairsPhoto
import io.github.lsk0522.gyeol.core.file.FileTooLargeException
import io.github.lsk0522.gyeol.core.file.PhotoFacts
import io.github.lsk0522.gyeol.library.EditablePhoto
import io.github.lsk0522.gyeol.library.openToEdit
import io.github.lsk0522.gyeol.library.sizeToEdit
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlin.coroutines.resume
import kotlin.math.ceil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Why a photo could not be saved. */
enum class SaveProblem {
    /** Damaged, deleted, or no longer allowed. */
    UNREADABLE,

    /** More pixels than this phone can hold at once. A smaller size can still work. */
    TOO_LARGE,

    /** Mostly a full phone. */
    NOT_WRITTEN,
}

/**
 * Something that is done to the finished pixels, for what cannot be kept as edits.
 *
 * @property kind goes into the name of the file
 * @property make may paint over the bitmap it gets, or hand back another one
 */
class LastChange(val kind: String, val make: suspend (Bitmap, onProgress: (Float) -> Unit) -> Bitmap)

class SaveException(val problem: SaveProblem, cause: Throwable? = null) : Exception(problem.name, cause)

/**
 * Writes edited photos as new files. The original is only ever read.
 *
 * @param makeRoom gives back memory that can be done without, for a photo that did not fit
 */
class PhotoSaver(
    private val context: Context, private val engine: PhotoEngine, private val makeRoom: () -> Unit = {},
) {
    private val resolver = context.contentResolver
    private val oneAtATime = Mutex()

    /**
     * Saves an edited copy to the Gyeol album and returns where it is.
     *
     * Before Android 10 this needs [permissionsToSave]. Canceling leaves nothing behind.
     *
     * @throws SaveException when it did not work
     */
    suspend fun save(
        uri: Uri, edits: Edits, options: SaveOptions, last: LastChange? = null, onProgress: (Float) -> Unit = {},
    ): Uri {
        // A folder of its own, because the name belongs to the photo and several may be saved in a row.
        val directory = File(context.cacheDir, "saving/${System.nanoTime()}")
        return try {
            val file = write(uri, edits, options, directory, last, onProgress)
            withContext(Dispatchers.IO) {
                val name = "${file.nameWithoutExtension}_${last?.kind ?: "Gyeol"}"
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) insert(file, name, options.format)
                else insertLegacy(file, name)
            }
        } catch (e: IOException) {
            throw SaveException(SaveProblem.NOT_WRITTEN, e)
        } finally {
            directory.deleteRecursively()
        }
    }

    /**
     * Saves a photo that was made out of others, with what the [first] of them says about when it was taken.
     *
     * @param kind goes into the name
     */
    suspend fun saveMerged(first: Uri, kind: String, directory: File, write: (File, PhotoFacts) -> Unit): Uri = withContext(Dispatchers.IO) {
        directory.mkdirs()
        val name = nameFor(first)
        val file = File(directory, "$name.${SaveFormat.DNG.extension}")
        try {
            write(file, factsFrom(detailsOf(first, withLocation = true), withLocation = true))
            currentCoroutineContext().ensureActive()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) insert(file, "${name}_$kind", SaveFormat.DNG)
            else insertLegacy(file, "${name}_$kind")
        } catch (e: IOException) {
            throw SaveException(SaveProblem.NOT_WRITTEN, e)
        } catch (e: FileTooLargeException) {
            throw SaveException(SaveProblem.TOO_LARGE, e)
        }
    }

    /** Saves a video that [write] makes out of the photo at [from]. */
    suspend fun saveVideo(from: Uri, kind: String, write: suspend (File) -> Unit): Uri {
        val directory = File(context.cacheDir, "saving/${System.nanoTime()}")
        return try {
            withContext(Dispatchers.IO) {
                directory.mkdirs()
                val file = File(directory, "video.mp4")
                write(file)
                currentCoroutineContext().ensureActive()
                val name = "${nameFor(from)}_$kind"
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) insert(file, "$name.mp4", "video/mp4", isVideo = true)
                else insertLegacy(file, name, Environment.DIRECTORY_MOVIES)
            }
        } catch (e: IOException) {
            throw SaveException(SaveProblem.NOT_WRITTEN, e)
        } finally {
            directory.deleteRecursively()
        }
    }

    /** What the photo is called, as far as that can be a name for another file. */
    private fun nameFor(uri: Uri) =
        resolver.nameOf(uri)?.substringBeforeLast('.')?.replace(Regex("[^\\w가-힣 .()-]"), "_").orEmpty().ifBlank { "photo" }

    /** Takes a copy that [save] made out of the gallery again. False when that is no longer possible. */
    suspend fun delete(copy: Uri): Boolean = withContext(Dispatchers.IO) {
        try {
            if (copy.scheme == ContentResolver.SCHEME_FILE) File(requireNotNull(copy.path)).delete()
            else resolver.delete(copy, null, null) > 0
        } catch (e: SecurityException) {
            Log.w("Gyeol", "$copy no longer belongs to this app", e)
            false
        }
    }

    /** Makes an edited copy that another app may read. It never says where the photo was taken. */
    suspend fun copyToShare(uri: Uri, edits: Edits, options: SaveOptions, onProgress: (Float) -> Unit = {}): Uri {
        val directory = File(context.cacheDir, "shared")
        // Whatever an earlier share left behind has been read by now.
        withContext(Dispatchers.IO) { directory.deleteRecursively() }
        val file = write(uri, edits, options.copy(keepLocation = false), directory, null, onProgress)
        return FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    }

    private suspend fun write(
        uri: Uri, edits: Edits, options: SaveOptions, directory: File, last: LastChange?, onProgress: (Float) -> Unit,
    ): File = oneAtATime.withLock {
        withContext(Dispatchers.IO) {
            try {
                writeNow(uri, edits, options, directory, last, onProgress)
            } catch (e: SaveException) {
                if (e.problem != SaveProblem.TOO_LARGE) throw e
                Log.w("Gyeol", "Making room for $uri", e)
                makeRoom()
                writeNow(uri, edits, options, directory, last, onProgress)
            }
        }
    }

    private suspend fun writeNow(
        uri: Uri, edits: Edits, options: SaveOptions, directory: File, last: LastChange?, onProgress: (Float) -> Unit,
    ): File {
        directory.mkdirs()
        val file = File(directory, "${nameFor(uri)}.${options.format.extension}")
        var finished = false
        try {
            if (options.format.isFine) writeFine(uri, edits, options, file, onProgress)
            else writeUsual(uri, edits, options, file, last, onProgress)
            currentCoroutineContext().ensureActive()
            onProgress(1f)
            finished = true
            return file
        } catch (e: IOException) {
            throw SaveException(SaveProblem.NOT_WRITTEN, e)
        } catch (e: OutOfMemoryError) {
            throw SaveException(SaveProblem.TOO_LARGE, e)
        } finally {
            if (!finished) file.delete()
        }
    }

    private suspend fun writeUsual(
        uri: Uri, edits: Edits, options: SaveOptions, file: File, last: LastChange?, onProgress: (Float) -> Unit,
    ) {
        val developed = if (last == null) DEVELOPED else DEVELOPED / 2
        val drawn = develop(uri, edits, options) { photo, scale ->
            engine.render(photo, edits, scale, mayChange = true) { onProgress((OPENED + (1 - OPENED) * it) * developed) }
        }
        val result = last?.make?.invoke(drawn) { onProgress(developed + (DEVELOPED - developed) * it) } ?: drawn
        if (result !== drawn) drawn.recycle()
        currentCoroutineContext().ensureActive()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && !options.keepsHdr) result.gainmap = null
        options.watermark.drawOn(result, context)
        val written = file.outputStream().use {
            if (options.format == SaveFormat.PNG) result.compress(Bitmap.CompressFormat.PNG, 100, it)
            else result.compress(Bitmap.CompressFormat.JPEG, options.quality.percent, it)
        }
        result.recycle()
        if (!written) throw IOException("The encoder refused")
        copyDetails(uri, file, options)
    }

    /** TIFF and DNG, which Android itself does not write. */
    private suspend fun writeFine(uri: Uri, edits: Edits, options: SaveOptions, file: File, onProgress: (Float) -> Unit) {
        val facts = factsFrom(if (options.keepsDetails) detailsOf(uri, options.keepLocation) else null, options.keepLocation)
        develop(uri, edits, options) { photo, scale ->
            engine.renderDeep(photo, edits, scale, mayChange = true) { onProgress((OPENED + (1 - OPENED) * it) * DEVELOPED) }
        }.use { result ->
            currentCoroutineContext().ensureActive()
            options.watermark.stamp(context, result.width, result.height)?.let { result.draw(it.picture, it.left, it.top) }
            fun tell(part: Float) = onProgress(DEVELOPED + (1 - DEVELOPED) * part)
            try {
                if (options.format == SaveFormat.DNG) result.writeDng(file, facts, ::tell) else result.writeTiff(file, facts, ::tell)
            } catch (e: FileTooLargeException) {
                throw SaveException(SaveProblem.TOO_LARGE, e)
            }
        }
    }

    private suspend fun <T> develop(
        uri: Uri, edits: Edits, options: SaveOptions, render: suspend (EditablePhoto, scale: Float) -> T,
    ): T {
        // Opening it no larger than needed saves most of the memory and time for smaller sizes.
        val full = resolver.sizeToEdit(uri) ?: throw SaveException(SaveProblem.UNREADABLE)
        val (width, height) = edits.crop.resultSize(full.width, full.height)
        val scale = options.scale(width, height, edits[Adjustment.ENLARGE] == 1)
        val edge = ceil(maxOf(full.width, full.height) * minOf(scale, 1f)).toInt()
        val photo = resolver.openToEdit(uri, edge, canChange = edits.repairsPhoto) ?: throw SaveException(SaveProblem.UNREADABLE)
        try {
            return render(photo, scale)
        } finally {
            photo.bitmap.recycle()
            photo.fine?.close()
        }
    }

    private fun detailsOf(uri: Uri, withLocation: Boolean): ExifInterface? = try {
        (if (withLocation) openWithLocation(uri) else resolver.openInputStream(uri))?.use(::ExifInterface)
    } catch (e: IOException) {
        Log.w("Gyeol", "No details to copy from $uri", e)
        null
    }

    /** Copies when, where and how the photo was taken. */
    private fun copyDetails(from: Uri, to: File, options: SaveOptions) {
        val copy = ExifInterface(to)
        if (options.keepsDetails) {
            val original = detailsOf(from, options.keepLocation) ?: return
            (Details + if (options.keepLocation) Location else emptyList()).forEach { tag ->
                original.getAttribute(tag)?.let { copy.setAttribute(tag, it) }
            }
        }
        copy.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL.toString())
        copy.setAttribute(ExifInterface.TAG_SOFTWARE, "Gyeol")
        copy.saveAttributes()
    }

    /** Since Android 10 the place is left out unless asked for. */
    private fun openWithLocation(uri: Uri): InputStream? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && uri.authority == MediaStore.AUTHORITY &&
            context.isAllowed(ACCESS_MEDIA_LOCATION)
        ) {
            try {
                return resolver.openInputStream(MediaStore.setRequireOriginal(uri))
            } catch (e: SecurityException) {
                Log.i("Gyeol", "The place is not shared for $uri", e)
            } catch (e: UnsupportedOperationException) {
                // Photos from Android's picker always leave the place out.
                Log.i("Gyeol", "The place is not available for $uri", e)
            }
        }
        return resolver.openInputStream(uri)
    }

    /** Whether the place where the photo was taken can be read from it. */
    suspend fun hasLocation(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        try {
            openWithLocation(uri)?.use { ExifInterface(it).latLong != null } ?: false
        } catch (e: IOException) {
            Log.w("Gyeol", "Could not read $uri", e)
            false
        } catch (e: SecurityException) {
            Log.w("Gyeol", "No longer allowed to read $uri", e)
            false
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private suspend fun insert(file: File, name: String, format: SaveFormat): Uri =
        insert(file, "$name.${format.extension}", format.mimeType, isVideo = false)

    @RequiresApi(Build.VERSION_CODES.Q)
    private suspend fun insert(file: File, fullName: String, mimeType: String, isVideo: Boolean): Uri {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fullName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, "${if (isVideo) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES}/$ALBUM")
            // Hidden from other apps until it is complete.
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val gallery = if (isVideo) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val uri = resolver.insert(gallery, values)
            ?: throw IOException("The gallery refused a new file")
        var finished = false
        try {
            resolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } }
                ?: throw IOException("The gallery gave nothing to write to")
            currentCoroutineContext().ensureActive()
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            finished = true
            return uri
        } finally {
            if (!finished) resolver.delete(uri, null, null)
        }
    }

    @Suppress("DEPRECATION") // The only way before Android 10.
    private suspend fun insertLegacy(file: File, name: String, folder: String = Environment.DIRECTORY_PICTURES): Uri {
        val album = File(Environment.getExternalStoragePublicDirectory(folder), ALBUM)
        if (!album.isDirectory && !album.mkdirs()) throw IOException("Could not make $album")
        val target = generateSequence(0) { it + 1 }
            .map { File(album, if (it == 0) "$name.${file.extension}" else "$name ($it).${file.extension}") }
            .first { !it.exists() }
        file.copyTo(target)
        return suspendCancellableCoroutine { result ->
            MediaScannerConnection.scanFile(context, arrayOf(target.path), null) { _, uri ->
                result.resume(uri ?: Uri.fromFile(target))
            }
        }
    }

    companion object {
        const val ALBUM = "Gyeol"
        private const val OPENED = 0.2f
        private const val DEVELOPED = 0.8f

        /** What has to be asked for before [save]. Android 8 and 9 let only those write who may also read. */
        fun permissionsToSave(context: Context): List<String> =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) emptyList()
            else listOf(READ_EXTERNAL_STORAGE, WRITE_EXTERNAL_STORAGE).filterNot(context::isAllowed)

        /** What has to be asked for before the place of a photo can be read, or null. */
        fun permissionForLocation(context: Context): String? {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
            return ACCESS_MEDIA_LOCATION.takeIf { !context.isAllowed(it) }
        }

        private val Details = listOf(
            ExifInterface.TAG_DATETIME, ExifInterface.TAG_DATETIME_ORIGINAL, ExifInterface.TAG_DATETIME_DIGITIZED,
            ExifInterface.TAG_OFFSET_TIME, ExifInterface.TAG_OFFSET_TIME_ORIGINAL, ExifInterface.TAG_OFFSET_TIME_DIGITIZED,
            ExifInterface.TAG_SUBSEC_TIME, ExifInterface.TAG_SUBSEC_TIME_ORIGINAL, ExifInterface.TAG_SUBSEC_TIME_DIGITIZED,
            ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL, ExifInterface.TAG_LENS_MAKE, ExifInterface.TAG_LENS_MODEL,
            ExifInterface.TAG_EXPOSURE_TIME, ExifInterface.TAG_F_NUMBER, ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY,
            ExifInterface.TAG_EXPOSURE_BIAS_VALUE, ExifInterface.TAG_EXPOSURE_PROGRAM, ExifInterface.TAG_METERING_MODE,
            ExifInterface.TAG_FLASH, ExifInterface.TAG_WHITE_BALANCE, ExifInterface.TAG_FOCAL_LENGTH,
            ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM, ExifInterface.TAG_ARTIST, ExifInterface.TAG_COPYRIGHT,
        )

        private val Location = listOf(
            ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LATITUDE_REF,
            ExifInterface.TAG_GPS_LONGITUDE, ExifInterface.TAG_GPS_LONGITUDE_REF,
            ExifInterface.TAG_GPS_ALTITUDE, ExifInterface.TAG_GPS_ALTITUDE_REF,
            ExifInterface.TAG_GPS_TIMESTAMP, ExifInterface.TAG_GPS_DATESTAMP,
            ExifInterface.TAG_GPS_IMG_DIRECTION, ExifInterface.TAG_GPS_IMG_DIRECTION_REF,
        )
    }
}

internal fun Context.isAllowed(permission: String) =
    ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

/** The file name of a photo or video, or null when it cannot be read any more. */
fun ContentResolver.nameOf(uri: Uri): String? = columnOf(uri, OpenableColumns.DISPLAY_NAME) { getString(it) }

/** How many bytes the file has, or null when nobody knows. */
fun ContentResolver.sizeOf(uri: Uri): Long? = columnOf(uri, OpenableColumns.SIZE) { getLong(it) }

private fun <T> ContentResolver.columnOf(uri: Uri, column: String, read: Cursor.(Int) -> T): T? = try {
    query(uri, arrayOf(column), null, null, null)?.use { if (it.moveToFirst() && !it.isNull(0)) it.read(0) else null }
} catch (e: SecurityException) {
    Log.w("Gyeol", "No longer allowed to read about $uri", e)
    null
}
