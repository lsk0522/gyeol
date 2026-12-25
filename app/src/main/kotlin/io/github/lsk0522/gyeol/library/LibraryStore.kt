package io.github.lsk0522.gyeol.library

import android.content.ContentResolver
import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.provider.MediaStore
import android.util.Log
import io.github.lsk0522.gyeol.core.Library
import io.github.lsk0522.gyeol.core.LibraryAccess
import io.github.lsk0522.gyeol.core.MediaItem
import io.github.lsk0522.gyeol.core.MediaKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The device's gallery, kept up to date while a screen is showing it.
 *
 * Nothing is copied or saved: Android can take access away at any time, so the gallery is always read again.
 *
 * @param live whether changes show up right away; when false, the gallery is read again only when a screen opens
 */
class LibraryStore(
    private val context: Context,
    private val scope: CoroutineScope,
    private val live: Flow<Boolean> = flowOf(true),
) {
    private val access = MutableStateFlow(LibraryPermissions.current(context))

    /** What the user allows at the moment. */
    val allowed: StateFlow<LibraryAccess> = access.asStateFlow()

    private val rereads = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private val libraries = MediaKind.entries.associateWith { kind ->
        MutableStateFlow<Library?>(null).also { followWhileShown(kind, it) }
    }

    /** Null only until the gallery has been read once. */
    fun library(kind: MediaKind): StateFlow<Library?> = libraries.getValue(kind).asStateFlow()

    /** Call on returning to the app, because access can be changed in the phone's settings. */
    fun checkAccess() {
        access.value = LibraryPermissions.current(context)
    }

    /** Call after asking for access. Picking more photos leaves access as it was, so this always reads again. */
    fun refresh() {
        checkAccess()
        rereads.tryEmit(Unit)
    }

    /** Call when the user leaves the app, so the next count of new items starts from there. */
    fun markSeen() {
        libraries.values.forEach { library -> library.update { it?.copy(arrived = emptySet()) } }
    }

    private fun followWhileShown(kind: MediaKind, library: MutableStateFlow<Library?>) {
        scope.launch {
            library.subscriptionCount.map { it > 0 }.distinctUntilChanged().collectLatest { shown ->
                if (shown) access.collectLatest { follow(kind, it, library) }
            }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun follow(kind: MediaKind, access: LibraryAccess, library: MutableStateFlow<Library?>) {
        if (access == LibraryAccess.NONE) {
            library.value = Library(access)
            return
        }
        // One new photo can send several signals; those that come during a read are answered by one more.
        val signals = live.distinctUntilChanged().flatMapLatest { if (it) changes(kind.collection) else flowOf(Unit) }
        merge(signals, rereads).conflate().collect {
            val items = read(kind) ?: return@collect
            library.update { (it ?: Library(LibraryAccess.NONE)).updated(access, items) }
        }
    }

    /** Signals once at the start, then each time the gallery changes. */
    private fun changes(collection: Uri) = callbackFlow {
        val observer = object : ContentObserver(null) {
            override fun onChange(selfChange: Boolean) {
                trySend(Unit)
            }
        }
        context.contentResolver.registerContentObserver(collection, true, observer)
        // Sent after registering, so nothing added in between is missed.
        trySend(Unit)
        awaitClose { context.contentResolver.unregisterContentObserver(observer) }
    }.conflate()

    /** Null when the gallery could not be read, in which case what is on screen stays. */
    private suspend fun read(kind: MediaKind): List<MediaItem>? = withContext(Dispatchers.IO) {
        try {
            context.contentResolver.readMedia(kind)
        } catch (e: SecurityException) {
            Log.w("Gyeol", "Access to the gallery was taken away", e)
            checkAccess()
            null
        }
    }
}

val MediaKind.collection: Uri
    get() = when (this) {
        MediaKind.PHOTO -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        MediaKind.VIDEO -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
    }

private fun ContentResolver.readMedia(kind: MediaKind): List<MediaItem>? {
    val columns = listOfNotNull(
        MediaStore.MediaColumns._ID,
        DATE_TAKEN,
        MediaStore.MediaColumns.DATE_MODIFIED,
        DURATION.takeIf { kind == MediaKind.VIDEO },
    )
    return query(kind.collection, columns.toTypedArray(), null, null, null)?.use { cursor ->
        buildList(cursor.count) {
            while (cursor.moveToNext()) {
                val modified = cursor.getLong(2)
                add(
                    MediaItem(
                        id = cursor.getLong(0),
                        kind = kind,
                        // Screenshots and downloads often carry no date of their own.
                        takenAt = cursor.getLong(1).takeIf { it > 0 } ?: (modified * 1000),
                        version = modified,
                        durationMillis = if (kind == MediaKind.VIDEO) cursor.getLong(3) else 0,
                    ),
                )
            }
        }
    }
}

// Android 7 has these columns too, but the shared constants for them only came with Android 10.
private const val DATE_TAKEN = "datetaken"
private const val DURATION = "duration"
