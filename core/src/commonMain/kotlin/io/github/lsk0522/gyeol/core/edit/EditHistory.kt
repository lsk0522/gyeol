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
) {
    val canUndo: Boolean get() = past.isNotEmpty() || current != committed
    val canRedo: Boolean get() = future.isNotEmpty() && current == committed

    fun change(edits: Edits): EditHistory = copy(current = edits)

    fun commit(): EditHistory =
        if (current == committed) this else EditHistory(current, current, (past + committed).takeLast(LIMIT))

    fun undo(): EditHistory = with(commit()) {
        val previous = past.lastOrNull() ?: return this
        EditHistory(previous, previous, past.dropLast(1), listOf(current) + future)
    }

    fun redo(): EditHistory {
        if (!canRedo) return this
        val next = future.first()
        return EditHistory(next, next, past + current, future.drop(1))
    }

    private companion object {
        const val LIMIT = 100
    }
}
