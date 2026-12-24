package io.github.lsk0522.gyeol.core.edit

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BracketsTest {
    @Test
    fun readsTheLight() {
        val one = Brackets.light(1 / 100f, 2f, 100f)!!
        assertEquals(1f, Brackets.light(1 / 50f, 2f, 100f)!! - one, 1e-4f)
        assertEquals(-2f, Brackets.light(1 / 100f, 4f, 100f)!! - one, 1e-4f)
        assertNull(Brackets.light(null, 2f, 100f))
    }

    @Test
    fun findsRowsOfPhotos() {
        assertEquals(3, Brackets.together(listOf(0f, -2f, 2f, 0.1f, -1.9f, 2f, -0.2f, -2.1f, 1.8f)))
        assertEquals(1, Brackets.together(listOf(0f, -2f, 2f)))
        assertEquals(1, Brackets.together(listOf(0f, 0.2f, 0.1f, 0.4f)))
        assertEquals(1, Brackets.together(listOf(0f, null, 0f, -2f)))
        assertTrue(Brackets.differ(listOf(0f, -2f, 2f)))
        assertFalse(Brackets.differ(listOf(0f, 0.3f)))
    }
}
