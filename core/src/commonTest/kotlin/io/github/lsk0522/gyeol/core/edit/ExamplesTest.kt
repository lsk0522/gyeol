package io.github.lsk0522.gyeol.core.edit

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ExamplesTest {
    @Test
    fun everyValueHasExamplesThatDiffer() {
        for (adjustment in Adjustment.entries) {
            val examples = examplesOf(adjustment)
            assertTrue(examples.size in 2..3, "$adjustment")
            assertEquals(examples.distinct().sorted(), examples, "$adjustment")
            assertTrue(examples.all { it in adjustment.range }, "$adjustment $examples")
        }
        assertEquals(listOf(-70, 0, 70), examplesOf(Adjustment.CONTRAST))
        assertEquals(listOf(0, 40, 80), examplesOf(Adjustment.GRAIN))
        assertEquals(listOf(65, 100, 135), examplesOf(Adjustment.WARP_SCALE))
    }

    @Test
    fun aValueThatShapesAnotherBringsItAlong() {
        assertEquals(Edits().with(Adjustment.VIGNETTE to -70, Adjustment.VIGNETTE_FEATHER to 85), Edits().exampleWith(Adjustment.VIGNETTE_FEATHER, 85))
        val own = Edits().with(Adjustment.VIGNETTE, 20)
        assertEquals(20, own.exampleWith(Adjustment.VIGNETTE_FEATHER, 85)[Adjustment.VIGNETTE])
        assertEquals(Edits().with(Adjustment.CONTRAST, 70), Edits().exampleWith(Adjustment.CONTRAST, 70))
    }
}
