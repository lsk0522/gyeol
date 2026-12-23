package io.github.lsk0522.gyeol.core.auto

import kotlin.test.Test
import kotlin.test.assertEquals

class TasteTest {
    private fun reading(subject: Subject) = Reading.of(subject, Measures.of(ramp(0f, 1f)))

    @Test
    fun startsWithThePlainStyle() {
        assertEquals(Style.NATURAL, Taste().styleFor(reading(Subject.PORTRAIT)))
        assertEquals(Style.VIVID, Taste().styleFor(reading(Subject.FOOD)))
        assertEquals(Taste.DEFAULT_STRENGTH, Taste().strengthFor(Style.MOOD))
    }

    @Test
    fun learnsWhatIsChosenForASubject() {
        val taste = (1..3).fold(Taste()) { taste, _ -> taste.learned(Subject.PORTRAIT, Style.MOOD, 40) }
        assertEquals(Style.MOOD, taste.styleFor(reading(Subject.PORTRAIT)))
        assertEquals(Style.NATURAL, taste.styleFor(reading(Subject.DOCUMENT)))
        assertEquals(true, taste.strengthFor(Style.MOOD) in 45..60)
        assertEquals(3, taste.count)
    }

    @Test
    fun followsAChangeOfMind() {
        var taste = (1..30).fold(Taste()) { taste, _ -> taste.learned(Subject.NIGHT, Style.VIVID, 80) }
        repeat(6) { taste = taste.learned(Subject.NIGHT, Style.NATURAL, 80) }
        assertEquals(Style.NATURAL, taste.styleFor(reading(Subject.NIGHT)))
    }

    @Test
    fun survivesBeingSaved() {
        val taste = Taste().learned(Subject.FOOD, Style.MOOD, 65).learned(Subject.OTHER, Style.VIVID, 90)
        assertEquals(taste, Taste.decode(taste.encode()))
        assertEquals(Taste(), Taste.decode(""))
        assertEquals(Taste(), Taste.decode("nonsense=1;food.unknown=3;natural=NaN"))
    }
}
