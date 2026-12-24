package io.github.lsk0522.gyeol.core.video

/** What can be undone. [current] follows the finger, and a whole drag becomes one step with [commit]. */
data class Steps<T>(
    val current: T,
    val settled: T = current,
    private val past: List<T> = emptyList(),
    private val future: List<T> = emptyList(),
) {
    val canUndo: Boolean get() = past.isNotEmpty() || current != settled
    val canRedo: Boolean get() = future.isNotEmpty() && current == settled

    fun change(to: T): Steps<T> = copy(current = to)

    fun commit(): Steps<T> =
        if (current == settled) this else Steps(current, current, (past + settled).takeLast(LIMIT))

    fun undo(): Steps<T> = with(commit()) {
        if (past.isEmpty()) this else Steps(past.last(), past.last(), past.dropLast(1), listOf(settled) + future)
    }

    fun redo(): Steps<T> = if (!canRedo) this else Steps(future.first(), future.first(), past + settled, future.drop(1))

    private companion object {
        const val LIMIT = 100
    }
}
