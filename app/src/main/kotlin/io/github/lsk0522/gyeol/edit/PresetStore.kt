package io.github.lsk0522.gyeol.edit

import io.github.lsk0522.gyeol.core.edit.LookChoice
import io.github.lsk0522.gyeol.core.edit.PresetBackup
import io.github.lsk0522.gyeol.core.edit.Presets
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The user's presets, kept in one file. */
class PresetStore(private val file: File, private val colorFiles: ColorFileStore, scope: CoroutineScope) {
    private val state = MutableStateFlow<Presets?>(null)

    /** Null only until they have been read. */
    val presets: StateFlow<Presets?> = state.asStateFlow()

    init {
        scope.launch(Dispatchers.IO) {
            val saved = Presets.decode(file.readWhole().orEmpty())
            state.value = saved
            state.filterNotNull().dropWhile { it == saved }.conflate().collect { file.replaceText(it.encode()) }
        }
    }

    /** Shows up in [presets] at once, and is then written. */
    fun update(change: (Presets) -> Presets) = state.update { it?.let(change) }

    /** All presets with the colour files that they need. */
    suspend fun backup(): PresetBackup = withContext(Dispatchers.IO) {
        val all = presets.filterNotNull().first().all
        PresetBackup(all, all.mapNotNull { it.edits.profile }.distinctBy(LookChoice::id).mapNotNull { colorFiles.find(it.id) })
    }

    /** Adds the presets of a backup that fit. */
    suspend fun restore(backup: PresetBackup): Presets.Merged {
        val merged = presets.filterNotNull().first().merged(backup.presets)
        val needed = merged.presets.all.mapNotNull { it.edits.profile?.id }.toSet()
        backup.files.filter { it.id in needed }.forEach { colorFiles.add(it) }
        update { it.merged(backup.presets).presets }
        return merged
    }
}
