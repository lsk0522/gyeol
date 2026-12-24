package io.github.lsk0522.gyeol.ui

import android.graphics.Bitmap
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.video.ClipSound
import io.github.lsk0522.gyeol.core.video.VideoEdits
import io.github.lsk0522.gyeol.video.VideoSession
import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt

/** Everything that only a video has. */
@Composable
internal fun VideoPanelContent(session: VideoSession, video: VideoEdits, panel: Panel, onAdd: () -> Unit) {
    when (panel) {
        Panel.TRIM -> TrimPanel(session, video)
        Panel.SPEED -> SpeedPanel(session, video)
        Panel.ORDER -> OrderPanel(session, video, onAdd)
        Panel.SOUND -> SoundPanel(session, video)
        else -> Unit
    }
}

/** What [panel] looks like for the clip that is seen when nothing was done to it, or null when there is nothing to take back. */
internal fun VideoEdits.reset(panel: Panel, clip: Int): VideoEdits? = when (panel) {
    Panel.TRIM -> trim(clip, from = 0).trim(clip, to = sources[clips[clip].source].length)
    Panel.SPEED -> withSpeed(clip, 100)
    Panel.SOUND -> withSound(clip, ClipSound())
    else -> this
}.takeIf { it != this }

@Composable
private fun TrimPanel(session: VideoSession, video: VideoEdits) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp)) {
        BigKey(R.drawable.ic_align_left_simple, R.string.video_from_here) { session.trimHere(atStart = true) }
        BigKey(R.drawable.ic_align_right_simple, R.string.video_to_here) { session.trimHere(atStart = false) }
        BigKey(R.drawable.ic_copy, R.string.video_duplicate) { session.apply(video.duplicate(session.clip)) }
        BigKey(R.drawable.ic_trash, R.string.video_remove, enabled = video.canRemove) {
            val clip = session.clip
            val next = video.remove(clip)
            session.apply(next, next.starts.getOrElse(clip) { next.starts.last() })
        }
    }
    PanelNote(stringResource(if (video.canRemove) R.string.video_trim_note else R.string.video_trim_note_single))
}

@Composable
private fun RowScope.BigKey(
    @DrawableRes icon: Int, @StringRes name: Int, enabled: Boolean = true, onClick: () -> Unit,
) = BareKey(onClick, Modifier.weight(1f), enabled) {
    Column(Modifier.padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, size = 28.dp, color = LocalColors.current.tint)
        Text(
            stringResource(name), Modifier.padding(top = 4.dp),
            size = 13.5.sp, color = LocalColors.current.tint, align = TextAlign.Center, maxLines = 1,
        )
    }
}

private val UsualSpeeds = listOf(25, 50, 100, 150, 200, 400)

/** Such as "0.5×". */
internal fun speedName(percent: Int): String =
    String.format(Locale.ROOT, "%.2f", percent / 100f).trimEnd('0').trimEnd('.') + "×"

/** Half and double speed are equally far from the usual one, on both sides of the middle. */
private fun speedToPlace(percent: Int) = (ln(percent / 100f) / ln(4f) * 100).roundToInt()

private fun placeToSpeed(place: Int): Int = (exp(place / 100f * ln(4f)) * 100).roundToInt().let { exact ->
    // Close to one of the usual ones, that one is meant.
    UsualSpeeds.find { abs(speedToPlace(it) - place) <= 2 } ?: (exact / 5f).roundToInt() * 5
}

@Composable
private fun SpeedPanel(session: VideoSession, video: VideoEdits) = Padded {
    val speed = video.clips[session.clip].speed
    BarTextScale {
        Box(Modifier.padding(top = 6.dp, bottom = 4.dp)) {
            Segments(UsualSpeeds, speed, { speedName(it) }, fills = true) {
                session.commit()
                session.changeSpeed(it)
                session.commit()
            }
        }
    }
    ValueSlider(
        stringResource(R.string.panel_speed), speedToPlace(speed), -100..100, 0, speedName(speed),
        { session.changeSpeed(placeToSpeed(it)) }, session::commit,
    )
    Text(
        stringResource(R.string.video_speed_note), Modifier.padding(top = 6.dp),
        size = 15.sp, color = LocalColors.current.muted,
    )
}

@Composable
private fun SoundPanel(session: VideoSession, video: VideoEdits) {
    val clip = session.clip
    if (!video.sources[video.clips[clip].source].hasSound) return PanelNote(stringResource(R.string.video_no_sound))
    val sound = video.clips[clip].sound
    fun change(next: ClipSound) = session.change(video.withSound(clip, next))
    SwitchLine(stringResource(R.string.video_mute), sound.isMuted, { session.apply(video.withSound(clip, sound.copy(isMuted = it))) })
    if (sound.isMuted) return
    Padded {
        ValueSlider(
            stringResource(R.string.video_volume), sound.volume, 0..ClipSound.MAX_VOLUME, 100, "${sound.volume}",
            { change(sound.copy(volume = it)) }, session::commit, origin = 0,
        )
        ValueSlider(
            stringResource(R.string.video_wind), sound.wind, 0..100, 0, "${sound.wind}",
            { change(sound.copy(wind = it)) }, session::commit,
        )
        Fade(R.string.video_fade_in, sound.fadeIn, { change(sound.copy(fadeIn = it)) }, session::commit)
        Fade(R.string.video_fade_out, sound.fadeOut, { change(sound.copy(fadeOut = it)) }, session::commit)
    }
}

@Composable
private fun Fade(@StringRes name: Int, tenths: Int, onChange: (Int) -> Unit, onDone: () -> Unit) = ValueSlider(
    stringResource(name), tenths, 0..ClipSound.MAX_FADE, 0,
    stringResource(R.string.video_seconds, if (tenths == 0) "0" else String.format(Locale.ROOT, "%.1f", tenths / 10f)),
    onChange, onDone,
)

private val ChipWidth = 92.dp
private val ChipSpace = 8.dp

/** The clips to put in another order, and a key for more of them. */
@Composable
private fun OrderPanel(session: VideoSession, video: VideoEdits, onAdd: () -> Unit) {
    val haptics = rememberHaptics()
    var dragged by remember { mutableIntStateOf(-1) }
    var distance by remember { mutableFloatStateOf(0f) }
    val latest by rememberUpdatedState(video)
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = SideSpace, vertical = 8.dp).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(ChipSpace),
    ) {
        video.clips.forEachIndexed { i, clip ->
            val source = video.sources[clip.source]
            val picture by produceState<Bitmap?>(null, source.uri, clip.from) { value = session.videos.strips.frame(source, clip.from) }
            val name = stringResource(R.string.video_piece, i + 1)
            val before = stringResource(R.string.video_move_before)
            val after = stringResource(R.string.video_move_after)
            // While one is dragged, those that it has passed make room.
            val step = (ChipWidth + ChipSpace)
            Chip(
                picture, clock((clip.length / 1000).toInt()), on = i == session.clip,
                Modifier
                    .zIndex(if (i == dragged) 1f else 0f)
                    .graphicsLayer {
                        val from = dragged
                        val to = from + (distance / step.toPx()).roundToInt()
                        translationX = when {
                            from < 0 -> 0f
                            i == from -> distance
                            i in (from + 1)..to -> -step.toPx()
                            i in to..<from -> step.toPx()
                            else -> 0f
                        }
                        alpha = if (i == from) 0.85f else 1f
                    }
                    .semantics {
                        contentDescription = name
                        customActions = listOfNotNull(
                            CustomAccessibilityAction(before) { session.move(i, i - 1); true }.takeIf { i > 0 },
                            CustomAccessibilityAction(after) { session.move(i, i + 1); true }.takeIf { i < video.clips.lastIndex },
                        )
                    }
                    .pointerInput(i) {
                        fun target() = (i + (distance / step.toPx()).roundToInt()).coerceIn(latest.clips.indices)
                        detectDragGesturesAfterLongPress(
                            onDragStart = {
                                haptics.grab()
                                session.player?.pause()
                                distance = 0f
                                dragged = i
                            },
                            onDragEnd = {
                                haptics.drop()
                                val to = target()
                                dragged = -1
                                if (to != i) session.move(i, to)
                            },
                            onDragCancel = { dragged = -1 },
                        ) { change, amount ->
                            change.consume()
                            val was = target()
                            distance = (distance + amount.x).coerceIn(-i * step.toPx(), (latest.clips.lastIndex - i) * step.toPx())
                            if (target() != was) haptics.step()
                        }
                    },
            ) { session.player?.seek(video.starts[i]) }
        }
        val touch = rememberTouch()
        Column(
            Modifier.width(ChipWidth).touchable(touch, enabled = !session.isAdding, onClick = onAdd).shrinks(touch, by = 3.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier.size(ChipWidth, 66.dp).clip(RoundedCornerShape(8.dp)).background(LocalColors.current.field).pressShade(touch),
                Alignment.Center,
            ) { Icon(R.drawable.ic_plus, size = 28.dp, color = LocalColors.current.tint) }
            Text(
                stringResource(if (session.isAdding) R.string.video_adding else R.string.video_add), Modifier.padding(top = 4.dp),
                size = 12.5.sp, color = LocalColors.current.tint, maxLines = 1,
            )
        }
    }
    PanelNote(stringResource(if (session.couldNotAdd) R.string.video_not_added else R.string.video_order_note))
}

@Composable
private fun Chip(picture: Bitmap?, name: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = LocalColors.current
    val touch = rememberTouch()
    val shape = RoundedCornerShape(8.dp)
    Column(
        modifier.selectable(on, touch.interaction, null, role = Role.RadioButton, onClick = onClick).shrinks(touch, by = 3.dp).width(ChipWidth),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val ring = if (on) Modifier.border(2.dp, colors.tint, shape).padding(4.dp).clip(RoundedCornerShape(5.dp)) else Modifier.clip(shape)
        Box(Modifier.size(ChipWidth, 66.dp).then(ring).pressOver(touch)) { Thumb(picture, Modifier.fillMaxSize()) }
        Text(
            name, Modifier.padding(top = 4.dp).height(18.dp),
            size = 12.5.sp, weight = if (on) FontWeight.SemiBold else FontWeight.Normal,
            color = if (on) colors.tint else colors.muted, maxLines = 1,
        )
    }
}
