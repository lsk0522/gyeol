package io.github.lsk0522.gyeol.core.edit

import kotlin.io.encoding.Base64

/**
 * Edits that the user keeps for other photos.
 *
 * @property name empty until the user gives one, for as long as the app names it by its place
 * @property parts what it changes. Everything else of a photo stays as it is.
 */
data class Preset(val name: String, val edits: Edits, val parts: Set<Part>) {
    fun applyTo(edits: Edits): Edits = edits.taking(this.edits, parts)

    fun isApplied(edits: Edits): Boolean = applyTo(edits) == edits

    internal fun encode() =
        listOf(name.oneLine(), parts.sorted().joinToString(",") { it.id }, edits.encode()).joinToString("\t")

    companion object {
        /** Keeps only [parts] of [edits]. */
        fun of(name: String, edits: Edits, parts: Set<Part>) = Preset(name.oneLine(), Edits().taking(edits, parts), parts)

        internal fun decode(line: String): Preset? {
            val (name, parts, edits) = line.split('\t').takeIf { it.size == 3 } ?: return null
            val known = parts.split(',').mapNotNull { id -> Part.entries.find { it.id == id } }.toSet()
            return if (known.isEmpty()) null else Preset(name, Edits.decode(edits), known)
        }
    }
}

/** Names go into files with one entry for each line. */
fun String.oneLine(): String = map { if (it.isISOControl()) ' ' else it }.joinToString("").trim()

/** The user's presets, at most [LIMIT]. */
data class Presets(val all: List<Preset> = emptyList()) {
    val isFull: Boolean get() = all.size >= LIMIT

    fun plus(preset: Preset): Presets = if (isFull) this else Presets(all + preset)

    fun without(place: Int): Presets = Presets(all.filterIndexed { index, _ -> index != place })

    fun with(place: Int, preset: Preset): Presets = Presets(all.mapIndexed { index, old -> if (index == place) preset else old })

    /** Adds those of a backup that fit and are not there yet. */
    fun merged(others: List<Preset>): Merged {
        val new = others.filter { it !in all }.distinct()
        val fitting = new.take((LIMIT - all.size).coerceAtLeast(0))
        return Merged(Presets(all + fitting), fitting.size, others.size - new.size, new.size - fitting.size)
    }

    data class Merged(val presets: Presets, val added: Int, val alreadyThere: Int, val leftOut: Int)

    fun encode(): String = all.joinToString("\n") { it.encode() }

    companion object {
        const val LIMIT = 10

        fun decode(text: String): Presets = Presets(text.split("\n").mapNotNull(Preset::decode).take(LIMIT))
    }
}

/** A colour file (LUT) that the user has opened. */
class ColorFile(val id: String, val name: String, val cube: ColorCube) {
    fun encode(): String = "$id\t${name.oneLine()}\t${Base64.encode(cube.toBytes())}"

    companion object {
        const val PREFIX = "lut-"

        /** Whether [id] can be that of a colour file. It becomes the name of a file, so not everything can. */
        fun isId(id: String): Boolean = id.startsWith(PREFIX) && id.all { it in 'a'..'z' || it in '0'..'9' || it == '-' }

        fun decode(line: String): ColorFile? {
            val (id, name, cube) = line.split('\t').takeIf { it.size == 3 } ?: return null
            if (!isId(id)) return null
            val bytes = try {
                Base64.decode(cube)
            } catch (_: IllegalArgumentException) {
                return null
            }
            return ColorCube.ofBytes(bytes)?.let { ColorFile(id, name, it) }
        }
    }
}

/** Presets with the colour files that they need, as one text file. */
class PresetBackup(val presets: List<Preset>, val files: List<ColorFile>) {
    fun encode(): String = buildList {
        add("$HEAD$VERSION")
        presets.forEach { add("$PRESET\t${it.encode()}") }
        files.forEach { add("$FILE\t${it.encode()}") }
    }.joinToString("\n")

    companion object {
        private const val HEAD = "gyeol-presets "
        private const val VERSION = 1
        private const val PRESET = "preset"
        private const val FILE = "lut"

        /** Null when [text] is not a backup at all. */
        fun decode(text: String): PresetBackup? {
            val lines = text.removePrefix("\uFEFF").lines()
            if (!lines[0].startsWith(HEAD)) return null
            fun of(kind: String) = lines.filter { it.startsWith("$kind\t") }.map { it.substringAfter('\t') }
            return PresetBackup(of(PRESET).mapNotNull(Preset::decode), of(FILE).mapNotNull(ColorFile::decode))
        }
    }
}
