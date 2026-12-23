package io.github.lsk0522.gyeol.core

/** One row of the photo or video tab. */
sealed interface GalleryRow {
    data class Day(val epochDay: Long, val count: Int) : GalleryRow

    /** Shows its first item large, with the others beside it. */
    data class Feature(val items: List<MediaItem>) : GalleryRow

    /** Items of equal size. The last row of a day can be short. */
    data class Cells(val items: List<MediaItem>) : GalleryRow
}

/**
 * Lays days out in rows of [columns].
 *
 * Today starts with a large item when there are enough to fill its row: [besideFeature] more go next to it.
 */
fun List<MediaDay>.toRows(today: Long, columns: Int, besideFeature: Int): List<GalleryRow> = flatMap { day ->
    val featured = if (day.epochDay == today && day.items.size > besideFeature) besideFeature + 1 else 0
    buildList {
        add(GalleryRow.Day(day.epochDay, day.items.size))
        if (featured > 0) add(GalleryRow.Feature(day.items.take(featured)))
        day.items.drop(featured).chunked(columns).forEach { add(GalleryRow.Cells(it)) }
    }
}
