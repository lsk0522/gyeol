package io.github.lsk0522.gyeol

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.text.TextLayoutResult
import org.junit.Assert.fail

/** Below this a finger misses, even though the area that takes the touch is larger than what is drawn. */
private const val SMALLEST_DP = 30f

/** What Android asks for: room for a finger. */
private const val TOUCH_DP = 48f

/**
 * Checks what a person who cannot see the screen, or who needs large text, depends on:
 * everything that can be pressed says what it is and has room for a finger, and no words are cut off.
 */
internal fun SemanticsNodeInteraction.audit(screen: String) {
    val root = fetchSemanticsNode()
    val density = root.layoutInfo.density.density
    val problems = buildList {
        root.all().forEach { node ->
            if (node.canBePressed) {
                if (node.words.isBlank()) add("Nothing says what this does: ${node.config}")
                val size = node.size
                // Rows that are scrolled halfway out look small but are not.
                if (size.width / density < SMALLEST_DP || size.height / density < SMALLEST_DP) {
                    add("“${node.words}” is only ${size.width / density} x ${size.height / density} dp")
                }
                val touch = node.touchBoundsInRoot
                val isWhole = node.boundsInRoot.let { it.width >= size.width - 1 && it.height >= size.height - 1 }
                if (isWhole && (touch.width / density < TOUCH_DP - 1 || touch.height / density < TOUCH_DP - 1)) {
                    add("“${node.words}” takes touches on only ${touch.width / density} x ${touch.height / density} dp")
                }
            }
            node.cutOffText()?.let { add("Cut off: “$it”") }
        }
    }
    if (problems.isNotEmpty()) fail("$screen:\n" + problems.distinct().joinToString("\n"))
}

private fun SemanticsNode.all(): List<SemanticsNode> = listOf(this) + children.flatMap { it.all() }

private val SemanticsNode.canBePressed: Boolean
    get() = config.contains(SemanticsActions.OnClick) && !config.contains(SemanticsProperties.Disabled)

private val SemanticsNode.words: String
    get() = (config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() +
        config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
        listOfNotNull(config.getOrNull(SemanticsProperties.EditableText)?.text)).joinToString(" ")

private fun SemanticsNode.cutOffText(): String? {
    val results = mutableListOf<TextLayoutResult>()
    config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
    return results.firstOrNull { it.isLineEllipsized(it.lineCount - 1) }?.layoutInput?.text?.text
}
