package io.github.lsk0522.gyeol.core

/**
 * The tabs in the bottom bar, in order.
 *
 * The menu can never be removed, because it is the way back to every tab that was.
 * Edits that would break a rule return the same bar.
 */
@ConsistentCopyVisibility
data class BottomBar private constructor(val tabs: List<Destination>) {

    val available: List<Destination> get() = Destination.entries - tabs.toSet()
    val isFull: Boolean get() = tabs.size >= MAX_TABS

    fun canRemove(tab: Destination): Boolean = tab in tabs && tab != PINNED && tabs.size > MIN_TABS

    fun remove(tab: Destination): BottomBar = if (canRemove(tab)) BottomBar(tabs - tab) else this

    fun add(tab: Destination): BottomBar = if (isFull || tab in tabs) this else BottomBar(tabs + tab)

    /** Moves [tab] by [steps] places, stopping at either end. */
    fun move(tab: Destination, steps: Int): BottomBar {
        val from = tabs.indexOf(tab)
        if (from < 0) return this
        val to = (from + steps).coerceIn(tabs.indices)
        return BottomBar(tabs.toMutableList().apply { add(to, removeAt(from)) })
    }

    fun encode(): String = tabs.joinToString(",") { it.id }

    companion object {
        const val MIN_TABS = 3
        const val MAX_TABS = 5
        val PINNED = Destination.MENU

        val Default = BottomBar(
            listOf(Destination.PHOTO, Destination.VIDEO, Destination.MENU, Destination.EXPERT, Destination.SETTINGS),
        )

        /** Reads a saved bar. Anything that breaks the rules falls back to [Default]. */
        fun decode(value: String?): BottomBar {
            val tabs = value.orEmpty().split(",")
                .mapNotNull { id -> Destination.entries.find { it.id == id } }
                .distinct()
            return if (tabs.size in MIN_TABS..MAX_TABS && PINNED in tabs) BottomBar(tabs) else Default
        }
    }
}
