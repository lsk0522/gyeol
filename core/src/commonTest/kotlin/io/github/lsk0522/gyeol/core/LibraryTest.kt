package io.github.lsk0522.gyeol.core

import io.github.lsk0522.gyeol.core.LibraryAccess.ALL
import io.github.lsk0522.gyeol.core.LibraryAccess.NONE
import io.github.lsk0522.gyeol.core.LibraryAccess.SELECTED
import kotlin.test.Test
import kotlin.test.assertEquals

class LibraryTest {
    private val old = photo(1, takenAt = 100)
    private val recent = photo(2, takenAt = 200)
    private val library = Library(ALL).updated(ALL, listOf(old, recent)).copy(arrived = emptySet())

    @Test
    fun newestComesFirst() {
        assertEquals(listOf(recent, old), library.items)
        val sameMoment = Library(ALL).updated(ALL, listOf(photo(5, 100), photo(6, 100)))
        assertEquals(listOf(6L, 5L), sameMoment.items.map { it.id })
    }

    @Test
    fun aNewPhotoIsCountedUntilItIsSeen() {
        val one = library.updated(ALL, library.items + photo(3, 300))
        assertEquals(setOf(3L), one.arrived)
        val two = one.updated(ALL, one.items + photo(4, 400))
        assertEquals(setOf(3L, 4L), two.arrived)
        val seen = two.copy(arrived = emptySet())
        assertEquals(emptySet(), seen.updated(ALL, seen.items).arrived)
    }

    @Test
    fun aDeletedPhotoIsNoLongerNew() {
        val added = library.updated(ALL, library.items + photo(3, 300))
        assertEquals(emptySet(), added.updated(ALL, library.items).arrived)
    }

    @Test
    fun anEditedPhotoIsNotNew() {
        val edited = library.updated(ALL, listOf(old, recent.copy(version = 9)))
        assertEquals(emptySet(), edited.arrived)
        assertEquals(9, edited.items.first().version)
    }

    @Test
    fun changingAccessDoesNotMakePhotosNew() {
        assertEquals(emptySet(), Library(NONE).updated(ALL, listOf(old, recent)).arrived)
        val picked = Library(SELECTED).updated(SELECTED, listOf(old))
        assertEquals(emptySet(), picked.updated(SELECTED, listOf(old, recent)).arrived)
        assertEquals(emptySet(), picked.updated(ALL, listOf(old, recent)).arrived)
    }

    @Test
    fun groupsByDayInOrder() {
        val days = library.updated(ALL, listOf(photo(1, 5), photo(2, 25), photo(3, 21), photo(4, 13))).days { it / 10 }
        assertEquals(listOf(2L to listOf(2L, 3L), 1L to listOf(4L), 0L to listOf(1L)), days.map { day -> day.epochDay to day.items.map { it.id } })
    }

    private fun photo(id: Long, takenAt: Long) = MediaItem(id, MediaKind.PHOTO, takenAt)
}
