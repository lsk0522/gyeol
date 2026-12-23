package io.github.lsk0522.gyeol.ui

import android.graphics.Bitmap
import android.media.MediaCodecList
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.video.ExportOptions
import io.github.lsk0522.gyeol.core.video.VideoFormat
import io.github.lsk0522.gyeol.core.video.VideoQuality
import io.github.lsk0522.gyeol.core.video.VideoRate
import io.github.lsk0522.gyeol.core.video.VideoSize
import io.github.lsk0522.gyeol.video.VideoProblem
import io.github.lsk0522.gyeol.video.VideoSaver
import io.github.lsk0522.gyeol.video.VideoSaving
import io.github.lsk0522.gyeol.video.VideoSession
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val PICTURE_EDGE = 1000

/** Whether this phone has something that writes [format]. */
private fun canWrite(format: VideoFormat) = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { codec ->
    codec.isEncoder && codec.supportedTypes.any { it.equals(format.mimeType, ignoreCase = true) }
}

/** How the edited video is saved or handed on. */
@Composable
internal fun VideoSaveScreen(session: VideoSession, chosen: ExportOptions, onBack: () -> Unit, onOptions: (ExportOptions) -> Unit) {
    BackHandler(onBack = onBack)
    val formats by produceState(VideoFormat.entries.toList()) {
        value = withContext(Dispatchers.Default) { VideoFormat.entries.filter(::canWrite) }.ifEmpty { listOf(VideoFormat.H264) }
    }
    val options = if (chosen.format in formats) chosen else chosen.copy(format = formats.first())
    val saving by session.videos.saver.now.collectAsState()
    val hasPlace by produceState<Boolean?>(null, session) { value = session.hasPlace() }
    val request = rememberSaveRequest(session.takenAt != null && options.keepLocation, notifies = true) {
        session.save(options, shares = false)
    }
    val video = session.video ?: return
    val (width, height) = video.size
    val original = maxOf(width, height)
    val rate = video.sources[video.clips.first().source].frameRate

    Screen(stringResource(R.string.edit_save), onBack, backTo = R.string.edit_short) {
        Result(session, options)
        Group {
            // More pixels or frames than there are would only make the file larger.
            Choice(
                R.string.save_size, VideoSize.entries.filter { it == VideoSize.ORIGINAL || it.edge < original },
                options.size.takeIf { it.edge < original } ?: VideoSize.ORIGINAL, { it.shownName() }, true,
            ) { onOptions(options.copy(size = it)) }
            Divider(start = RowSpace)
            Choice(
                R.string.video_rate, VideoRate.entries.filter { it == VideoRate.ORIGINAL || it.rate < rate - 0.5f },
                options.rate.takeIf { it.rate < rate - 0.5f } ?: VideoRate.ORIGINAL,
                { if (it == VideoRate.ORIGINAL) stringResource(R.string.video_original) else "${it.rate}" }, true,
            ) { onOptions(options.copy(rate = it)) }
            Divider(start = RowSpace)
            Choice(R.string.save_quality, VideoQuality.entries, options.quality, { stringResource(it.label) }, true) {
                onOptions(options.copy(quality = it))
            }
            if (formats.size > 1) {
                Divider(start = RowSpace)
                Choice(R.string.video_format, formats, options.format, { it.shownName }, true) { onOptions(options.copy(format = it)) }
            }
        }
        GroupNote(stringResource(if (formats.size > 1) R.string.video_format_note else R.string.video_format_none))
        Spacer(Modifier.height(18.dp))
        val none = hasPlace == false
        Group {
            SwitchRow(stringResource(R.string.save_location), options.keepLocation && !none, enabled = !none) {
                onOptions(options.copy(keepLocation = it))
            }
        }
        if (video.sources.any { it.isHdr }) GroupNote(stringResource(R.string.video_hdr_note))
        Column(
            Modifier.fillMaxWidth().padding(top = 26.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp), horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (saving is VideoSaving.Working) {
                Message(stringResource(R.string.video_busy))
                MainKey(stringResource(R.string.video_busy_show), session.videos.saver::show)
            } else {
                if (request.isDenied) Message(stringResource(R.string.save_failed_permission))
                MainKey(stringResource(R.string.save_to_gallery), request.start)
                if (request.isDenied) {
                    val context = LocalContext.current
                    TextKey(stringResource(R.string.library_settings), context::openAppSettings)
                } else {
                    TextKey(stringResource(R.string.save_share), { session.save(options, shares = true) })
                }
            }
            Text(
                stringResource(R.string.video_note), Modifier.padding(top = 6.dp),
                size = 13.5.sp, color = LocalColors.current.muted, align = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun VideoSize.shownName() = when (this) {
    VideoSize.ORIGINAL -> stringResource(R.string.video_original)
    VideoSize.UHD -> "4K"
    VideoSize.FULL_HD -> "1080p"
    VideoSize.HD -> "720p"
}

private val VideoFormat.shownName: String
    get() = when (this) {
        VideoFormat.H264 -> "H.264"
        VideoFormat.H265 -> "H.265"
    }

@get:StringRes
private val VideoQuality.label: Int
    get() = when (this) {
        VideoQuality.HIGH -> R.string.save_quality_high
        VideoQuality.MEDIUM -> R.string.save_quality_medium
        VideoQuality.SMALL -> R.string.save_quality_small
    }

/** What will be saved, with its size. */
@Composable
private fun Result(session: VideoSession, options: ExportOptions) {
    val context = LocalContext.current
    val video = session.video ?: return
    val picture by produceState<Bitmap?>(null, session.photo, session.edits) { value = session.smallResult(PICTURE_EDGE) }
    val (width, height) = video.size
    val (savedWidth, savedHeight) = options.savedSize(width, height)
    val rate = video.sources[video.clips.first().source].frameRate
    val bytes = options.estimatedBytes(width, height, rate, video.length, video.hasSound)
    Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().height(200.dp), Alignment.Center) {
            picture?.let { Image(it.asImageBitmap(), stringResource(R.string.edit_photo)) }
        }
        Text(
            stringResource(
                R.string.video_result, savedWidth, savedHeight, clock((video.length / 1000).toInt()),
                Formatter.formatShortFileSize(context, bytes),
            ),
            Modifier.padding(top = 10.dp), size = 14.sp, color = LocalColors.current.muted,
        )
    }
}

@get:StringRes
private val VideoProblem.message: Int
    get() = when (this) {
        VideoProblem.UNREADABLE -> R.string.video_failed_unreadable
        VideoProblem.NOT_SUPPORTED -> R.string.video_failed_unsupported
        VideoProblem.NOT_WRITTEN -> R.string.video_failed_written
    }

/** How far saving has come, and how it ended. Leaving this screen does not stop it. */
@Composable
internal fun VideoSavingScreen(saver: VideoSaver, onDone: () -> Unit) {
    BackHandler(onBack = saver::hide)
    val now by saver.now.collectAsState()
    // What was there last stays while the screen fades.
    val saving = rememberLast(now) ?: return
    val context = LocalContext.current
    if (saving is VideoSaving.Done && saving.job.shares) {
        LaunchedEffect(saving) { context.share(saving.uri, "video/mp4") }
    }
    Column(
        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
    ) {
        TopBar(stringResource(R.string.video_title), start = { BackKey(saver::hide, R.string.back) })
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 32.dp),
            verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            saver.picture?.let {
                Image(
                    it.asImageBitmap(), null,
                    Modifier.padding(bottom = 28.dp).widthIn(max = 300.dp).heightIn(max = 260.dp).clip(RoundedCornerShape(10.dp)),
                )
            }
            Text(
                stringResource(
                    when (saving) {
                        is VideoSaving.Working -> R.string.video_saving
                        is VideoSaving.Done -> if (saving.job.shares) R.string.video_ready else R.string.video_saved
                        is VideoSaving.Ended -> if (saving.problem == null) R.string.video_stopped else R.string.video_failed
                    },
                ),
                Modifier.semantics {
                    heading()
                    liveRegion = LiveRegionMode.Polite
                },
                size = 21.sp, weight = FontWeight.Bold, align = TextAlign.Center,
            )
            if (saving is VideoSaving.Working) Bar(saving.progress) else Spacer(Modifier.height(12.dp))
            notes(saving).forEach {
                Text(it, Modifier.padding(bottom = 6.dp), size = 14.5.sp, color = LocalColors.current.muted, align = TextAlign.Center)
            }
        }
        BottomAction {
            when (saving) {
                is VideoSaving.Working -> TextKey(stringResource(R.string.batch_stop), saver::stop)
                is VideoSaving.Done -> {
                    MainKey(stringResource(R.string.auto_saved_done), onDone)
                    TextKey(stringResource(R.string.save_share), { context.share(saving.uri, "video/mp4") })
                }
                is VideoSaving.Ended -> MainKey(stringResource(R.string.back), saver::hide)
            }
        }
    }
}

@Composable
private fun notes(saving: VideoSaving): List<String> = when (saving) {
    is VideoSaving.Working -> {
        val percent = (saving.progress * 100).roundToInt()
        val left = saving.secondsLeft?.let {
            val minutes = (it / 60f).roundToInt()
            if (minutes < 1) stringResource(R.string.video_left_soon) else pluralStringResource(R.plurals.video_left_minutes, minutes, minutes)
        }
        listOf(
            if (left == null) stringResource(R.string.video_percent, percent) else stringResource(R.string.video_percent_left, percent, left),
            stringResource(R.string.video_note_background),
        )
    }
    is VideoSaving.Done -> listOfNotNull(
        saving.smaller?.let { (width, height) -> stringResource(R.string.video_smaller, width, height) },
        stringResource(R.string.video_note).takeIf { !saving.job.shares },
    )
    is VideoSaving.Ended -> listOfNotNull(saving.problem?.let { stringResource(it.message) })
}

@Composable
internal fun Bar(part: Float) {
    val colors = LocalColors.current
    Spacer(
        Modifier
            .padding(vertical = 18.dp)
            .widthIn(max = 420.dp)
            .fillMaxWidth()
            .height(4.dp)
            .semantics { progressBarRangeInfo = ProgressBarRangeInfo(part, 0f..1f) }
            .drawBehind {
                val round = CornerRadius(size.height / 2)
                drawRoundRect(colors.faint, cornerRadius = round)
                drawRoundRect(colors.tint, size = Size(size.width * part, size.height), cornerRadius = round)
            },
    )
}
