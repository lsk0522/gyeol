package io.github.lsk0522.gyeol

import io.github.lsk0522.gyeol.core.edit.Adjustment
import io.github.lsk0522.gyeol.ui.help
import org.junit.Test

class HelpTest {
    @Test
    fun everyValueIsExplained() = Adjustment.entries.forEach { it.help }
}
