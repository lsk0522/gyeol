package io.github.lsk0522.gyeol.core

enum class MediaKind { PHOTO, VIDEO }

/** How much of the device's gallery the user lets the app see. */
enum class LibraryAccess {
    /** Everything, including what is added later. */
    ALL,

    /** Only the items the user picked one by one (Android 14 and later). */
    SELECTED,
    NONE,
}

/**
 * A photo or video in the device's gallery.
 *
 * @property takenAt when it was taken, in milliseconds since 1970
 * @property version changes when the file is edited, so an old thumbnail is not reused
 */
data class MediaItem(
    val id: Long,
    val kind: MediaKind,
    val takenAt: Long,
    val version: Long = 0,
    val durationMillis: Long = 0,
)

/** The items taken on one day, newest first. */
data class MediaDay(val epochDay: Long, val items: List<MediaItem>)

/**
 * One kind of media in the gallery, newest first.
 *
 * @property arrived ids that appeared by themselves since the user last looked
 */
data class Library(
    val access: LibraryAccess,
    val items: List<MediaItem> = emptyList(),
    val arrived: Set<Long> = emptySet(),
) {
    /** The library after the gallery was read again. */
    fun updated(access: LibraryAccess, items: List<MediaItem>): Library {
        val sorted = items.sortedWith(NewestFirst)
        // Picking more photos or allowing all of them also adds items, but those are not new photos.
        if (access != LibraryAccess.ALL || this.access != LibraryAccess.ALL) return Library(access, sorted)
        val known = this.items.mapTo(HashSet()) { it.id }
        return Library(
            access,
            sorted,
            sorted.mapNotNullTo(LinkedHashSet()) { item -> item.id.takeIf { it !in known || it in arrived } },
        )
    }

    /** Groups the items by day. [dayOf] turns a time into the number of local days since 1970. */
    fun days(dayOf: (Long) -> Long): List<MediaDay> =
        items.groupBy { dayOf(it.takenAt) }.map { (day, items) -> MediaDay(day, items) }

    private companion object {
        val NewestFirst = compareByDescending<MediaItem> { it.takenAt }.thenByDescending { it.id }
    }
}
