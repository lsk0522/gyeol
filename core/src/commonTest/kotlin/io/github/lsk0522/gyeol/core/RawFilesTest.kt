package io.github.lsk0522.gyeol.core

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RawFilesTest {
    private fun bytes(vararg values: Int) = ByteArray(RAW_START) { values.getOrElse(it) { 0 }.toByte() }
    private fun bytes(text: String) = text.encodeToByteArray().copyOf(RAW_START)

    @Test
    fun tellsRawFilesFromPictures() {
        assertTrue(couldBeRaw(bytes(0x49, 0x49, 0x2A, 0, 8)), "DNG, NEF, ARW")
        assertTrue(couldBeRaw(bytes(0x4D, 0x4D, 0, 0x2A)), "DNG, high byte first")
        assertTrue(couldBeRaw(bytes("IIRO")), "ORF")
        assertTrue(couldBeRaw(bytes(0x49, 0x49, 0x55, 0)), "RW2")
        assertTrue(couldBeRaw(bytes("\u0000\u0000\u0000\u0018ftypcrx ")), "CR3")
        assertTrue(couldBeRaw(bytes("FUJIFILMCCD-RAW ")), "RAF")
        assertFalse(couldBeRaw(bytes(0xFF, 0xD8, 0xFF, 0xE1)), "JPG")
        assertFalse(couldBeRaw(bytes(0x89, 0x50, 0x4E, 0x47)), "PNG")
        assertFalse(couldBeRaw(bytes("\u0000\u0000\u0000\u0018ftypheic")), "HEIC")
        assertFalse(couldBeRaw(bytes("RIFF....WEBPVP8 ")), "WEBP")
        assertFalse(couldBeRaw(ByteArray(0)))
    }
}
