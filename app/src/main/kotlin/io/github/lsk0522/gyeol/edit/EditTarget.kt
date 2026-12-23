package io.github.lsk0522.gyeol.edit

import io.github.lsk0522.gyeol.core.edit.Edits

/** What sliders change: the edits of a whole photo, or those of one mask in it. */
interface EditTarget {
    val edits: Edits

    /** Shows [edits] right away. They become a step of their own with [commit]. */
    fun change(edits: Edits)

    fun commit()

    /** Changes and commits in one go, for buttons. */
    fun apply(edits: Edits)
}
