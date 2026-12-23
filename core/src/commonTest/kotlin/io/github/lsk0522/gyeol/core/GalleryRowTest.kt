package io.github.lsk0522.gyeol.core

import kotlin.test.Test
import kotlin.test.assertEquals

class GalleryRowTest {
    @Test
    fun todayStartsLarge() {
        assertEquals(listOf("day 6", "large 3", "cells 3"), layout(day = TODAY, photos = 6))
        assertEquals(listOf("day 3", "large 3"), layout(day = TODAY, photos = 3))
    }

    @Test
    fun aFewPhotosDoNotLeaveAHoleNextToALargeOne() {
        assertEquals(listOf("day 2", "cells 2"), layout(day = TODAY, photos = 2))
    }

    @Test
    fun otherDaysAreEven() {
        assertEquals(listOf("day 7", "cells 3", "cells 3", "cells 1"), layout(day = TODAY - 1, photos = 7))
    }

    @Test
    fun aVideoCanFillTheRowAlone() {
        assertEquals(listOf("day 1", "large 1"), layout(day = TODAY, photos = 1, columns = 2, besideFeature = 0))
    }

    private fun layout(day: Long, photos: Int, columns: Int = 3, besideFeature: Int = 2): List<String> {
        val items = List(photos) { MediaItem(it.toLong(), MediaKind.PHOTO, takenAt = 0) }
        return listOf(MediaDay(day, items)).toRows(TODAY, columns, besideFeature).map {
            when (it) {
                is GalleryRow.Day -> "day ${it.count}"
                is GalleryRow.Feature -> "large ${it.items.size}"
                is GalleryRow.Cells -> "cells ${it.items.size}"
            }
        }
    }

    private companion object {
        const val TODAY = 100L
    }
}
