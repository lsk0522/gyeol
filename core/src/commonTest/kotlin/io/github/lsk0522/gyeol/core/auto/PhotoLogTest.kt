package io.github.lsk0522.gyeol.core.auto

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PhotoLogTest {
    private fun photo(id: Long, path: String = "/storage/emulated/0/DCIM/Camera/$id.jpg", at: Long = 0, type: String = "image/jpeg") =
        TakenPhoto(id, path, at, type)

    @Test
    fun onlyTheCamerasPhotosCount() {
        val expected = mapOf(
            photo(1) to true,
            photo(1, "/storage/emulated/0/DCIM/100ANDRO/a.jpg") to true,
            photo(1, "/storage/emulated/0/DCIM/Camera/a.heic", type = "image/heic") to true,
            photo(1, "/storage/emulated/0/DCIM/Camera/a.dng", type = "image/x-adobe-dng") to false,
            photo(1, "/storage/emulated/0/DCIM/Screenshots/a.jpg") to false,
            photo(1, "/storage/emulated/0/Pictures/Gyeol/a_Gyeol.jpg") to false,
            photo(1, "/storage/emulated/0/Download/a.jpg") to false,
            photo(1, "") to false,
        )
        assertEquals(expected, expected.mapValues { it.key.isFromCamera })
    }

    @Test
    fun aPhotoThatShowsUpLateIsNotForgotten() {
        val log = PhotoLog(10).with(12).shortened(listOf(photo(12, at = 100)), now = 105)
        assertEquals(listOf(11L), log.fresh(listOf(photo(11), photo(12))).map { it.id })
    }

    @Test
    fun oldIdsAreForgottenButNothingThatWaits() {
        val photos = listOf(photo(11, at = 0), photo(12, at = 0), photo(13, at = 0), photo(14, at = 9_000))
        val log = PhotoLog(10).with(11).with(13).with(14).shortened(photos, now = 9_005)
        assertEquals(PhotoLog(11, setOf(13, 14)), log)
        assertEquals(PhotoLog(13, setOf(14)), log.with(12).shortened(photos, now = 9_005))
    }

    @Test
    fun isReadBack() {
        val log = PhotoLog(5, setOf(7, 9))
        assertEquals(log, PhotoLog.decode(log.encode()))
        assertEquals(PhotoLog(5), PhotoLog.decode(PhotoLog(5).encode()))
        assertNull(PhotoLog.decode("broken"))
    }
}
