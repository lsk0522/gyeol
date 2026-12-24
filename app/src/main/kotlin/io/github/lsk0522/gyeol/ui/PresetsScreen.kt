package io.github.lsk0522.gyeol.ui

import android.content.ContentResolver
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.edit.Edits
import io.github.lsk0522.gyeol.core.edit.Part
import io.github.lsk0522.gyeol.core.edit.PresetBackup
import io.github.lsk0522.gyeol.core.edit.Presets
import io.github.lsk0522.gyeol.core.edit.taking
import io.github.lsk0522.gyeol.edit.EditorTools
import io.github.lsk0522.gyeol.edit.GlException
import io.github.lsk0522.gyeol.library.EditablePhoto
import io.github.lsk0522.gyeol.library.openToEdit
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** How the last export or import went. */
private sealed interface BackupResult {
    data object Exported : BackupResult
    data object Failed : BackupResult
    data object Unreadable : BackupResult
    data class Imported(val merged: Presets.Merged) : BackupResult
}

/**
 * All of the user's presets, to rename, delete, export and import them.
 *
 * @param newest finds the photo that the presets are shown on, or null when there is none
 */
@Composable
internal fun PresetsScreen(tools: EditorTools, newest: suspend () -> Uri?, @StringRes backTo: Int, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val store = tools.presets
    val presets = store.presets.collectAsStateWithLifecycle().value ?: Presets()
    val resolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    var result by remember { mutableStateOf<BackupResult?>(null) }
    var sheet by rememberSaveable { mutableStateOf<SheetKind?>(null) }
    var place by rememberSaveable { mutableIntStateOf(0) }
    val photo by produceState<EditablePhoto?>(null) { value = newest()?.let { resolver.openToEdit(it, PHOTO_EDGE) } }

    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) scope.launch {
            val text = store.backup().encode()
            result = if (resolver.writeText(uri, text)) BackupResult.Exported else BackupResult.Failed
        }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val backup = resolver.readText(uri)?.let { withContext(Dispatchers.Default) { PresetBackup.decode(it) } }
            result = if (backup == null) BackupResult.Unreadable else BackupResult.Imported(store.restore(backup))
        }
    }

    Box(Modifier.fillMaxSize()) {
        Screen(
            stringResource(R.string.panel_presets), onBack, backTo,
            action = {
                Text(
                    stringResource(R.string.preset_count, presets.all.size, Presets.LIMIT),
                    color = LocalColors.current.muted, maxLines = 1,
                )
            },
        ) {
            if (presets.all.isEmpty()) {
                GroupNote(stringResource(R.string.preset_none))
            } else {
                Group {
                    presets.all.forEachIndexed { index, preset ->
                        if (index > 0) Divider(start = RowSpace)
                        val picture by produceState<Bitmap?>(null, photo, preset.edits) {
                            value = photo?.let { photo ->
                                try {
                                    tools.engine.render(photo, Edits().taking(preset.edits, preset.parts - Part.FRAME))
                                } catch (e: GlException) {
                                    Log.w("Gyeol", "Could not show a preset", e)
                                    photo.bitmap
                                }
                            }
                        }
                        val parts = preset.parts.sorted().map { stringResource(it.label) }.joinToString()
                        PictureRow(preset.shownName(index), parts, picture, null) {
                            place = index
                            sheet = SheetKind.MORE
                        }
                    }
                }
            }
            GroupTitle(stringResource(R.string.backup))
            Group {
                if (presets.all.isNotEmpty()) {
                    LinkRow(stringResource(R.string.backup_export)) { exporter.launch(FILE_NAME) }
                    Divider(start = RowSpace)
                }
                // Files that were sent through other apps often lose their type.
                LinkRow(stringResource(R.string.backup_import)) { importer.launch(arrayOf("*/*")) }
            }
            GroupNote(result?.let { describe(it) } ?: stringResource(R.string.backup_note))
        }
        val kind = rememberLast(sheet)
        val preset = rememberLast(presets.all.getOrNull(place).takeIf { sheet != null })
        Sheet(sheet != null, { sheet = null }) {
            when {
                kind == null || preset == null -> Unit
                kind == SheetKind.MORE -> MorePage(
                    preset.shownName(place), { sheet = SheetKind.NAME_PRESET }, { sheet = SheetKind.DELETE_PRESET },
                )
                else -> PresetPages(kind, preset, place, { sheet = null }, store::update)
            }
        }
    }
}

@Composable
private fun describe(result: BackupResult): String = when (result) {
    BackupResult.Exported -> stringResource(R.string.backup_exported)
    BackupResult.Failed -> stringResource(R.string.backup_failed)
    BackupResult.Unreadable -> stringResource(R.string.backup_unreadable)
    is BackupResult.Imported -> listOfNotNull(
        result.merged.added.takeIf { it > 0 }?.let { stringResource(R.string.backup_added, it) },
        result.merged.leftOut.takeIf { it > 0 }?.let { stringResource(R.string.backup_left_out, it) },
    ).ifEmpty { listOf(stringResource(R.string.backup_known)) }.joinToString(" ")
}

private suspend fun ContentResolver.writeText(uri: Uri, text: String): Boolean = withContext(Dispatchers.IO) {
    try {
        // "wt" also shortens a longer file that was there before.
        val out = openOutputStream(uri, "wt") ?: return@withContext false
        out.use { it.write(text.toByteArray()) }
        true
    } catch (e: IOException) {
        Log.w("Gyeol", "Could not write a file", e)
        false
    } catch (e: SecurityException) {
        Log.w("Gyeol", "Not allowed to write a file", e)
        false
    }
}

private const val FILE_NAME = "Gyeol-presets.txt"
private const val PHOTO_EDGE = 240
