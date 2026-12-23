package io.github.lsk0522.gyeol.ui

import android.app.ActivityManager
import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import android.text.format.DateUtils
import android.util.Log
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.MediaKind
import io.github.lsk0522.gyeol.library.loadPhoto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private const val MAX_ZOOM = 8f
private const val DOUBLE_TAP_ZOOM = 2.5f

/** Longest side in pixels. Enough to zoom in on, and small enough for any phone to draw. */
private const val SHARP_EDGE = 4096
private const val SHARP_EDGE_LOW_MEMORY = 2048

/** Read first, because it is ready much sooner. */
private const val QUICK_EDGE = 1024

/** @property takenAt null for a file that was picked, which shows its name instead */
data class Viewed(val uri: Uri, val kind: MediaKind, val takenAt: Long? = null) {
    companion object {
        val Saver: Saver<Viewed?, Any> = listSaver(
            save = { viewed -> viewed?.let { listOf(it.uri.toString(), it.kind.name, it.takenAt) }.orEmpty() },
            restore = { (uri, kind, takenAt) ->
                Viewed((uri as String).toUri(), MediaKind.valueOf(kind as String), takenAt as Long?)
            },
        )
    }
}

/** One photo or video on the whole screen. The correction buttons wait for the features behind them. */
@Composable
fun ViewerScreen(viewed: Viewed, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    Column(
        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 8.dp, end = SideSpace),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BareKey(onBack) { Icon(R.drawable.ic_arrow_left, description = stringResource(R.string.back)) }
            Text(
                viewed.takenAt?.let { timeOf(it) } ?: fileName(viewed.uri),
                Modifier.weight(1f).semantics { heading() },
                size = 19.sp, weight = FontWeight.Bold, maxLines = 2,
            )
        }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            when (viewed.kind) {
                MediaKind.PHOTO -> Photo(viewed.uri)
                MediaKind.VIDEO -> Video(viewed.uri)
            }
        }
        Column(
            Modifier.widthIn(max = 600.dp).padding(horizontal = SideSpace).padding(top = 12.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TextKey(
                    stringResource(R.string.viewer_auto), {}, Modifier.weight(1f),
                    R.drawable.ic_magic_wand, enabled = false, minHeight = 54.dp,
                )
                TextKey(
                    stringResource(R.string.viewer_manual), {}, Modifier.weight(1f),
                    R.drawable.ic_sliders_horizontal, enabled = false, minHeight = 54.dp,
                )
            }
            Text(stringResource(R.string.viewer_soon), size = 14.sp, color = LocalColors.current.muted)
        }
    }
}

private sealed interface Loading {
    data object Busy : Loading
    data object Failed : Loading
    data class Done(val photo: Bitmap) : Loading
}

@Composable
private fun Photo(uri: Uri) {
    val context = LocalContext.current
    val state by produceState<Loading>(Loading.Busy, uri) {
        val quick = context.contentResolver.loadPhoto(uri, QUICK_EDGE)
        value = if (quick == null) Loading.Failed else Loading.Done(quick)
        // A photo smaller than asked for is already as sharp as it gets.
        if (quick != null && maxOf(quick.width, quick.height) >= QUICK_EDGE) {
            context.contentResolver.loadPhoto(uri, context.sharpEdge)?.let { value = Loading.Done(it) }
        }
    }
    when (val now = state) {
        Loading.Busy -> Unit
        Loading.Failed -> Failed()
        is Loading.Done -> Zoomable(now.photo)
    }
}

private val Context.sharpEdge: Int
    get() {
        val memory = getSystemService(ActivityManager::class.java)
        return if (memory.isLowRamDevice) SHARP_EDGE_LOW_MEMORY else SHARP_EDGE
    }

@Composable
private fun Failed() = Text(stringResource(R.string.viewer_failed), color = LocalColors.current.muted)

/** Two fingers zoom and move the photo. A double tap zooms in on that place, or back out. */
@Composable
private fun Zoomable(photo: Bitmap) {
    var zoom by remember { mutableFloatStateOf(1f) }
    var shift by remember { mutableStateOf(Offset.Zero) }
    val shape = rememberUpdatedState(IntSize(photo.width, photo.height))

    /** Zooms around [center], and keeps the photo from leaving the screen. */
    fun change(view: Size, center: Offset, to: Float, pan: Offset = Offset.Zero) {
        val next = to.coerceIn(1f, MAX_ZOOM)
        val fromMiddle = center - Offset(view.width / 2, view.height / 2)
        val moved = fromMiddle - (fromMiddle - shift) * (next / zoom) + pan
        val room = roomToMove(shape.value.toSize(), view, next)
        shift = Offset(moved.x.coerceIn(-room.x, room.x), moved.y.coerceIn(-room.y, room.y))
        zoom = next
    }

    val description = stringResource(R.string.viewer_photo)
    Image(
        photo.asImageBitmap(),
        description,
        Modifier
            .fillMaxSize()
            .clipToBounds()
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = { change(size.toSize(), it, if (zoom > 1f) 1f else DOUBLE_TAP_ZOOM) },
                )
            }
            .pointerInput(Unit) {
                detectTransformGestures { center, pan, by, _ -> change(size.toSize(), center, zoom * by, pan) }
            }
            .graphicsLayer {
                scaleX = zoom
                scaleY = zoom
                translationX = shift.x
                translationY = shift.y
            },
        contentScale = ContentScale.Fit,
    )
}

/** How far a photo that fits in [view] can move from the middle, each way, once zoomed. */
internal fun roomToMove(photo: Size, view: Size, zoom: Float): Offset {
    val fit = minOf(view.width / photo.width, view.height / photo.height)
    return Offset(
        ((photo.width * fit * zoom - view.width) / 2).coerceAtLeast(0f),
        ((photo.height * fit * zoom - view.height) / 2).coerceAtLeast(0f),
    )
}

@Composable
private fun Video(uri: Uri) {
    var view by remember { mutableStateOf<VideoView?>(null) }
    var failed by remember { mutableStateOf(false) }
    var ratio by remember { mutableFloatStateOf(0f) }
    var length by remember { mutableIntStateOf(0) }
    var position by rememberSaveable { mutableIntStateOf(0) }
    var playing by rememberSaveable { mutableStateOf(true) }

    fun play(on: Boolean) {
        playing = on
        view?.run { if (on) start() else pause() }
    }
    fun seek(to: Int) {
        position = to
        view?.seekTo(to)
    }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { if (playing) play(false) }
    LaunchedEffect(playing, length) {
        while (playing && length > 0) {
            view?.let { if (it.isPlaying) position = it.currentPosition }
            delay(100)
        }
    }

    if (failed) return Failed()
    Column(Modifier.fillMaxSize()) {
        Box(
            Modifier.weight(1f).fillMaxWidth().clickable(null, null) { play(!playing) },
            contentAlignment = Alignment.Center,
        ) {
            AndroidView(
                factory = { context ->
                    VideoView(context).apply {
                        setOnPreparedListener { player ->
                            if (player.videoHeight > 0) ratio = player.videoWidth.toFloat() / player.videoHeight
                            length = player.duration
                            // Also shows the first picture of a video that is not playing.
                            seekTo(position.coerceAtLeast(1))
                            if (playing) start()
                        }
                        setOnCompletionListener {
                            playing = false
                            position = 0
                            seekTo(1)
                        }
                        setOnErrorListener { _, what, extra ->
                            Log.w("Gyeol", "Could not play the video: $what, $extra")
                            failed = true
                            true
                        }
                        setVideoURI(uri)
                        view = this
                    }
                },
                modifier = if (ratio > 0f) Modifier.aspectRatio(ratio) else Modifier.fillMaxSize(),
                onRelease = { it.stopPlayback() },
            )
        }
        Row(
            Modifier.fillMaxWidth().padding(start = 8.dp, end = SideSpace),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BareKey({ play(!playing) }) {
                Icon(
                    if (playing) R.drawable.ic_pause_fill else R.drawable.ic_play_fill,
                    description = stringResource(if (playing) R.string.viewer_pause else R.string.viewer_play),
                )
            }
            SeekBar(position, length, ::seek, Modifier.weight(1f))
            Text("${clock(position)} / ${clock(length)}", size = 14.sp, color = LocalColors.current.muted)
        }
    }
}

/** Such as "0:12". */
private fun clock(millis: Int): String = DateUtils.formatElapsedTime(millis / 1000L).removePrefix("0")

@Composable
private fun SeekBar(position: Int, length: Int, onSeek: (Int) -> Unit, modifier: Modifier) {
    val colors = LocalColors.current
    val haptics = rememberHaptics()
    val description = stringResource(R.string.viewer_position)
    val end = length.coerceAtLeast(1)
    val seek by rememberUpdatedState(onSeek)
    Spacer(
        modifier
            .height(48.dp)
            .semantics {
                contentDescription = description
                progressBarRangeInfo = ProgressBarRangeInfo(position.toFloat(), 0f..end.toFloat())
                setProgress { seek(it.toInt().coerceIn(0, end)); true }
            }
            .pointerInput(end) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    haptics.grab()
                    val to = { x: Float -> seek((x / size.width * end).toInt().coerceIn(0, end)) }
                    to(down.position.x)
                    horizontalDrag(down.id) {
                        it.consume()
                        to(it.position.x)
                    }
                    haptics.drop()
                }
            }
            .drawBehind {
                val bar = Size(size.width, 4.dp.toPx())
                val top = Offset(0f, (size.height - bar.height) / 2)
                val done = size.width * position / end
                drawRoundRect(colors.line, top, bar, CornerRadius(bar.height))
                drawRoundRect(colors.ink, top, Size(done, bar.height), CornerRadius(bar.height))
                drawCircle(colors.ink, 8.dp.toPx(), Offset(done, size.height / 2))
            },
    )
}

@Composable
private fun fileName(uri: Uri): String {
    val resolver = LocalContext.current.contentResolver
    val name by produceState("", uri) { value = withContext(Dispatchers.IO) { resolver.nameOf(uri) }.orEmpty() }
    return name
}

private fun ContentResolver.nameOf(uri: Uri): String? = try {
    query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { if (it.moveToFirst()) it.getString(0) else null }
} catch (e: SecurityException) {
    Log.w("Gyeol", "No longer allowed to read the name of $uri", e)
    null
}
