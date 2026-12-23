package io.github.lsk0522.gyeol.ui

import android.content.ActivityNotFoundException
import android.content.res.Configuration
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.text.format.DateFormat
import android.text.format.DateUtils
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.os.ConfigurationCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.lsk0522.gyeol.R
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

/** The photo tab and the video tab. */
@Composable
fun GalleryScreen(kind: MediaKind, store: LibraryStore, live: Boolean, onView: (Viewed) -> Unit) {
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
        else -> Box(Modifier.fillMaxSize()) {
            Items(kind, library!!, live, request, onView)
            ImportKey(::import, Modifier.align(Alignment.BottomEnd))
        }
    }
}

@Composable
private fun Items(
    kind: MediaKind,
    library: Library,
    live: Boolean,
    request: LibraryRequest,
    onView: (Viewed) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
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
        LazyColumn(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
            verticalArrangement = Arrangement.spacedBy(Gap),
        ) {
            item(key = "title") { Title(kind) }
            item(key = "status") { Status(kind, library, live, request) }
            if (rows.isEmpty()) item(key = "empty") { Empty(kind) }
            items(rows, key = { it.key }, contentType = { it::class }) { row ->
                when (row) {
                    is GalleryRow.Day -> DayTitle(kind, row, today)
                    is GalleryRow.Feature -> when (kind) {
                        MediaKind.PHOTO -> PhotoFeature(row.items, onView)
                        MediaKind.VIDEO -> Cell(
                            row.items.single(), onView, Modifier.fillMaxWidth().aspectRatio(VideoRatio), large = true,
                        )
                    }
                    is GalleryRow.Cells -> CellRow(row.items, columns, if (kind == MediaKind.PHOTO) 1f else VideoRatio, onView)
                }
            }
            // Room to scroll the last row out from under the import button.
            item(key = "end") { Spacer(Modifier.height(84.dp)) }
        }
    }
}

private val GalleryRow.key: String
    get() = when (this) {
        is GalleryRow.Day -> "day$epochDay"
        is GalleryRow.Feature -> "row${items.first().id}"
        is GalleryRow.Cells -> "row${items.first().id}"
    }

@Composable
private fun Title(kind: MediaKind) {
    Box(Modifier.heightIn(min = 64.dp).padding(horizontal = SideSpace), contentAlignment = Alignment.CenterStart) {
        Text(
            stringResource(kind.look.title),
            Modifier.semantics { heading() },
            size = 34.sp, weight = FontWeight.ExtraBold,
        )
    }
}

@Composable
private fun Status(kind: MediaKind, library: Library, live: Boolean, request: LibraryRequest) {
    if (library.access == LibraryAccess.SELECTED) {
        SelectedOnly(kind, request)
        return
    }
    val muted = LocalColors.current.muted
    Row(
        Modifier.fillMaxWidth().padding(horizontal = SideSpace),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(R.drawable.ic_arrows_clockwise, size = 17.dp, color = muted)
        Text(
            stringResource(if (live) R.string.library_live else R.string.library_not_live),
            Modifier.weight(1f),
            size = 14.5.sp, color = muted,
        )
        val count = library.arrived.size
        if (count > 0) {
            Text(
                pluralStringResource(kind.look.arrived, count, count),
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                size = 14.5.sp, weight = FontWeight.Bold,
            )
        }
    }
}

/** Android 14 and later can allow just a few photos, which then never grow by themselves. */
@Composable
private fun SelectedOnly(kind: MediaKind, request: LibraryRequest) {
    val context = LocalContext.current
    Column(Modifier.fillMaxWidth().padding(horizontal = SideSpace)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(R.drawable.ic_images, size = 19.dp)
            Text(stringResource(kind.look.selected), weight = FontWeight.Bold)
        }
        Text(stringResource(kind.look.selectedDetail), size = 14.5.sp, color = LocalColors.current.muted)
        Row(Modifier.padding(top = 12.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TextKey(stringResource(kind.look.pickMore), request.ask, Modifier.weight(1f), R.drawable.ic_plus)
            TextKey(stringResource(R.string.library_allow_all), context::openAppSettings, Modifier.weight(1f))
        }
    }
}

@Composable
private fun DayTitle(kind: MediaKind, day: GalleryRow.Day, today: Long) {
    Row(
        Modifier.fillMaxWidth().padding(start = SideSpace, end = SideSpace, top = 14.dp, bottom = 7.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Bottom,
    ) {
        Text(dayName(day.epochDay, today), Modifier.semantics { heading() }, size = 17.sp, weight = FontWeight.Bold)
        Text(
            pluralStringResource(kind.look.count, day.count, day.count),
            size = 14.sp, color = LocalColors.current.muted,
        )
    }
}

/** One large photo with the next ones in columns of two beside it. */
@Composable
private fun PhotoFeature(items: List<MediaItem>, onView: (Viewed) -> Unit) {
    val pairs = items.drop(1).chunked(2)
    val columns = pairs.size + 2
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val cell = (maxWidth - Gap * (columns - 1)) / columns
        Row(Modifier.height(cell * 2 + Gap), horizontalArrangement = Arrangement.spacedBy(Gap)) {
            Cell(items.first(), onView, Modifier.weight((cell * 2 + Gap).value).fillMaxHeight(), large = true)
            pairs.forEach { pair ->
                Column(Modifier.weight(cell.value), verticalArrangement = Arrangement.spacedBy(Gap)) {
                    pair.forEach { Cell(it, onView, Modifier.weight(1f).fillMaxWidth()) }
                }
            }
        }
    }
}

@Composable
private fun CellRow(items: List<MediaItem>, columns: Int, ratio: Float, onView: (Viewed) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(Gap)) {
        items.forEach { Cell(it, onView, Modifier.weight(1f).aspectRatio(ratio)) }
        repeat(columns - items.size) { Spacer(Modifier.weight(1f)) }
    }
}

@Composable
private fun Cell(item: MediaItem, onView: (Viewed) -> Unit, modifier: Modifier, large: Boolean = false) {
    val thumbnails = LocalThumbnails.current
    val touch = rememberTouch()
    val time = timeOf(item.takenAt)
    val length = DateUtils.formatElapsedTime(item.durationMillis / 1000).removePrefix("0")
    val description = when (item.kind) {
        MediaKind.PHOTO -> stringResource(R.string.photo_taken, time)
        MediaKind.VIDEO -> stringResource(R.string.video_taken, time, length)
    }
    Box(
        modifier
            .touchable(touch) { onView(Viewed(item.uri, item.kind, item.takenAt)) }
            .shrinks(touch, by = 4.dp)
            .background(LocalColors.current.surface)
            .semantics { contentDescription = description },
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
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(7.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(PhotoLabel)
                    .padding(horizontal = 9.dp, vertical = 3.dp),
            ) { Text(length, size = 12.5.sp, weight = FontWeight.Bold, color = Color.White) }
        }
    }
}

/** Labels lie on photos, so they look the same in light and dark. */
private val PhotoLabel = Color(0xFF121417)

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

@Composable
private fun ImportKey(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val tone = LocalColors.current.inkTone
    Key(
        onClick,
        modifier
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
            .padding(16.dp)
            .heightIn(min = 56.dp),
        tone, depth = RaisedDepth,
    ) {
        Row(
            Modifier.padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(R.drawable.ic_upload_simple, size = 20.dp, color = tone.content)
            Text(stringResource(R.string.library_import), size = 16.5.sp, weight = FontWeight.Bold, color = tone.content)
        }
    }
}

/** Without access the app still works, one picked file at a time. */
@Composable
private fun Disconnected(kind: MediaKind, request: LibraryRequest, onImport: () -> Unit, onPicked: (Uri?) -> Unit) {
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia(), onPicked)
    Column(
        Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .verticalScroll(rememberScrollState()),
    ) {
        Title(kind)
        EmptyPlaces()
        Column(Modifier.padding(horizontal = SideSpace).padding(top = 22.dp, bottom = 24.dp)) {
            Text(
                stringResource(R.string.library_denied),
                Modifier.semantics { heading() },
                size = 22.sp, weight = FontWeight.ExtraBold,
            )
            Text(
                stringResource(kind.look.deniedDetail),
                Modifier.padding(top = 4.dp, bottom = 20.dp),
                size = 15.5.sp, color = LocalColors.current.muted,
            )
            MainKey(stringResource(kind.look.pickOne), { picker.launch(PickVisualMediaRequest(kind.look.picker)) })
            TextKey(
                stringResource(R.string.library_open_file),
                onImport,
                Modifier.padding(top = 12.dp, bottom = 22.dp).fillMaxWidth(),
                R.drawable.ic_folder_open,
                minHeight = 54.dp,
            )
            Divider()
            if (request.blocked) {
                val steps = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    R.string.library_settings_detail
                } else {
                    R.string.library_settings_detail_old
                }
                LinkRow(
                    R.drawable.ic_gear_six,
                    stringResource(R.string.library_settings),
                    stringResource(steps),
                    onClick = context::openAppSettings,
                )
            } else {
                LinkRow(
                    R.drawable.ic_images,
                    stringResource(R.string.library_connect),
                    stringResource(R.string.library_connect_detail),
                    onClick = request.ask,
                )
            }
        }
    }
}

/** The places photos will fill, laid out like the real ones. */
@Composable
private fun EmptyPlaces() {
    val surface = LocalColors.current.surface
    Row(Modifier.fillMaxWidth().height(218.dp), horizontalArrangement = Arrangement.spacedBy(Gap)) {
        Box(Modifier.weight(2f).fillMaxHeight().background(surface), contentAlignment = Alignment.Center) {
            Icon(R.drawable.ic_images, size = 44.dp, color = LocalColors.current.muted)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Gap)) {
            repeat(2) { Spacer(Modifier.weight(1f).fillMaxWidth().background(surface)) }
        }
    }
}

/** Days since 1970 where the phone is. */
private fun epochDay(millis: Long): Long =
    (millis + TimeZone.getDefault().getOffset(millis)).floorDiv(DateUtils.DAY_IN_MILLIS)

private val Configuration.language: Locale get() = ConfigurationCompat.getLocales(this)[0] ?: Locale.getDefault()

@Composable
private fun dayName(epochDay: Long, today: Long): String = when (epochDay) {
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
        SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, "MMMMd$hours"), locale).format(Date(millis))
    }
}

