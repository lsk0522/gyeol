package io.github.lsk0522.gyeol.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.edit.Adjustment
import io.github.lsk0522.gyeol.core.edit.SaveFormat
import io.github.lsk0522.gyeol.core.edit.SaveOptions
import io.github.lsk0522.gyeol.core.edit.SaveQuality
import io.github.lsk0522.gyeol.core.edit.SaveSize
import io.github.lsk0522.gyeol.edit.EditorSession
import io.github.lsk0522.gyeol.edit.PhotoSaver
import io.github.lsk0522.gyeol.edit.SaveProblem
import io.github.lsk0522.gyeol.edit.SaveState
import io.github.lsk0522.gyeol.edit.sizeOf
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val PREVIEW_EDGE = 1200

/** Below this many dp a name and three choices no longer fit in one line. */
private const val NARROW = 360

/** How the edited photo is saved or handed on. */
@Composable
fun SaveScreen(
    session: EditorSession,
    options: SaveOptions,
    onOptions: (SaveOptions) -> Unit,
    onFinish: () -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val state = session.saveState
    val isWorking = state is SaveState.Working
    var needsPermission by remember { mutableStateOf(false) }
    // Counts answers to Android's questions, because one of them decides whether the place can be read.
    var answers by remember { mutableIntStateOf(0) }
    val hasLocation by produceState<Boolean?>(null, session, answers) {
        // Until Android was asked, nobody can say.
        value = if (session.asksForLocation(context)) null else session.hasLocation()
    }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        answers++
        needsPermission = PhotoSaver.permissionsToSave(context).isNotEmpty()
        // Without the place the photo is still worth saving.
        if (!needsPermission) session.save(options)
    }
    fun choose(changed: SaveOptions) {
        if (state != SaveState.Idle) session.clearSaveState()
        needsPermission = false
        onOptions(changed)
    }
    fun save() {
        val missing = PhotoSaver.permissionsToSave(context) + listOfNotNull(
            PhotoSaver.permissionForLocation(context).takeIf { options.keepLocation && session.asksForLocation(context) },
        )
        if (missing.isEmpty()) session.save(options) else permissions.launch(missing.toTypedArray())
    }
    if (state is SaveState.ReadyToShare) {
        LaunchedEffect(state) {
            context.share(state.uri, state.mimeType)
            session.clearSaveState()
        }
    }

    Screen(stringResource(R.string.edit_save), onBack, backTo = R.string.edit_short) {
        Result(session, options)
        Group { SaveChoices(options, !isWorking, ::choose) }
        SaveExtras(session, options, !isWorking, ::choose)
        val none = hasLocation == false || !options.keepsDetails
        Group {
            SwitchRow(stringResource(R.string.save_details), options.keepsDetails, enabled = !isWorking) {
                choose(options.copy(keepsDetails = it))
            }
            Divider(start = RowSpace)
            SwitchRow(
                stringResource(R.string.save_location), options.keepLocation && !none, enabled = !isWorking && !none,
            ) { choose(options.copy(keepLocation = it)) }
        }
        GroupNote(stringResource(if (!options.keepsDetails) R.string.save_details_off else if (none) R.string.save_location_none else R.string.save_location_note))

        Column(
            Modifier.fillMaxWidth().padding(top = 26.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            when (state) {
                is SaveState.Working -> {
                    Progress(state.progress)
                    TextKey(stringResource(R.string.save_cancel), session::clearSaveState)
                }
                SaveState.Saved -> {
                    Message(stringResource(R.string.save_done), isGood = true)
                    MainKey(stringResource(R.string.save_finish), onFinish)
                    TextKey(stringResource(R.string.save_share), { session.share(options) })
                }
                is SaveState.Failed, is SaveState.ReadyToShare, SaveState.Idle -> {
                    if (needsPermission) Message(stringResource(R.string.save_failed_permission))
                    if (state is SaveState.Failed) Message(stringResource(state.problem.message))
                    MainKey(stringResource(R.string.save_to_gallery), ::save)
                    if (needsPermission) {
                        TextKey(stringResource(R.string.library_settings), context::openAppSettings)
                    } else {
                        TextKey(stringResource(R.string.save_share), { session.share(options) })
                    }
                }
            }
            Text(
                stringResource(R.string.save_note),
                Modifier.padding(top = 6.dp),
                size = 13.5.sp, color = LocalColors.current.muted, align = TextAlign.Center,
            )
        }
    }
}

/** Rows of a [Group] for the format, quality and size. */
@Composable
internal fun SaveChoices(options: SaveOptions, enabled: Boolean = true, onOptions: (SaveOptions) -> Unit) {
    Choice(R.string.save_format, SaveFormat.entries, options.format, { it.name }, enabled) {
        onOptions(options.copy(format = it))
    }
    // A PNG keeps everything, so there is nothing to choose.
    if (options.format == SaveFormat.JPG) {
        Divider(start = RowSpace)
        Choice(R.string.save_quality, SaveQuality.entries, options.quality, { stringResource(it.label) }, enabled) {
            onOptions(options.copy(quality = it))
        }
    }
    Divider(start = RowSpace)
    Choice(R.string.save_size, SaveSize.entries, options.size, { stringResource(it.label) }, enabled) {
        onOptions(options.copy(size = it))
    }
}

/** Photos from the gallery can have a place that Android only gives after asking. Picked files never do. */
private fun EditorSession.asksForLocation(context: Context) =
    takenAt != null && PhotoSaver.permissionForLocation(context) != null

private val SaveQuality.label: Int
    get() = when (this) {
        SaveQuality.HIGH -> R.string.save_quality_high
        SaveQuality.MEDIUM -> R.string.save_quality_medium
        SaveQuality.SMALL -> R.string.save_quality_small
    }

private val SaveSize.label: Int
    get() = when (this) {
        SaveSize.ORIGINAL -> R.string.save_size_original
        SaveSize.HALF -> R.string.save_size_half
        SaveSize.SOCIAL -> R.string.save_size_social
    }

internal val SaveProblem?.message: Int
    get() = when (this) {
        SaveProblem.UNREADABLE -> R.string.save_failed_unreadable
        SaveProblem.TOO_LARGE -> R.string.save_failed_large
        SaveProblem.NOT_WRITTEN -> R.string.save_failed_written
        null -> R.string.save_failed_graphics
    }

/** What will be saved, with its size. */
@Composable
private fun Result(session: EditorSession, options: SaveOptions) {
    val context = LocalContext.current
    val photo = session.photo
    val edits = session.edits
    val picture by produceState<Bitmap?>(null, photo, edits) { value = session.smallResult(PREVIEW_EDGE) }
    val originalBytes by produceState<Long?>(null, session) {
        value = withContext(Dispatchers.IO) { context.contentResolver.sizeOf(session.uri) }
    }
    Column(
        Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.fillMaxWidth().height(228.dp), Alignment.Center) {
            val shown = remember(picture, options.watermark, options.keepsHdr, options.format) {
                picture?.let { options.shownOn(it, context) }
            }
            shown?.let { Image(it.asImageBitmap(), stringResource(R.string.edit_photo)) }
            ShowsHdr(shown)
        }
        if (photo != null) {
            val (width, height) = edits.crop.resultSize(photo.width, photo.height)
            val enlarges = edits[Adjustment.ENLARGE] == 1
            val (savedWidth, savedHeight) = options.savedSize(width, height, enlarges)
            val bytes = originalBytes?.let {
                options.estimatedBytes(it, photo.width.toLong() * photo.height, width, height, enlarges)
            }
            Text(
                if (bytes == null) {
                    stringResource(R.string.save_pixels, savedWidth, savedHeight)
                } else {
                    val size = Formatter.formatShortFileSize(context, bytes)
                    stringResource(R.string.save_pixels_bytes, savedWidth, savedHeight, size)
                },
                Modifier.padding(top = 10.dp),
                size = 14.sp, color = LocalColors.current.muted,
            )
        }
    }
}

/** One of a few words, next to what they are about or below it. */
@Composable
internal fun <T> Choice(
    title: Int, options: List<T>, selected: T, name: @Composable (T) -> String, enabled: Boolean, onSelect: (T) -> Unit,
) {
    val segments = @Composable { Segments(options, selected, name) { if (enabled && it != selected) onSelect(it) } }
    if (hasLargeText() || LocalConfiguration.current.screenWidthDp < NARROW) {
        Column(Modifier.fillMaxWidth().padding(horizontal = RowSpace, vertical = 10.dp)) {
            Text(stringResource(title), Modifier.padding(bottom = 6.dp))
            BarTextScale(segments)
        }
    } else {
        ListRow(stringResource(title)) { segments() }
    }
}

@Composable
internal fun Message(text: String, isGood: Boolean = false) {
    val colors = LocalColors.current
    Row(
        Modifier.padding(bottom = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isGood) Icon(R.drawable.ic_check, size = 22.dp, color = colors.tint)
        Text(text, Modifier.weight(1f, fill = false), weight = FontWeight.SemiBold, align = TextAlign.Center)
    }
}

@Composable
internal fun Progress(part: Float, @StringRes words: Int = R.string.save_working) {
    val colors = LocalColors.current
    Column(
        Modifier.fillMaxWidth().heightIn(min = 50.dp).semantics { progressBarRangeInfo = ProgressBarRangeInfo(part, 0f..1f) },
        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(words, (part * 100).roundToInt()), weight = FontWeight.SemiBold)
        Spacer(
            Modifier.fillMaxWidth().height(4.dp).drawBehind {
                val round = CornerRadius(size.height / 2)
                drawRoundRect(colors.faint, cornerRadius = round)
                drawRoundRect(colors.tint, size = Size(size.width * part, size.height), cornerRadius = round)
            },
        )
    }
}

private fun Context.share(uri: Uri, mimeType: String) {
    val send = Intent(Intent.ACTION_SEND)
        .setType(mimeType)
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    // The list of apps shows a picture only for what it may read itself.
    send.clipData = ClipData.newRawUri(null, uri)
    startActivity(Intent.createChooser(send, null))
}
