package io.github.lsk0522.gyeol.core.edit

/**
 * The steps taken on one photo.
 *
 * [current] follows the finger. A whole drag becomes one step once [commit] is called.
 */
data class EditHistory(
    val current: Edits = Edits(),
    private val committed: Edits = current,
    private val past: List<Edits> = emptyList(),
    private val future: List<Edits> = emptyList(),
    /** Whether the oldest step is no longer how the photo was first opened. */
    val hasForgotten: Boolean = false,
) {
    /** From how it was first opened to the last step, with those that were undone. */
    val steps: List<Edits> get() = past + committed + future

    /** Which of [steps] is shown. */
    val position: Int get() = past.size

    /** The last step, without what a finger is changing right now. */
    val settled: Edits get() = committed

    val canUndo: Boolean get() = past.isNotEmpty() || current != committed
    val canRedo: Boolean get() = future.isNotEmpty() && current == committed

    fun change(edits: Edits): EditHistory = copy(current = edits)

    fun commit(): EditHistory =
        if (current == committed) {
            this
        } else {
            EditHistory(current, current, (past + committed).takeLast(LIMIT), emptyList(), hasForgotten || past.size >= LIMIT)
        }

    fun undo(): EditHistory = with(commit()) {
        if (past.isEmpty()) this else goTo(position - 1)
    }

    fun redo(): EditHistory {
        return if (canRedo) goTo(position + 1) else this
    }

    /** Goes to one of [steps]. The later ones can be come back to until something is changed. */
    fun goTo(step: Int): EditHistory = with(commit()) {
        val all = steps
        val there = all[step.coerceIn(all.indices)]
        EditHistory(there, there, all.take(step), all.drop(step + 1), hasForgotten)
    }

    /** Text that [decode] reads back, with the last [KEPT] steps. */
    fun encode(): String {
        val skipped = (steps.size - KEPT).coerceIn(0, position)
        val kept = steps.drop(skipped).take(KEPT)
        val head = "${position - skipped} ${if (hasForgotten || skipped > 0) 1 else 0}"
        return (listOf(head) + kept.map { it.encode() }).joinToString("\n")
    }

    companion object {
        private const val LIMIT = 100
        const val KEPT = 50

        /** Null when [text] is something else. */
        fun decode(text: String): EditHistory? {
            val lines = text.split("\n")
            val head = lines[0].split(' ').map { it.toIntOrNull() ?: return null }
            val steps = lines.drop(1).map(Edits::decode)
            val position = head[0]
            if (head.size != 2 || position !in steps.indices) return null
            val current = steps[position]
            return EditHistory(current, current, steps.take(position), steps.drop(position + 1), head[1] == 1)
        }
    }
}
