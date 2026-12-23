package io.github.lsk0522.gyeol.core.auto

/**
 * An image in the gallery.
 *
 * @property id grows with every image that is added
 * @property addedAt in seconds since 1970
 */
data class TakenPhoto(val id: Long, val path: String, val addedAt: Long, val type: String) {
    /** Whether the phone's camera took it. Screenshots and downloads are not worth correcting, nor are RAW files. */
    val isFromCamera: Boolean
        get() {
            val folder = path.substringAfter("/DCIM/", "").substringBefore('/', "")
            return (folder.equals("Camera", ignoreCase = true) || CameraFolder.matches(folder)) && type in Types
        }

    private companion object {
        /** Such as 100ANDRO or 100MEDIA. */
        val CameraFolder = Regex("""\d{3}\w*""")
        val Types = setOf("image/jpeg", "image/heic", "image/heif")
    }
}

/**
 * Which photos have been corrected already.
 *
 * The ids alone do not tell, because a photo that takes longer to be written shows up after a later one.
 *
 * @property base everything up to this id is done with
 * @property done ids after that which are done with too
 */
data class PhotoLog(val base: Long, val done: Set<Long> = emptySet()) {
    /** What is left to do, the oldest first. */
    fun fresh(photos: List<TakenPhoto>): List<TakenPhoto> =
        photos.filter { it.id > base && it.id !in done && it.isFromCamera }.sortedBy { it.id }

    fun with(id: Long) = copy(done = done + id)

    /** Forgets single ids once nothing can show up before them any more. [now] is in seconds since 1970. */
    fun shortened(photos: List<TakenPhoto>, now: Long): PhotoLog {
        val waiting = fresh(photos).minOfOrNull { it.id } ?: Long.MAX_VALUE
        val old = photos.filter { it.addedAt < now - SETTLED && it.id < waiting }.maxOfOrNull { it.id } ?: base
        val next = maxOf(base, old)
        return PhotoLog(next, done.filterTo(mutableSetOf()) { it > next })
    }

    fun encode(): String = (listOf(base) + done).joinToString(",")

    companion object {
        private const val SETTLED = 3600L

        fun decode(text: String): PhotoLog? {
            val ids = text.split(',').map { it.toLongOrNull() ?: return null }
            return PhotoLog(ids.first(), ids.drop(1).toSet())
        }
    }
}
