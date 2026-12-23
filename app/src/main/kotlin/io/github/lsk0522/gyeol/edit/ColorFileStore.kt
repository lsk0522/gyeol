package io.github.lsk0522.gyeol.edit

import io.github.lsk0522.gyeol.core.edit.ColorCube
import io.github.lsk0522.gyeol.core.edit.ColorFile
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The colour files (LUTs) that the user has opened. The app keeps its own copy of each. */
class ColorFileStore(private val directory: File, scope: CoroutineScope) {
    private val opened = ConcurrentHashMap<String, ColorFile>()
    private val state = MutableStateFlow<List<ColorFile>>(emptyList())

    /** By name. */
    val files: StateFlow<List<ColorFile>> = state.asStateFlow()

    init {
        scope.launch(Dispatchers.IO) {
            directory.listFiles().orEmpty().forEach { find(it.nameWithoutExtension) }
            tell()
        }
    }

    /** Reads it from the phone if need be, so do not ask on the screen's thread. */
    fun find(id: String): ColorFile? = opened[id] ?: read(id)?.also { opened[id] = it }

    fun cube(id: String): ColorCube? = find(id)?.cube

    /** Null when [text] is not a colour file. The same colours opened twice are kept once. */
    suspend fun open(name: String, text: String): ColorFile? = withContext(Dispatchers.Default) {
        val cube = ColorCube.parse(text) ?: return@withContext null
        val file = ColorFile(ColorFile.PREFIX + fingerprint(cube.toBytes()), name, cube)
        add(file)
        file
    }

    suspend fun add(file: ColorFile) = withContext(Dispatchers.IO) {
        if (find(file.id) != null) return@withContext
        opened[file.id] = file
        file(file.id).replaceText(file.encode())
        tell()
    }

    suspend fun remove(id: String) = withContext(Dispatchers.IO) {
        file(id).deleteWhole()
        opened.remove(id)
        tell()
    }

    private fun tell() {
        state.value = opened.values.sortedBy { it.name.lowercase() }
    }

    private fun read(id: String): ColorFile? =
        if (ColorFile.isId(id)) file(id).readWhole()?.let(ColorFile::decode) else null

    private fun file(id: String) = File(directory, "$id.txt")
}
