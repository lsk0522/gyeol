package io.github.lsk0522.gyeol.ui

import android.content.ActivityNotFoundException
import android.content.res.Configuration
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.text.format.DateFormat
import android.text.format.DateUtils
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.os.ConfigurationCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.auto.BatchSession
import io.github.lsk0522.gyeol.edit.PhotoMerger
import io.github.lsk0522.gyeol.core.GalleryRow
import io.github.lsk0522.gyeol.core.Library
import io.github.lsk0522.gyeol.core.LibraryAccess
import io.github.lsk0522.gyeol.core.MediaItem
import io.github.lsk0522.gyeol.core.MediaKind
import io.github.lsk0522.gyeol.core.toRows
import io.github.lsk0522.gyeol.library.LibraryStore
import io.github.lsk0522.gyeol.library.Thumbnails
import io.github.lsk0522.gyeol.library.uri
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

val LocalThumbnails = staticCompositionLocalOf<Thumbnails> { error("No thumbnails") }

private val Gap = 2.dp
private const val VideoRatio = 16f / 9f

/** What differs between the photo and the video tab. */
private class KindLook(
    val title: Int,
    val count: Int,
    val arrived: Int,
    val empty: Int,
    val selected: Int,
    val selectedDetail: Int,
    val pickMore: Int,
    val deniedDetail: Int,
    val pickOne: Int,
    val icon: Int,
    val mimeType: String,
    val picker: ActivityResultContracts.PickVisualMedia.VisualMediaType,
)

private val MediaKind.look: KindLook
    get() = when (this) {
        MediaKind.PHOTO -> PhotoLook
        MediaKind.VIDEO -> VideoLook
    }

private val PhotoLook = KindLook(
    title = R.string.tab_photo,
    count = R.plurals.photo_count,
    arrived = R.plurals.new_photos,
    empty = R.string.library_empty_photo,
    selected = R.string.library_selected_photo,
    selectedDetail = R.string.library_selected_photo_detail,
    pickMore = R.string.library_pick_more_photo,
    deniedDetail = R.string.library_denied_photo,
    pickOne = R.string.library_pick_photo,
    icon = R.drawable.ic_image,
    mimeType = "image/*",
    picker = ActivityResultContracts.PickVisualMedia.ImageOnly,
)

private val VideoLook = KindLook(
    title = R.string.tab_video,
    count = R.plurals.video_count,
    arrived = R.plurals.new_videos,
    empty = R.string.library_empty_video,
    selected = R.string.library_selected_video,
    selectedDetail = R.string.library_selected_video_detail,
    pickMore = R.string.library_pick_more_video,
    deniedDetail = R.string.library_denied_video,
    pickOne = R.string.library_pick_video,
    icon = R.drawable.ic_film_strip,
    mimeType = "video/*",
    picker = ActivityResultContracts.PickVisualMedia.VideoOnly,
)

/**
 * The photo tab and the video tab.
 *
 * @param selection for picking several items. Without it that is not offered.
 * @param onCorrect gets the picked ones
 */
@Composable
fun GalleryScreen(
    kind: MediaKind,
    store: LibraryStore,
    onView: (Viewed) -> Unit,
    selection: GallerySelection? = null,
    onMerge: (List<MediaItem>) -> Unit = {},
    onCorrect: (List<MediaItem>) -> Unit = {},
) {
    val library by store.library(kind).collectAsStateWithLifecycle()
    val request = rememberLibraryRequest(store)
    val openPicked = { uri: Uri? -> if (uri != null) onView(Viewed(uri, kind)) }
    val files = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument(), openPicked)
    fun import() {
        try {
            files.launch(arrayOf(kind.look.mimeType))
        } catch (e: ActivityNotFoundException) {
            Log.w("Gyeol", "This phone has no file picker", e)
        }
    }

    when (library?.access) {
        // Reading takes a moment at most, so nothing is shown that would only flash by.
        null -> Spacer(Modifier.fillMaxSize())
        LibraryAccess.NONE -> Disconnected(kind, request, ::import, openPicked)
        else -> Items(kind, library!!, request, ::import, onView, selection, onMerge, onCorrect)
    }
}

@Composable
private fun Items(
    kind: MediaKind,
    library: Library,
    request: LibraryRequest,
    onImport: () -> Unit,
    onView: (Viewed) -> Unit,
    selection: GallerySelection?,
    onMerge: (List<MediaItem>) -> Unit,
    onCorrect: (List<MediaItem>) -> Unit,
) {
    val colors = LocalColors.current
    val haptics = rememberHaptics()
    val list = rememberLazyListState()
    val ids = remember(library.items) { library.items.map { it.id } }
    val selecting = selection?.isOn == true
    if (selection != null) {
        LaunchedEffect(ids) { selection.keepOnly(ids.toHashSet()) }
        BackHandler(enabled = selecting, onBack = selection::end)
    }
    val open = { item: MediaItem ->
        if (selecting) selection.toggle(item.id) else onView(Viewed(item.uri, item.kind, item.takenAt))
    }
    val currentIds by rememberUpdatedState(ids)
    val titleInBar by remember { derivedStateOf { list.firstVisibleItemIndex > 0 } }
    val title = stringResource(kind.look.title)
    Column(
        Modifier
            .fillMaxSize()
            .background(colors.background)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
    ) {
        if (selecting) {
            val count = selection.picked.size
            TopBar(
                if (count == 0) stringResource(R.string.select_none)
                else pluralStringResource(R.plurals.select_count, count, count),
                start = { TextKey(stringResource(R.string.select_cancel), selection::end, Modifier.padding(start = 12.dp)) },
                end = { TextKey(stringResource(R.string.select_all), { selection.toggleAll(ids) }) },
                hasContentUnder = { list.canScrollBackward },
            )
        } else {
            TopBar(
                title.takeIf { titleInBar },
                isHeading = false,
                end = {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (selection != null && ids.isNotEmpty()) {
                            TextKey(stringResource(R.string.select), selection::start)
                        }
                        BareKey(onImport) {
                            Icon(R.drawable.ic_plus, color = colors.tint, description = stringResource(R.string.library_import))
                        }
                    }
                },
                hasContentUnder = { list.canScrollBackward },
            )
        }
        BoxWithConstraints(Modifier.weight(1f)) {
            val columns = when (kind) {
                MediaKind.PHOTO -> (maxWidth / 140.dp).toInt().coerceAtLeast(3)
                MediaKind.VIDEO -> (maxWidth / 220.dp).toInt().coerceAtLeast(2)
            }
            // A large photo is two cells wide and high. A large video takes the whole row.
            val besideFeature = if (kind == MediaKind.PHOTO) (columns - 2) * 2 else 0
            val today = epochDay(System.currentTimeMillis())
            val rows = remember(library.items, columns, today) {
                library.days(::epochDay).toRows(today, columns, besideFeature)
            }
            val strokes = remember(selection) {
                if (selection == null) Modifier else Modifier.picksFor(selection, { currentIds }, haptics::tick)
            }
            LazyColumn(Modifier.fillMaxSize().then(strokes), list, verticalArrangement = Arrangement.spacedBy(Gap)) {
                item(key = "title") { LargeTitle(title, Modifier.padding(horizontal = SideSpace)) }
                if (library.access == LibraryAccess.SELECTED) item(key = "selected") { SelectedOnly(kind, request) }
                if (rows.isEmpty()) item(key = "empty") { Empty(kind) }
                items(rows, key = { it.key }, contentType = { it::class }) { row ->
                    when (row) {
                        is GalleryRow.Day -> {
                            val onAll = {
                                selection?.toggleAll(library.items.filter { epochDay(it.takenAt) == row.epochDay }.map { it.id })
                                Unit
                            }
                            DayTitle(
                                kind, row, today, if (row == rows.first()) library.arrived.size else 0,
                                onAll.takeIf { selecting },
                            )
                        }
                        is GalleryRow.Feature -> when (kind) {
                            MediaKind.PHOTO -> PhotoFeature(row.items, selection, open)
                            MediaKind.VIDEO -> Cell(
                                row.items.single(), selection, open,
                                Modifier.fillMaxWidth().aspectRatio(VideoRatio), large = true,
                            )
                        }
                        is GalleryRow.Cells ->
                            CellRow(row.items, columns, if (kind == MediaKind.PHOTO) 1f else VideoRatio, selection, open)
                    }
                }
            }
        }
        if (selecting) {
            BottomAction {
                if (selection.isFull) {
                    Text(
                        stringResource(R.string.select_limit, BatchSession.MOST),
                        Modifier.padding(bottom = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                        size = 14.sp, color = colors.muted,
                    )
                }
                val count = selection.picked.size
                fun picked() = library.items.associateBy { it.id }.let { byId -> selection.picked.mapNotNull(byId::get) }
                MainKey(
                    if (count == 0) stringResource(R.string.tab_auto)
                    else pluralStringResource(R.plurals.select_go, count, count),
                    { onCorrect(picked()) },
                    enabled = count > 0,
                )
                if (count > 1) {
                    Box(Modifier.fillMaxWidth(), Alignment.Center) {
                        TextKey(
                            if (count > PhotoMerger.MOST) stringResource(R.string.merge_limit, PhotoMerger.MOST) else stringResource(R.string.merge_go),
                            { onMerge(picked()) }, enabled = count <= PhotoMerger.MOST,
                        )
                    }
                }
            }
        }
    }
}

private val GalleryRow.key: String
    get() = when (this) {
        is GalleryRow.Day -> "day$epochDay"
        is GalleryRow.Feature -> "row${items.first().id}"
        is GalleryRow.Cells -> "row${items.first().id}"
    }

/** Android 14 and later can allow just a few photos, which then never grow by themselves. */
@Composable
private fun SelectedOnly(kind: MediaKind, request: LibraryRequest) {
    val context = LocalContext.current
    Column(Modifier.fillMaxWidth().padding(horizontal = SideSpace)) {
        Text(stringResource(kind.look.selected), weight = FontWeight.SemiBold)
        Text(stringResource(kind.look.selectedDetail), size = 15.sp, color = LocalColors.current.muted)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            TextKey(stringResource(kind.look.pickMore), request.ask)
            TextKey(stringResource(R.string.library_allow_all), context::openAppSettings)
        }
    }
}

/**
 * @param arrived how many items are new, told in place of the count
 * @param onAll picks the whole day, offered in place of the count
 */
@Composable
private fun DayTitle(kind: MediaKind, day: GalleryRow.Day, today: Long, arrived: Int, onAll: (() -> Unit)?) {
    Row(
        Modifier.fillMaxWidth().padding(
            start = SideSpace, end = SideSpace,
            top = if (onAll == null) 14.dp else 8.dp, bottom = if (onAll == null) 7.dp else 2.dp,
        ),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Bottom,
    ) {
        if (onAll != null) {
            val touch = rememberTouch()
            Text(dayName(day.epochDay, today), Modifier.semantics { heading() }.padding(bottom = 5.dp), size = 17.sp, weight = FontWeight.SemiBold)
            Text(
                stringResource(R.string.select_day),
                // Larger than the words, and into the space around them so the title stays where it was.
                Modifier.touchable(touch, onClick = onAll).fades(touch).padding(start = 16.dp, top = 8.dp, bottom = 5.dp),
                size = 14.sp, color = LocalColors.current.tint,
            )
            return@Row
        }
        Text(dayName(day.epochDay, today), Modifier.semantics { heading() }, size = 17.sp, weight = FontWeight.SemiBold)
        val (words, count) = if (arrived > 0) kind.look.arrived to arrived else kind.look.count to day.count
        Text(
            pluralStringResource(words, count, count),
            if (arrived > 0) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier,
            size = 14.sp, color = LocalColors.current.muted,
        )
    }
}

/** One large photo with the next ones in columns of two beside it. */
@Composable
private fun PhotoFeature(items: List<MediaItem>, selection: GallerySelection?, onOpen: (MediaItem) -> Unit) {
    val pairs = items.drop(1).chunked(2)
    val columns = pairs.size + 2
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val cell = (maxWidth - Gap * (columns - 1)) / columns
        Row(Modifier.height(cell * 2 + Gap), horizontalArrangement = Arrangement.spacedBy(Gap)) {
            Cell(items.first(), selection, onOpen, Modifier.weight((cell * 2 + Gap).value).fillMaxHeight(), large = true)
            pairs.forEach { pair ->
                Column(Modifier.weight(cell.value), verticalArrangement = Arrangement.spacedBy(Gap)) {
                    pair.forEach { Cell(it, selection, onOpen, Modifier.weight(1f).fillMaxWidth()) }
                }
            }
        }
    }
}

@Composable
private fun CellRow(
    items: List<MediaItem>, columns: Int, ratio: Float, selection: GallerySelection?, onOpen: (MediaItem) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(Gap)) {
        items.forEach { Cell(it, selection, onOpen, Modifier.weight(1f).aspectRatio(ratio)) }
        repeat(columns - items.size) { Spacer(Modifier.weight(1f)) }
    }
}

@Composable
private fun Cell(
    item: MediaItem, selection: GallerySelection?, onOpen: (MediaItem) -> Unit, modifier: Modifier, large: Boolean = false,
) {
    val thumbnails = LocalThumbnails.current
    val touch = rememberTouch()
    val time = timeOf(item.takenAt)
    val length = DateUtils.formatElapsedTime(item.durationMillis / 1000).removePrefix("0")
    val description = when (item.kind) {
        MediaKind.PHOTO -> stringResource(R.string.photo_taken, time)
        MediaKind.VIDEO -> stringResource(R.string.video_taken, time, length)
    }
    val number = if (selection?.isOn == true) selection.picked.indexOf(item.id) + 1 else null
    val holdable = if (selection == null) Modifier.touchable(touch) { onOpen(item) } else {
        val haptics = rememberHaptics()
        DisposableEffect(item.id) { onDispose { selection.place(item.id, null) } }
        Modifier.placedIn(selection, item.id).combinedClickable(
            touch.interaction, indication = null, role = if (number == null) Role.Button else Role.Checkbox,
            onLongClickLabel = stringResource(R.string.select), hapticFeedbackEnabled = false,
            onLongClick = {
                haptics.grab()
                selection.hold(item.id)
            },
        ) { onOpen(item) }
    }
    Box(
        modifier
            .then(holdable)
            .fades(touch)
            .background(LocalColors.current.field)
            .semantics {
                contentDescription = description
                if (number != null) selected = number > 0
            },
    ) {
        // Without the key, a cell would show its last photo until the new one is ready.
        key(item.id, item.version, large) {
            val picture by produceState<Bitmap?>(thumbnails.cached(item, large)) {
                if (value == null) value = thumbnails.load(item, large)
            }
            Crossfade(picture, label = "thumbnail") {
                if (it != null) Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
        }
        if (item.kind == MediaKind.VIDEO) {
            Text(
                length,
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(LabelShade)
                    .padding(start = 8.dp, end = 8.dp, top = 16.dp, bottom = 5.dp),
                size = 12.5.sp, weight = FontWeight.Normal, color = Color.White, align = TextAlign.End,
            )
        }
          if (number != null) Picked(number)
    }
}

/** A circle in the corner, with the place in the order once the photo is picked. */
@Composable
private fun BoxScope.Picked(number: Int) {
    val colors = LocalColors.current
    val on = number > 0
    if (on) Spacer(Modifier.fillMaxSize().background(colors.background.copy(alpha = 0.3f)))
    Box(
        Modifier
            .align(Alignment.BottomEnd)
            .padding(7.dp)
            .heightIn(min = 26.dp)
            .widthIn(min = 26.dp)
            .background(if (on) colors.tint else Color.Black.copy(alpha = 0.2f), CircleShape)
            .border(1.5.dp, Color.White, CircleShape)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (on) Text("$number", size = 13.5.sp, weight = FontWeight.SemiBold, color = colors.onTint, maxLines = 1)
    }
}

/** Keeps white words readable on a bright picture. */
private val LabelShade = Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.5f)))

@Composable
private fun Empty(kind: MediaKind) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 150.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(kind.look.icon, size = 40.dp, color = LocalColors.current.muted)
        Text(stringResource(kind.look.empty), color = LocalColors.current.muted)
    }
}

/** Without access the app still works, one picked file at a time. */
@Composable
private fun Disconnected(kind: MediaKind, request: LibraryRequest, onImport: () -> Unit, onPicked: (Uri?) -> Unit) {
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia(), onPicked)
    Screen(stringResource(kind.look.title)) {
        EmptyPlaces()
        Text(
            stringResource(R.string.library_denied),
            Modifier.padding(top = 20.dp).semantics { heading() },
            size = 22.sp, weight = FontWeight.Bold,
        )
        Text(
            stringResource(kind.look.deniedDetail),
            Modifier.padding(top = 4.dp, bottom = 20.dp),
            size = 15.sp, color = LocalColors.current.muted,
        )
        MainKey(stringResource(kind.look.pickOne), { picker.launch(PickVisualMediaRequest(kind.look.picker)) })
        TextKey(
            stringResource(R.string.library_open_file),
            onImport,
            Modifier.padding(top = 4.dp, bottom = 20.dp).fillMaxWidth(),
        )
        if (request.blocked) {
            Group {
                LinkRow(
                    stringResource(R.string.library_settings),
                    R.drawable.ic_gear_six,
                    onClick = context::openAppSettings,
                )
            }
            val new = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
            GroupNote(stringResource(if (new) R.string.library_settings_detail else R.string.library_settings_detail_old))
        } else {
            Group { LinkRow(stringResource(R.string.library_connect), R.drawable.ic_images, onClick = request.ask) }
            GroupNote(stringResource(R.string.library_connect_detail))
        }
    }
}

/** The places photos will fill, laid out like the real ones. */
@Composable
private fun EmptyPlaces() {
    val colors = LocalColors.current
    Row(
        Modifier.fillMaxWidth().height(200.dp).clip(RoundedCornerShape(10.dp)),
        horizontalArrangement = Arrangement.spacedBy(Gap),
    ) {
        Box(Modifier.weight(2f).fillMaxHeight().background(colors.field), contentAlignment = Alignment.Center) {
            Icon(R.drawable.ic_images, size = 44.dp, color = colors.muted)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Gap)) {
            repeat(2) { Spacer(Modifier.weight(1f).fillMaxWidth().background(colors.field)) }
        }
    }
}

/** Days since 1970 where the phone is. */
internal fun epochDay(millis: Long): Long =
    (millis + TimeZone.getDefault().getOffset(millis)).floorDiv(DateUtils.DAY_IN_MILLIS)

internal val Configuration.language: Locale get() = ConfigurationCompat.getLocales(this)[0] ?: Locale.getDefault()

@Composable
internal fun dayName(epochDay: Long, today: Long): String = when (epochDay) {
    today -> stringResource(R.string.day_today)
    today - 1 -> stringResource(R.string.day_yesterday)
    else -> {
        val locale = LocalConfiguration.current.language
        remember(epochDay, today, locale) {
            // Noon in UTC, read back in UTC, is on that day everywhere.
            val utc = TimeZone.getTimeZone("UTC")
            val noon = { day: Long -> day * DateUtils.DAY_IN_MILLIS + DateUtils.DAY_IN_MILLIS / 2 }
            val year = { day: Long -> Calendar.getInstance(utc).apply { timeInMillis = noon(day) }[Calendar.YEAR] }
            val parts = if (year(epochDay) == year(today)) "MMMMd" else "yMMMMd"
            SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, parts), locale)
                .apply { timeZone = utc }
                .format(Date(noon(epochDay)))
        }
    }
}

/** Such as "12월 23일 오후 2:10". */
@Composable
fun timeOf(millis: Long): String {
    val locale = LocalConfiguration.current.language
    val hours = if (DateFormat.is24HourFormat(LocalContext.current)) "Hm" else "hm"
    return remember(millis, locale, hours) {
        SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, "MMMd$hours"), locale).format(Date(millis))
    }
}

