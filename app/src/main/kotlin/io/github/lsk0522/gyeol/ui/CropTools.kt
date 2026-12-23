package io.github.lsk0522.gyeol.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.edit.Crop
import io.github.lsk0522.gyeol.core.edit.CropRatio
import io.github.lsk0522.gyeol.core.edit.FrameHandle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Where the whole turned photo lies in the view so that the part to keep fills the middle. */
internal fun Crop.areaIn(view: Size, rim: Float, photoWidth: Int, photoHeight: Int): Rect {
    val (w, h) = turnedSize(photoWidth, photoHeight)
    val scale = minOf(
        (view.width - 2 * rim).coerceAtLeast(1f) / (w * width),
        (view.height - 2 * rim).coerceAtLeast(1f) / (h * height),
    )
    val size = Size(w * scale, h * scale)
    val middle = Offset(view.width / 2 - x * size.width, view.height / 2 - y * size.height)
    return Rect(middle - Offset(size.width / 2, size.height / 2), size)
}

/** Where the part to keep lies when the whole photo lies in [area]. */
internal fun Crop.frameIn(area: Rect): Rect {
    val middle = area.center + Offset(x * area.width, y * area.height)
    val half = Offset(width * area.width / 2, height * area.height / 2)
    return Rect(middle - half, middle + half)
}

/** Keeps the photo still while a side is dragged, then lets it glide back to the middle. */
@Stable
class CropView(private val scope: CoroutineScope) {
    private var held by mutableStateOf<Rect?>(null)
    private val glide = Animatable(1f)
    private var gliding: Job? = null

    fun area(centered: Rect): Rect {
        val from = held ?: return centered
        return Rect(
            lerp(from.topLeft, centered.topLeft, glide.value),
            lerp(from.bottomRight, centered.bottomRight, glide.value),
        )
    }

    suspend fun hold(area: Rect) {
        gliding?.cancel()
        held = area
        glide.snapTo(0f)
    }

    fun release() {
        gliding = scope.launch {
            glide.animateTo(1f, tween(260))
            held = null
        }
    }
}

/** The frame over the photo. Its corners and sides change it; inside it, the photo moves. */
@Composable
fun CropFrame(
    crop: Crop,
    area: Rect,
    view: CropView,
    scope: CoroutineScope,
    photoWidth: Int,
    photoHeight: Int,
    surroundings: Color,
    onChange: (Crop) -> Unit,
    onDone: () -> Unit,
) {
    val haptics = rememberHaptics()
    val nowCrop by rememberUpdatedState(crop)
    val nowArea by rememberUpdatedState(area)
    val change by rememberUpdatedState(onChange)
    val done by rememberUpdatedState(onDone)
    val description = stringResource(R.string.crop_frame)
    Canvas(
        Modifier
            .fillMaxSize()
            .clipToBounds()
            .semantics { contentDescription = description }
            .pointerInput(photoWidth, photoHeight) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val frame = nowCrop.frameIn(nowArea)
                    val reach = 28.dp.toPx()
                    val near = frame.inflate(reach)
                    if (!near.contains(down.position)) return@awaitEachGesture
                    // Small frames keep some room in the middle for moving.
                    val edge = minOf(reach, frame.minDimension / 4)
                    fun side(at: Float, low: Float, high: Float) =
                        if (at < low + edge) -1 else if (at > high - edge) 1 else 0
                    val handle = FrameHandle(
                        side(down.position.x, frame.left, frame.right), side(down.position.y, frame.top, frame.bottom),
                    )
                    down.consume()
                    haptics.grab()
                    val startCrop = nowCrop
                    val startArea = nowArea
                    val resizes = handle != FrameHandle(0, 0)
                    if (resizes) scope.launch { view.hold(startArea) }
                    var way = Offset.Zero
                    drag(down.id) {
                        it.consume()
                        way += it.position - it.previousPosition
                        val dx = way.x / startArea.width
                        val dy = way.y / startArea.height
                        change(
                            if (resizes) startCrop.resized(handle, dx, dy, photoWidth, photoHeight)
                            else startCrop.moved(-dx, -dy, photoWidth, photoHeight),
                        )
                    }
                    haptics.drop()
                    if (resizes) view.release()
                    done()
                }
            },
    ) {
        val frame = crop.frameIn(area)
        val shade = surroundings.copy(alpha = 0.62f)
        drawRect(shade, Offset.Zero, Size(size.width, frame.top))
        drawRect(shade, Offset(0f, frame.bottom), Size(size.width, size.height - frame.bottom))
        drawRect(shade, Offset(0f, frame.top), Size(frame.left, frame.height))
        drawRect(shade, Offset(frame.right, frame.top), Size(size.width - frame.right, frame.height))
        for (part in 1..2) {
            val x = frame.left + frame.width * part / 3
            val y = frame.top + frame.height * part / 3
            drawLine(Color.White, Offset(x, frame.top), Offset(x, frame.bottom), 1.dp.toPx(), alpha = 0.55f)
            drawLine(Color.White, Offset(frame.left, y), Offset(frame.right, y), 1.dp.toPx(), alpha = 0.55f)
        }
        // A dark line outside the white one, so the frame shows on a white photo too.
        drawRect(Color.Black, frame.topLeft - Offset(1.dp.toPx(), 1.dp.toPx()), Size(frame.width + 2.dp.toPx(), frame.height + 2.dp.toPx()), 0.25f, Stroke(1.dp.toPx()))
        drawRect(Color.White, frame.topLeft, frame.size, style = Stroke(1.5.dp.toPx()))
        val long = minOf(22.dp.toPx(), frame.minDimension / 3)
        val thick = 4.dp.toPx()
        for (right in listOf(false, true)) for (bottom in listOf(false, true)) {
            val x = if (right) frame.right else frame.left - thick
            val y = if (bottom) frame.bottom else frame.top - thick
            drawRect(Color.White, Offset(if (right) x + thick - long else x, y), Size(long, thick))
            drawRect(Color.White, Offset(x, if (bottom) y + thick - long else y), Size(thick, long))
        }
    }
}

/** The shapes offered. Pressing the chosen one again lays it on its side. */
val OfferedRatios = listOf(
    CropRatio.FREE, CropRatio.ORIGINAL, CropRatio.SQUARE, CropRatio.FOUR_FIVE, CropRatio.THREE_FOUR, CropRatio.SIXTEEN_NINE,
)

@Composable
fun ratioName(ratio: CropRatio): String = when (ratio) {
    CropRatio.FREE -> stringResource(R.string.crop_free)
    CropRatio.ORIGINAL -> stringResource(R.string.crop_original)
    else -> ratio.id
}

@Composable
fun CropPanel(crop: Crop, photoWidth: Int, photoHeight: Int, onChange: (Crop) -> Unit, onDone: () -> Unit) {
    fun apply(crop: Crop) {
        onChange(crop)
        onDone()
    }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        AngleRuler(crop.angle, { onChange(crop.straightened(it, photoWidth, photoHeight)) }, onDone)
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            Tool(R.drawable.ic_arrow_counter_clockwise, stringResource(R.string.crop_left)) { apply(crop.turned(right = false)) }
            Tool(R.drawable.ic_arrow_clockwise, stringResource(R.string.crop_right)) { apply(crop.turned(right = true)) }
            Tool(R.drawable.ic_flip_horizontal, stringResource(R.string.crop_mirror)) { apply(crop.mirroredSideways()) }
            Tool(R.drawable.ic_flip_vertical, stringResource(R.string.crop_upside_down)) { apply(crop.mirroredUpDown()) }
        }
    }
}

@Composable
private fun Tool(@DrawableRes icon: Int, name: String, onClick: () -> Unit) {
    val tint = LocalColors.current.tint
    BareKey(onClick) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Icon(icon, size = 28.dp, color = tint)
            Text(name, size = 13.5.sp, color = tint, align = TextAlign.Center)
        }
    }
}

/** A scale that slides under a mark. */
@Composable
private fun AngleRuler(angle: Int, onChange: (Int) -> Unit, onDone: () -> Unit) {
    val colors = LocalColors.current
    val haptics = rememberHaptics()
    val now by rememberUpdatedState(angle)
    val change by rememberUpdatedState(onChange)
    val done by rememberUpdatedState(onDone)
    val description = stringResource(R.string.crop_angle)
    val shown = if (angle == 0) "0°" else String.format(Locale.ROOT, "%+.1f°", angle / 10f)
    Text(shown, Modifier.padding(top = 4.dp), size = 17.sp, weight = FontWeight.SemiBold, color = colors.tint)
    Spacer(
        Modifier
            .fillMaxWidth()
            .height(48.dp)
            .semantics {
                contentDescription = description
                progressBarRangeInfo =
                    ProgressBarRangeInfo(angle / 10f, -Crop.MAX_ANGLE / 10f..Crop.MAX_ANGLE / 10f)
                setProgress {
                    change((it * 10).roundToInt().coerceIn(-Crop.MAX_ANGLE, Crop.MAX_ANGLE))
                    done()
                    true
                }
            }
            .pointerInput(Unit) {
                val perDegree = DegreeSpace.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val start = awaitHorizontalTouchSlopOrCancellation(down.id) { event, _ -> event.consume() }
                        ?: return@awaitEachGesture
                    haptics.grab()
                    var exact = now.toFloat()
                    horizontalDrag(start.id) {
                        // The scale follows the finger, so the mark moves the other way along it.
                        exact = (exact - (it.position.x - it.previousPosition.x) / perDegree * 10)
                            .coerceIn(-Crop.MAX_ANGLE.toFloat(), Crop.MAX_ANGLE.toFloat())
                        val next = exact.roundToInt().let { angle -> if (abs(angle) <= 2) 0 else angle }
                        if (next / 10 != now / 10 || next == 0 && now != 0) haptics.tick()
                        if (next != now) change(next)
                        it.consume()
                    }
                    haptics.drop()
                    done()
                }
            }
            .clipToBounds()
            .drawBehind {
                val perDegree = DegreeSpace.toPx()
                val middle = Offset(size.width / 2, size.height / 2)
                for (degree in -Crop.MAX_ANGLE / 10..Crop.MAX_ANGLE / 10) {
                    val x = middle.x + (degree - angle / 10f) * perDegree
                    if (x < 0 || x > size.width) continue
                    val large = degree % 5 == 0
                    val height = if (large) 22.dp.toPx() else 12.dp.toPx()
                    val width = if (large) 1.5.dp.toPx() else 1.dp.toPx()
                    // Fades towards both ends.
                    val fade = 1 - abs(x - middle.x) / middle.x * 0.7f
                    drawRect(colors.muted, Offset(x - width / 2, middle.y - height / 2), Size(width, height), fade)
                }
                val mark = Size(3.dp.toPx(), 34.dp.toPx())
                drawRoundRect(
                    colors.tint, middle - Offset(mark.width / 2, mark.height / 2), mark, CornerRadius(mark.width / 2),
                )
            },
    )
}

private val DegreeSpace = 9.dp
