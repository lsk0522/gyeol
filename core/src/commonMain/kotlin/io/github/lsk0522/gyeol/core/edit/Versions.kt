package io.github.lsk0522.gyeol.core.edit

/**
 * One look of a photo, kept next to others.
 *
 * @property madeAt in milliseconds since 1970
 */
data class Version(val name: String, val edits: Edits, val madeAt: Long) {
    companion object {
        fun encode(versions: List<Version>): String =
            versions.joinToString("\n") { listOf(it.name.oneLine(), it.madeAt, it.edits.encode()).joinToString("\t") }

        fun decode(text: String): List<Version> = text.split("\n").mapNotNull { line ->
            val (name, madeAt, edits) = line.split('\t').takeIf { it.size == 3 } ?: return@mapNotNull null
            Version(name, Edits.decode(edits), madeAt.toLongOrNull() ?: return@mapNotNull null)
        }
    }
}

/** The tools that the user has chosen for the "my tools" panel. */
data class ToolList(val all: List<Adjustment> = Default) {
    fun toggled(tool: Adjustment) = ToolList(if (tool in all) all - tool else all + tool)

    fun moved(from: Int, to: Int): ToolList =
        if (from !in all.indices || to !in all.indices) this else ToolList((all - all[from]).toMutableList().apply { add(to, all[from]) })

    fun encode(): String = all.joinToString(",") { it.id }

    companion object {
        private val Default = listOf(
            Adjustment.EXPOSURE, Adjustment.CONTRAST, Adjustment.TEMPERATURE, Adjustment.SATURATION, Adjustment.SHARPEN,
        )

        /**
         * Switches and measured values have no slider. The hue of a wheel means little without the wheel, and what
         * belongs to places means little without the photo to touch.
         */
        val Choices: List<Adjustment> = Adjustment.entries.filter {
            it < Adjustment.LENS_BLUR && it.range.last - it.range.first > 10 && it != Adjustment.ABERRATION_RED && it != Adjustment.ABERRATION_BLUE &&
                GradedZone.entries.none { zone -> it == zone.hue }
        }

        /** @param text null when nothing was ever chosen */
        fun decode(text: String?): ToolList = if (text == null) {
            ToolList()
        } else {
            ToolList(text.split(',').mapNotNull(Adjustment::find).filter { it in Choices }.distinct())
        }
    }
}
