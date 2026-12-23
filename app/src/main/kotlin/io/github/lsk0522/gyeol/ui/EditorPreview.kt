package io.github.lsk0522.gyeol.ui

import android.graphics.Bitmap
import androidx.compose.foundation.AndroidEmbeddedExternalSurface
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.edit.Crop
import io.github.lsk0522.gyeol.core.edit.Histogram
import io.github.lsk0522.gyeol.core.edit.Picture
import io.github.lsk0522.gyeol.core.edit.Placement
import io.github.lsk0522.gyeol.core.edit.WhiteBalance
import io.github.lsk0522.gyeol.core.edit.placement
import io.github.lsk0522.gyeol.core.edit.placementOfAll
import io.github.lsk0522.gyeol.edit.EditorSession
import io.github.lsk0522.gyeol.edit.Look
import io.github.lsk0522.gyeol.edit.PhotoPreview
import io.github.lsk0522.gyeol.edit.Region
import io.github.lsk0522.gyeol.library.EditablePhoto
import io.github.lsk0522.gyeol.library.loadPhoto
import kotlinx.coroutines.withTimeoutOrNull

/** A finger that stays this long wants to see the original, not to tap. */
private const val HOLD_FOR_ORIGINAL = 220L

/** The photo as edited. In the crop panel, all of it with a frame around what is kept. */
@Composable
internal fun EditorPreview(
    session: EditorSession,
    panel: Panel,
    picksGrey: Boolean,
    onPicked: () -> Unit,
    onForget: () -> Unit,
    modifier: Modifier,
) {
    val colors = LocalColors.current
    val surroundings = if (colors.isDark) colors.bar else colors.page
    val photo = session.photo
    val preview = session.preview
    Box(modifier.clipToBounds().background(surroundings), contentAlignment = Alignment.Center) {
        val failed = preview?.hasFailed?.collectAsState()?.value == true
        when {
            session.isUnreadable -> Problem(R.string.viewer_failed) {
                TextKey(stringResource(R.string.edit_forget), onForget)
            }
            failed -> Problem(R.string.edit_failed)
            photo == null || preview == null -> QuickPhoto(session, surroundings)
            else -> LivePhoto(session, photo, preview, panel, picksGrey, onPicked, surroundings)
        }
    }
}

@Composable
private fun Problem(message: Int, action: @Composable () -> Unit = {}) {
    Column(
        Modifier.padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp), horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(message), color = LocalColors.current.muted, align = TextAlign.Center)
        action()
    }
}

/** The photo as it is on the phone, until the edited one can be drawn. */
@Composable
private fun QuickPhoto(session: EditorSession, surroundings: Color) {
    val resolver = LocalContext.current.contentResolver
    val quick by produceState<Bitmap?>(null, session.uri) { value = resolver.loadPhoto(session.uri, QUICK_EDGE) }
    val opening = stringResource(R.string.edit_opening)
    Box(Modifier.fillMaxSize().background(surroundings).semantics { contentDescription = opening }) {
        // A cropped photo would jump, so that one waits.
        quick?.takeIf { session.edits.crop == Crop() }?.let {
            Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        }
    }
}

@Composable
private fun LivePhoto(
    session: EditorSession, photo: EditablePhoto, preview: PhotoPreview, panel: Panel,
    picksGrey: Boolean, onPicked: () -> Unit, surroundings: Color,
) {
    val edits = session.edits
    val crop = edits.crop
    val crops = panel == Panel.CROP
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    val density = LocalDensity.current
    val cropView = remember(session) { CropView(scope) }
    var view by remember { mutableStateOf(IntSize.Zero) }
    var showsOriginal by remember { mutableStateOf(false) }
    var warnings by rememberSaveable { mutableStateOf(false) }
    val (width, height) = crop.resultSize(photo.width, photo.height)
    val shape = Size(width.toFloat(), height.toFloat())
    val zoom = remember(session, crop, crops) { Zoom() }

    val area = when {
        view == IntSize.Zero -> Rect.Zero
        crops -> cropView.area(crop.areaIn(view.toSize(), with(density) { 24.dp.toPx() }, photo.width, photo.height))
        else -> zoom.area(shape, view.toSize())
    }
    val placement =
        if (crops) edits.placementOfAll(photo.width, photo.height) else edits.placement(photo.width, photo.height)
    val (seenWidth, seenHeight) = if (crops) crop.turnedSize(photo.width, photo.height) else width to height
    val look = Look(
        edits = if (showsOriginal) edits.framing() else edits,
        placement = placement,
        width = seenWidth,
        height = seenHeight,
        area = area,
        showsSurroundings = crops,
        frame = if (crops) crop.frame else Region.All,
        background = Triple(surroundings.red, surroundings.green, surroundings.blue),
        warnings = warnings && !showsOriginal,
    )
    if (view != IntSize.Zero) SideEffect { preview.show(look) }

    Box(Modifier.fillMaxSize().onSizeChanged { view = it }) {
        AndroidEmbeddedExternalSurface(Modifier.fillMaxSize()) {
            onSurface { surface, startWidth, startHeight ->
                preview.attach(surface, startWidth, startHeight)
                surface.onChanged { newWidth, newHeight -> preview.resize(newWidth, newHeight) }
                surface.onDestroyed { preview.detach() }
            }
        }
        if (!preview.isReady.collectAsState().value) QuickPhoto(session, surroundings)
        if (crops) {
            if (view != IntSize.Zero) {
                CropFrame(
                    crop, area, cropView, scope, photo.width, photo.height, surroundings,
                    { session.change(session.edits.with(it)) }, session::commit,
                )
            }
            return@Box
        }

        val latest = rememberUpdatedState(Spot(area, placement, shape))
        val picks = rememberUpdatedState(picksGrey)
        val description = stringResource(R.string.edit_photo)
        Spacer(
            Modifier
                .fillMaxSize()
                .semantics { contentDescription = description }
                .pointerInput(session, zoom) {
                    detectTapGestures(
                        onDoubleTap = { if (!picks.value) zoom.toggle(latest.value.shape, size.toSize(), it) },
                        onPress = {
                            if (picks.value) return@detectTapGestures
                            if (withTimeoutOrNull(HOLD_FOR_ORIGINAL) { tryAwaitRelease() } != null) {
                                return@detectTapGestures
                            }
                            haptics.grab()
                            showsOriginal = true
                            try {
                                tryAwaitRelease()
                            } finally {
                                showsOriginal = false
                            }
                            haptics.drop()
                        },
                        onTap = { at ->
                            val color = if (picks.value) latest.value.colorAt(at, photo.picture) else null
                            if (color != null) {
                                haptics.step()
                                val (red, green, blue) = color
                                session.apply(session.edits.with(WhiteBalance.thatMakesGrey(red, green, blue)))
                                onPicked()
                            }
                        },
                    )
                }
                .zoomedBy(zoom) { latest.value.shape },
        )
        if (picksGrey) {
            Label(stringResource(R.string.balance_hint), onPhoto = true, Modifier.align(Alignment.BottomCenter))
        } else {
            val onPhoto = area.bottom > view.height - with(density) { 36.dp.toPx() }
            Label(stringResource(R.string.edit_original), onPhoto, Modifier.align(Alignment.BottomEnd))
        }
        if (panel != Panel.CURVE) {
            preview.histogram.collectAsState().value?.let {
                HistogramKey(it, warnings, { on -> warnings = on }, Modifier.align(Alignment.TopEnd).padding(10.dp))
            }
        }
    }
}

/** Where the picture is on the screen. */
private class Spot(val area: Rect, val placement: Placement, val shape: Size) {
    /** Red, green and blue of the original photo at [at], averaged over a few pixels. Null outside of the photo. */
    fun colorAt(at: Offset, picture: Picture): Triple<Float, Float, Float>? {
        if (!area.contains(at)) return null
        val x = (at.x - area.left) / area.width
        val y = (at.y - area.top) / area.height
        val middleX = (placement.x(x, y) * picture.width).toInt()
        val middleY = (placement.y(x, y) * picture.height).toInt()
        val pixels = buildList {
            for (row in middleY - 2..middleY + 2) for (column in middleX - 2..middleX + 2) {
                if (row in 0 until picture.height && column in 0 until picture.width) {
                    add(picture.pixels[row * picture.width + column])
                }
            }
        }
        if (pixels.isEmpty()) return null
        fun average(shift: Int) = pixels.sumOf { it shr shift and 0xFF } / 255f / pixels.size
        return Triple(average(16), average(8), average(0))
    }
}

@Composable
private fun Label(text: String, onPhoto: Boolean, modifier: Modifier) {
    val look = if (onPhoto) Modifier.background(Color(0x80000000), RoundedCornerShape(6.dp)) else Modifier
    Text(
        text,
        modifier.padding(8.dp).then(look).padding(horizontal = 7.dp, vertical = 3.dp),
        size = 13.5.sp, color = if (onPhoto) Color.White else LocalColors.current.muted,
    )
}

private const val HISTOGRAM_COLUMNS = 64

/** How bright the pixels are, in each colour. Pressing it marks what is burnt out or fully black. */
@Composable
private fun HistogramKey(histogram: Histogram, on: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier) {
    val description = stringResource(R.string.edit_histogram)
    val touch = rememberTouch()
    val shape = RoundedCornerShape(6.dp)
    val tint = LocalColors.current.tint
    val curves = remember(histogram) {
        listOf(histogram.red, histogram.green, histogram.blue).map { Histogram.heights(it, HISTOGRAM_COLUMNS) }
    }
    Spacer(
        modifier
            .toggleable(on, touch.interaction, indication = null, role = Role.Switch, onValueChange = onChange)
            .semantics { contentDescription = description }
            .shrinks(touch, by = 3.dp)
            .size(112.dp, 52.dp)
            .clip(shape)
            .background(Color(0xFF16161A))
            .then(if (on) Modifier.border(2.dp, tint, shape) else Modifier)
            .drawBehind {
                curves.forEachIndexed { index, heights ->
                    val path = Path().apply {
                        moveTo(0f, size.height)
                        heights.forEachIndexed { i, height ->
                            lineTo(size.width * i / (HISTOGRAM_COLUMNS - 1), size.height * (1 - height * 0.92f))
                        }
                        lineTo(size.width, size.height)
                        close()
                    }
                    drawPath(path, HistogramColors[index], alpha = if (index == 0) 0.9f else 0.75f)
                }
            }
            .pressShade(touch),
    )
}

private val HistogramColors = listOf(Color(0xFFFF5A52), Color(0xFF4FD66A), Color(0xFF4C8DFF))

/** Where the kept part lies among all of the photo. */
private val Crop.frame get() = Region(0.5f + x - width / 2, 0.5f + y - height / 2, width, height)
