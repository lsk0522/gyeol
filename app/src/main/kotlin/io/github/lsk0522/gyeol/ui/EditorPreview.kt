package io.github.lsk0522.gyeol.ui

import android.graphics.Bitmap
import androidx.compose.foundation.AndroidEmbeddedExternalSurface
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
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
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.edit.Adjustment
import io.github.lsk0522.gyeol.core.edit.Crop
import io.github.lsk0522.gyeol.core.edit.Histogram
import io.github.lsk0522.gyeol.core.edit.HueBand
import io.github.lsk0522.gyeol.core.edit.Mask
import io.github.lsk0522.gyeol.core.edit.MaskPart
import io.github.lsk0522.gyeol.core.edit.PickedColor
import io.github.lsk0522.gyeol.core.edit.Picture
import io.github.lsk0522.gyeol.core.edit.Placement
import io.github.lsk0522.gyeol.core.edit.Point
import io.github.lsk0522.gyeol.core.edit.Shape
import io.github.lsk0522.gyeol.core.edit.Vectorscope
import io.github.lsk0522.gyeol.core.edit.WhiteBalance
import io.github.lsk0522.gyeol.core.edit.placement
import io.github.lsk0522.gyeol.core.edit.placementOfAll
import io.github.lsk0522.gyeol.core.edit.whenPicked
import io.github.lsk0522.gyeol.edit.EditorSession
import io.github.lsk0522.gyeol.edit.Look
import io.github.lsk0522.gyeol.edit.Loupe
import io.github.lsk0522.gyeol.edit.Moving
import io.github.lsk0522.gyeol.edit.Overlay
import io.github.lsk0522.gyeol.edit.PhotoSession
import io.github.lsk0522.gyeol.edit.Preview
import io.github.lsk0522.gyeol.edit.Region
import io.github.lsk0522.gyeol.library.EditablePhoto
import io.github.lsk0522.gyeol.library.loadPhoto
import io.github.lsk0522.gyeol.video.fitted
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/** A finger that stays this long wants to see the original, not to tap. */
private const val HOLD_FOR_ORIGINAL = 220L

/** The photo as edited. In the crop panel, all of it with a frame around what is kept. */
@Composable
internal fun EditorPreview(
    session: EditorSession,
    state: EditorState,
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
            else -> LivePhoto(session, photo, preview, state, surroundings)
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
    val photo = session.photo
    val quick by produceState(photo?.bitmap, session.uri, photo) {
        // A video has nothing that opens quicker than its first frame.
        if (value == null && session is PhotoSession) value = resolver.loadPhoto(session.uri, QUICK_EDGE)
    }
    val opening = stringResource(R.string.edit_opening)
    Box(Modifier.fillMaxSize().background(surroundings).semantics { contentDescription = opening }) {
        // A cropped photo would jump, so that one waits.
        quick?.takeIf { session.edits.crop == Crop() }?.let {
            Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        }
    }
}

/** What [preview] draws, with a stand-in until it does. */
@Composable
internal fun PreviewSurface(session: EditorSession, preview: Preview, surroundings: Color) =
    PreviewSurface(preview) { QuickPhoto(session, surroundings) }

/** @param standIn what is seen until there is something to draw */
@Composable
internal fun PreviewSurface(preview: Preview, standIn: @Composable () -> Unit) {
    AndroidEmbeddedExternalSurface(Modifier.fillMaxSize()) {
        onSurface { surface, startWidth, startHeight ->
            preview.attach(surface, startWidth, startHeight)
            surface.onChanged { newWidth, newHeight -> preview.resize(newWidth, newHeight) }
            surface.onDestroyed { preview.detach(surface) }
        }
    }
    if (!preview.isReady.collectAsState().value) standIn()
}

/** Red, green and blue as the renderer takes them. */
internal val Color.parts: Triple<Float, Float, Float> get() = Triple(red, green, blue)

@Composable
private fun LivePhoto(
    session: EditorSession, photo: EditablePhoto, preview: Preview, state: EditorState, surroundings: Color,
) {
    val edits = session.edits
    val crop = edits.crop
    val panel = state.panel
    val crops = panel == Panel.CROP
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val cropView = remember(session) { CropView(scope) }
    var view by remember { mutableStateOf(IntSize.Zero) }
    var showsOriginal by remember { mutableStateOf(false) }
    var warnings by rememberSaveable { mutableStateOf(false) }
    val result = crop.resultSize(photo.width, photo.height)
    val canvas = session.canvas ?: result
    val (width, height) = canvas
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
    val loupe = if (panel != Panel.LENS || view == IntSize.Zero) null else with(density) {
        val edge = LoupeSize.toPx().roundToInt().toFloat()
        val rim = 10.dp.toPx().roundToInt()
        Loupe(state.loupe, Rect(Offset(view.width - rim - edge, rim.toFloat()), Size(edge, edge)), LOUPE_SCALE, 8.dp.toPx())
    }
    val places = state.places
    val mask = places.maskIn(edits)
    val marked = when {
        panel == Panel.ERASE_OBJECT && session.places.hasMarks -> Mask(
            listOfNotNull(Shape.Painted(session.places.painted), session.places.touched).map { MaskPart(it) },
        )
        panel == Panel.PEOPLE && session.places.leaving.isNotEmpty() ->
            Mask(session.places.leaving.map { MaskPart(Shape.Person(it)) })
        panel == Panel.BLUR || state.group != ToolGroup.MASK || !places.showsArea || places.next != null -> null
        else -> mask?.area
    }
    val look = Look(
        edits = if (showsOriginal) edits.framing() else if (places.showsDust) edits.with(*Stark) else edits,
        placement = placement,
        width = seenWidth,
        height = seenHeight,
        area = area,
        showsSurroundings = crops,
        frame = if (crops) crop.frame else Region.All,
        background = surroundings.parts,
        warnings = warnings && !showsOriginal,
        loupe = loupe,
        isMoving = edits != session.settled,
        marked = marked?.takeUnless { showsOriginal }?.let { Overlay(it, AreaColor.parts) },
        showsDepth = panel == Panel.BLUR && places.showsDepth && !showsOriginal,
        moving = if (showsOriginal) Moving.ORIGINAL else Moving.EDITED,
    )
    if (view != IntSize.Zero) SideEffect { preview.show(look) }

    Box(Modifier.fillMaxSize().onSizeChanged { view = it }) {
        PreviewSurface(session, preview, surroundings)
        if (crops) {
            if (view != IntSize.Zero) {
                CropFrame(
                    crop, area, cropView, scope, photo.width, photo.height, surroundings,
                    { session.change(session.edits.with(it)) }, session::commit,
                )
            }
            return@Box
        }

        if (panel == Panel.WARP) Grid(area)
        var rub by remember { mutableStateOf<Rub?>(null) }
        val spot = Spot(area.part(fitted(result, canvas)), placement, shape, Size(photo.width.toFloat(), photo.height.toFloat()), density.density)
        val touch = rememberPlaceTouch(session, photo, state, zoom, rememberUpdatedState(spot))
        PhotoTouch(session, photo, state, zoom, spot, touch, { showsOriginal = it }) { rub = it }
        if (area != Rect.Zero && !showsOriginal) touch.Marks()
        PhotoHint(state, touch, isUnderPhoto = area.bottom <= view.height - with(density) { 36.dp.toPx() })
        rub?.let { RubMark(it, session) }
        if (loupe != null) LoupeFrame(Modifier.align(Alignment.TopEnd).padding(10.dp))
        Row(Modifier.align(Alignment.TopStart)) {
            // Tells that the app has developed it itself, with all that the camera saw.
            if (photo.fine != null) Label("RAW", onPhoto = true, Modifier)
            WorkMark(session, preview, state, Modifier)
        }
        if (state.group == ToolGroup.MASK && mask != null) {
            AreaKey(places.showsArea, { places.showsArea = it }, Modifier.align(Alignment.TopEnd))
        } else if (state.group != ToolGroup.ERASE && panel != Panel.BLUR && panel != Panel.CURVE && panel != Panel.ZONES && panel != Panel.LENS && panel != Panel.WARP) {
            Distribution(preview, state, warnings, { warnings = it }, Modifier.align(Alignment.TopEnd).padding(10.dp))
        }
    }
}

/** Makes the faintest spots in a plain sky easy to see. */
private val Stark = arrayOf(
    Adjustment.MONO to 1, Adjustment.CONTRAST to 100, Adjustment.CLARITY to 100, Adjustment.DEHAZE to 60, Adjustment.TEXTURE to 60,
)

/** A finger that changes the colour it is on. [band] is null where the photo has no colour. */
private data class Rub(val at: Offset, val band: HueBand?, val value: MixValue)

/** Everything that fingers can do on the photo. */
@Composable
private fun PhotoTouch(
    session: EditorSession, photo: EditablePhoto, state: EditorState, zoom: Zoom, spot: Spot, places: PlaceTouch,
    onOriginal: (Boolean) -> Unit, onRub: (Rub?) -> Unit,
) {
    val haptics = rememberHaptics()
    val latest = rememberUpdatedState(spot)
    val description = stringResource(R.string.edit_photo)
    val rubs = state.panel == Panel.MIX && state.rubs
    val picks = state.picks
    val tap = rememberUpdatedState tap@{ at: Offset ->
        if (places.tap(at)) return@tap
        val color = if (picks == null) null else latest.value.colorAt(at, photo.picture)
        when {
            color != null && picks == Picks.GREY -> {
                val (red, green, blue) = color
                session.apply(session.edits.with(WhiteBalance.thatMakesGrey(red, green, blue)))
            }
            color != null -> {
                val (red, green, blue) = color
                val edits = session.edits
                val picked = PickedColor(edits.whenPicked(red, green, blue, session.tools.colorFiles::cube))
                state.pickedColor = edits.pickedColors.size
                session.apply(edits.with(edits.pickedColors + picked))
            }
            state.panel == Panel.LENS -> latest.value.placeOf(at)?.let { state.loupe = it }
        }
        if (color != null) {
            haptics.step()
            state.picks = null
        }
    }
    // Without a double tap to wait for, a colour is picked at once.
    val canHold = picks == null && !rubs && !places.picks
    Spacer(
        Modifier
            .fillMaxSize()
            .semantics { contentDescription = description }
            .pointerInput(session, zoom, canHold) {
                detectTapGestures(
                    onDoubleTap = if (!canHold) null else { at -> zoom.toggle(latest.value.shape, size.toSize(), at) },
                    onPress = {
                        if (!canHold) return@detectTapGestures
                        if (withTimeoutOrNull(HOLD_FOR_ORIGINAL) { tryAwaitRelease() } != null) {
                            return@detectTapGestures
                        }
                        haptics.grab()
                        onOriginal(true)
                        try {
                            tryAwaitRelease()
                        } finally {
                            onOriginal(false)
                        }
                        haptics.drop()
                    },
                    onTap = { tap.value(it) },
                )
            }
            .zoomedBy(zoom) { latest.value.shape }
            .then(if (rubs) Modifier.rubbed(session, photo, state, latest, haptics, onRub) else places.gestures),
    )
}

/** One finger moving up or down changes the colour it started on. Two fingers still zoom. */
private fun Modifier.rubbed(
    session: EditorSession, photo: EditablePhoto, state: EditorState, spot: State<Spot>, haptics: Haptics, onRub: (Rub?) -> Unit,
) = pointerInput(session) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val color = spot.value.colorAt(down.position, photo.picture) ?: return@awaitEachGesture
        val start = awaitVerticalTouchSlopOrCancellation(down.id) { change, _ ->
            if (currentEvent.changes.count { it.pressed } == 1) change.consume()
        } ?: return@awaitEachGesture
        val (red, green, blue) = color
        // The colour as it was before it was mixed, or it could turn into its neighbour on the way.
        val seen = session.edits.reset(Panel.MIX.adjustments).whenPicked(red, green, blue, session.tools.colorFiles::cube)
        fun part(shift: Int) = (seen shr shift and 0xFF) / 255f
        val band = HueBand.of(part(16), part(8), part(0))
        if (band != null) state.band = band
        haptics.grab()
        val adjustment = band?.let(state.rubbed.of)
        var exact = adjustment?.let { session.edits[it].toFloat() } ?: 0f
        onRub(Rub(start.position, band, state.rubbed))
        verticalDrag(start.id) {
            if (adjustment != null) {
                exact = (exact - (it.position.y - it.previousPosition.y) / (size.height * 0.5f) * 100).coerceIn(-100f, 100f)
                val next = exact.roundToInt()
                if (next == 0 && session.edits[adjustment] != 0) haptics.tick()
                if (next != session.edits[adjustment]) session.change(session.edits.with(adjustment, next))
            }
            onRub(Rub(it.position, band, state.rubbed))
            it.consume()
        }
        onRub(null)
        haptics.drop()
        session.commit()
    }
}

/** Shows which colour is changing, next to the finger. */
@Composable
private fun RubMark(rub: Rub, session: EditorSession) {
    val adjustment = rub.band?.let(rub.value.of)
    val text = adjustment?.let { "${it.fullName()} ${it.format(session.edits[it])}" } ?: stringResource(R.string.mix_no_color)
    Spacer(
        Modifier.fillMaxSize().drawBehind {
            drawCircle(Color.Black, 20.dp.toPx(), rub.at, 0.35f, Stroke(4.5.dp.toPx()))
            drawCircle(Color.White, 20.dp.toPx(), rub.at, style = Stroke(2.5.dp.toPx()))
        },
    )
    Layout({
        Text(
            text,
            Modifier.background(Color(0xCC16161A), RoundedCornerShape(7.dp)).padding(horizontal = 9.dp, vertical = 5.dp),
            size = 14.sp, color = Color.White, maxLines = 1,
        )
    }) { measurables, constraints ->
        val label = measurables.single().measure(constraints.copy(minWidth = 0, minHeight = 0))
        layout(constraints.maxWidth, constraints.maxHeight) {
            // Above the finger, which would hide it anywhere else.
            val x = (rub.at.x - label.width / 2).coerceIn(0f, (constraints.maxWidth - label.width).coerceAtLeast(0).toFloat())
            val y = (rub.at.y - 64.dp.toPx() - label.height).let { if (it < 0) rub.at.y + 48.dp.toPx() else it }
            label.place(x.roundToInt(), y.roundToInt())
        }
    }
}

@Composable
private fun BoxScope.PhotoHint(state: EditorState, places: PlaceTouch, isUnderPhoto: Boolean) {
    val hint = when {
        state.picks == Picks.GREY -> R.string.balance_hint
        state.picks == Picks.COLOR -> R.string.pick_hint
        state.panel == Panel.MIX && state.rubs -> R.string.mix_rub_hint
        else -> places.hint
    }
    if (hint != null) {
        Label(stringResource(hint), onPhoto = true, Modifier.align(Alignment.BottomCenter))
    } else if (!places.draws) {
        Label(stringResource(R.string.edit_original), !isUnderPhoto, Modifier.align(Alignment.BottomEnd))
    }
}

/** How the places of a mask are marked. The same in light and dark, because the photo is. */
internal val AreaColor = Color(0xFFE63C28)

/** Shows the places of the mask on the photo, or only what it does there. */
@Composable
private fun AreaKey(on: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier) {
    val touch = rememberTouch()
    Row(
        modifier
            .toggleable(on, touch.interaction, indication = null, role = Role.Switch, onValueChange = onChange)
            .shrinks(touch)
            .padding(10.dp)
            .background(Color(0x99000000), RoundedCornerShape(7.dp))
            .pressShade(touch)
            .padding(horizontal = 9.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (on) R.drawable.ic_eye else R.drawable.ic_eye_slash, size = 19.dp, color = Color.White)
        Text(stringResource(R.string.mask_show), size = 13.5.sp, color = Color.White, maxLines = 1)
    }
}

/** Says that something takes a while, once it does. */
@Composable
private fun WorkMark(session: EditorSession, preview: Preview, state: EditorState, modifier: Modifier) {
    val isWorking = preview.isWorking.collectAsState().value || session.places.isBusy
    val isShown by produceState(false, isWorking) {
        if (isWorking) delay(WORK_SHOWN_AFTER)
        value = isWorking
    }
    if (isShown) {
        val text = if (state.group == ToolGroup.ERASE) R.string.erase_working else R.string.mask_looking
        Label(stringResource(text), onPhoto = true, modifier)
    }
}

private const val WORK_SHOWN_AFTER = 250L

/** Lines to compare walls and horizons with. */
@Composable
private fun Grid(area: Rect) = Spacer(
    Modifier.fillMaxSize().drawBehind {
        val step = maxOf(area.width, area.height) / GRID_PARTS
        val line = 1.dp.toPx()
        clipRect(area.left, area.top, area.right, area.bottom) {
            for (way in 0..GRID_PARTS) {
                val x = area.center.x + (way - GRID_PARTS / 2) * step
                val y = area.center.y + (way - GRID_PARTS / 2) * step
                drawLine(Color.White, Offset(x, area.top), Offset(x, area.bottom), line, alpha = 0.4f)
                drawLine(Color.White, Offset(area.left, y), Offset(area.right, y), line, alpha = 0.4f)
            }
        }
    },
)

private const val GRID_PARTS = 8

/** How many pixels of the screen a pixel of the photo gets in the close-up. */
private const val LOUPE_SCALE = 2f
private val LoupeSize = 124.dp

@Composable
private fun LoupeFrame(modifier: Modifier) {
    val description = stringResource(R.string.lens_loupe)
    Box(
        modifier.size(LoupeSize).border(2.dp, Color.White, RoundedCornerShape(8.dp)).semantics { contentDescription = description },
        contentAlignment = Alignment.BottomStart,
    ) {
        Text(
            "200%", Modifier.padding(7.dp).background(Color(0x80000000), RoundedCornerShape(4.dp)).padding(horizontal = 4.dp),
            size = 12.5.sp, color = Color.White,
        )
    }
}

/**
 * Where the picture is on the screen.
 *
 * @property shape its size in pixels of the full photo
 * @property photo the size of the full photo before any crop
 */
internal class Spot(
    val area: Rect, val placement: Placement, val shape: Size, private val photo: Size = shape, val density: Float = 1f,
) {
    /** How long the longer side of the photo is, in its own pixels and on the screen. */
    val longestInPhoto: Float = maxOf(photo.width, photo.height)
    val longest: Float = longestInPhoto * area.width / shape.width

    /** Where [at] lies in the picture, 0 to 1 each way. Null outside of it. */
    fun placeOf(at: Offset): Offset? = if (area.contains(at)) anyPlaceOf(at) else null

    private fun anyPlaceOf(at: Offset) = Offset((at.x - area.left) / area.width, (at.y - area.top) / area.height)

    /** Which place of the photo is at [at]. It can lie outside. */
    fun photoPixels(at: Offset): Offset {
        val (x, y) = anyPlaceOf(at)
        return Offset(placement.x(x, y) * photo.width, placement.y(x, y) * photo.height)
    }

    fun photoPixels(point: Point) = Offset(point.x * photo.width, point.y * photo.height)

    fun fromPhotoPixels(at: Offset): Offset {
        val (x, y) = placement.inResult(at.x / photo.width, at.y / photo.height)
        return Offset(area.left + x * area.width, area.top + y * area.height)
    }

    fun onScreen(point: Point): Offset = fromPhotoPixels(photoPixels(point))

    fun anyPoint(at: Offset): Point = photoPixels(at).let { Point.at(it.x / photo.width, it.y / photo.height) }

    /** The place of the photo that is seen at [at], or next to it. */
    fun nearestPoint(at: Offset): Point =
        photoPixels(at).let { Point.at((it.x / photo.width).coerceIn(0f, 1f), (it.y / photo.height).coerceIn(0f, 1f)) }

    /** The place of the photo that is seen at [at]. Null where there is none. */
    fun pointAt(at: Offset): Point? = if (!area.contains(at)) null
    else anyPoint(at).takeIf { it.x in 0f..1f && it.y in 0f..1f }

    /** Red, green and blue of the original photo at [at], averaged over a few pixels. Null outside of the photo. */
    fun colorAt(at: Offset, picture: Picture): Triple<Float, Float, Float>? {
        val (x, y) = placeOf(at) ?: return null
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

/** How bright the photo is, or in the colour tools which colours it has. */
@Composable
private fun Distribution(
    preview: Preview, state: EditorState, warnings: Boolean, onWarnings: (Boolean) -> Unit, modifier: Modifier,
) {
    val isAboutColor = state.group == ToolGroup.COLOR
    val showsScope = isAboutColor && (state.showsScope ?: (state.panel == Panel.PICK))
    val histogram = preview.histogram.collectAsState().value ?: return
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        if (showsScope) preview.vectorscope.collectAsState().value?.let { Scope(it) }
        else HistogramKey(histogram, warnings, onWarnings, Modifier)
        if (isAboutColor) {
            val touch = rememberTouch()
            Text(
                stringResource(if (showsScope) R.string.edit_show_histogram else R.string.edit_show_scope),
                Modifier
                    .touchable(touch) { state.showsScope = !showsScope }
                    .shrinks(touch)
                    .padding(top = 5.dp)
                    .background(LocalColors.current.background.copy(alpha = 0.85f), RoundedCornerShape(6.dp))
                    .pressShade(touch)
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                size = 13.5.sp, color = LocalColors.current.tint, maxLines = 1,
            )
        }
    }
}

/** Each colour of the photo as a dot, in its direction from the middle and as far out as it is strong. */
@Composable
private fun Scope(scope: Vectorscope) {
    val description = stringResource(R.string.edit_scope)
    val dots = remember(scope) { scope.toImage() }
    Spacer(
        Modifier
            .size(92.dp)
            .semantics { contentDescription = description }
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF16161A))
            .drawBehind {
                val rim = 4.dp.toPx()
                val edge = (size.width - 2 * rim).roundToInt()
                drawImage(
                    dots, dstOffset = IntOffset(rim.roundToInt(), rim.roundToInt()), dstSize = IntSize(edge, edge),
                    filterQuality = FilterQuality.Low,
                )
                drawCircle(Color.White, edge / 2f, alpha = 0.33f, style = Stroke(1.dp.toPx()))
                drawLine(Color.White, Offset(center.x, rim), Offset(center.x, size.height - rim), 1.dp.toPx(), alpha = 0.2f)
                drawLine(Color.White, Offset(rim, center.y), Offset(size.width - rim, center.y), 1.dp.toPx(), alpha = 0.2f)
            },
    )
}

/** Colours that occur often are bright. The steps are uneven, because greys outnumber everything else. */
private fun Vectorscope.toImage(): ImageBitmap {
    val most = ln(1f + counts.max())
    val pixels = IntArray(counts.size) { place ->
        val x = (place % Vectorscope.SIZE + 0.5f) / Vectorscope.SIZE * 2 - 1
        val y = 1 - (place / Vectorscope.SIZE + 0.5f) / Vectorscope.SIZE * 2
        // The other way round from how a colour got to its place.
        val red = y * 1.4f
        val blue = x * 1.7f
        val green = -(0.2126f * red + 0.0722f * blue) / 0.7152f
        val lift = maxOf(red, green, blue)
        fun level(value: Float) = (0.35f + 0.65f * (1 + value - lift)).coerceIn(0f, 1f)
        val color = Color(level(red), level(green), level(blue), if (most == 0f) 0f else (ln(1f + counts[place]) / most))
        color.toArgb()
    }
    return Bitmap.createBitmap(pixels, Vectorscope.SIZE, Vectorscope.SIZE, Bitmap.Config.ARGB_8888).asImageBitmap()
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

/** Where [of] this rectangle lies. */
private fun Rect.part(of: Region) =
    Rect(Offset(left + of.left * width, top + of.top * height), Size(of.width * width, of.height * height))

/** Where the kept part lies among all of the photo. */
private val Crop.frame get() = Region(0.5f + x - width / 2, 0.5f + y - height / 2, width, height)
