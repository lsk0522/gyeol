package io.github.lsk0522.gyeol.core.edit

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WishTest {
    @Test
    fun understandsWhatPeopleSay() {
        val said = mapOf(
            "밝게" to Wish.BRIGHTER,
            "좀 더 밝게 해줘" to Wish.BRIGHTER,
            "너무 어두워요" to Wish.BRIGHTER,
            "어둡게" to Wish.DARKER,
            "너무 밝아요" to Wish.DARKER,
            "뿌연" to Wish.CLEARER,
            "따뜻하게" to Wish.WARMER,
            "사진이 흐릿해요" to Wish.SHARPER,
            "하늘이 하얗게 날아갔어요" to Wish.KEEP_SKY,
            "Too dark" to Wish.BRIGHTER,
            "dark" to Wish.DARKER,
            "too bright" to Wish.DARKER,
            "Make it warmer" to Wish.WARMER,
            "black and white" to Wish.COLORLESS,
        )
        assertEquals(said, said.mapValues { Wish.find(it.key) })
    }

    @Test
    fun saysNothingWhenItDoesNotKnow() {
        listOf("", " ", "밝", "asdf", "고양이").forEach { assertNull(Wish.find(it), it) }
    }

    @Test
    fun movesOnFromWhereThePhotoIs() {
        val edits = Edits().with(Adjustment.EXPOSURE to 20, Adjustment.TINT to 5)
        assertEquals(edits.with(Adjustment.EXPOSURE, 55), Wish.BRIGHTER.applyTo(edits))
        val most = Edits().with(Adjustment.DEHAZE, 90)
        assertEquals(100, Wish.CLEARER.applyTo(most)[Adjustment.DEHAZE])
    }

    @Test
    fun everyWishChangesThePhoto() =
        Wish.entries.forEach { assertTrue(it.applyTo(Edits()).changesColors, it.name) }
}
