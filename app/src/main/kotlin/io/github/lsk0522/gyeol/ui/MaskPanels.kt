package io.github.lsk0522.gyeol.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.edit.Adjustment
import io.github.lsk0522.gyeol.core.edit.Histogram
import io.github.lsk0522.gyeol.core.edit.Join
import io.github.lsk0522.gyeol.core.edit.Mask
import io.github.lsk0522.gyeol.core.edit.MaskPart
import io.github.lsk0522.gyeol.core.edit.Point
import io.github.lsk0522.gyeol.core.edit.Shape
import io.github.lsk0522.gyeol.core.edit.Thing
import io.github.lsk0522.gyeol.edit.EditorSession
import io.github.lsk0522.gyeol.edit.MaskPicture

@get:DrawableRes
internal val Shape.icon: Int
    get() = when (this) {
        is Shape.Painted -> R.drawable.ic_paint_brush
        is Shape.Linear -> R.drawable.ic_gradient
        is Shape.Radial -> R.drawable.ic_circle_dashed
        is Shape.Colors -> R.drawable.ic_eyedropper
        is Shape.Brightness -> R.drawable.ic_sun_dim
        is Shape.Depth -> R.drawable.ic_stack
        is Shape.Person -> R.drawable.ic_users
        is Shape.Touched -> R.drawable.ic_cursor_click
        is Shape.Found -> when (thing) {
            Thing.SUBJECT -> R.drawable.ic_user_focus
            Thing.BACKGROUND -> R.drawable.ic_selection_background
            Thing.SKY -> R.drawable.ic_cloud_sun
            else -> R.drawable.ic_mountains
        }
    }

/** What a mask can be begun with. Those with a touch or a question first are not whole yet. */
private val Automatic = listOf(
    Shape.Found(Thing.SUBJECT), Shape.Found(Thing.SKY), Shape.Found(Thing.BACKGROUND), Shape.Person(Shape.Person.EVERYONE),
    Shape.Touched(emptyList()), Shape.Found(Thing.MOUNTAINS),
)
private val ByHand = listOf(
    Shape.Painted(emptyList()), Shape.Linear(Point.at(0.5f, 0.15f), Point.at(0.5f, 0.55f)),
    Shape.Radial(Point.at(0.5f, 0.5f), 2500, 2500), Shape.Colors(emptyList()), Shape.Brightness(50, 100), Shape.Depth(60, 100),
)

/** Everything that a mask can be begun with. */
internal val MaskShapes = Automatic + ByHand

/** What a kind of mask is called before there is one. */
@Composable
internal fun Shape.kindName(): String =
    if ((this as? Shape.Found)?.thing == Thing.MOUNTAINS) stringResource(R.string.mask_landscape) else shownName()

/** Adds [shape] to the mask that is being made, or asks first which one is meant. */
private fun EditorState.choose(session: EditorSession, ai: Ai, shape: Shape) {
    val action = {
        when {
            shape is Shape.Person -> open(SheetKind.PEOPLE)
            shape is Shape.Found && shape.thing == Thing.MOUNTAINS -> open(SheetKind.LANDSCAPE)
            shape is Shape.Painted || shape is Shape.Colors || shape is Shape.Touched -> places.draft(shape, session.edits)
            else -> {
                places.put(session, shape)
                session.commit()
            }
        }
    }
    if (shape.needsModel) withAi(ai, action) else action()
}

/** Begins a mask with [shape] once the photo is open, for someone who chose it in the menu. */
@Composable
internal fun MaskStart(session: EditorSession, state: EditorState, shape: Shape?) {
    if (shape == null) return
    var isDone by rememberSaveable { mutableStateOf(false) }
    val ai = LocalAi.current
    val isOpen = session.photo != null
    LaunchedEffect(isOpen) {
        if (!isOpen || isDone) return@LaunchedEffect
        isDone = true
        val masks = session.edits.masks
        // The same photo may have been opened this way before.
        val before = masks.indexOfFirst { it.parts.singleOrNull()?.shape == shape }
        if (before >= 0) return@LaunchedEffect state.places.select(before)
        state.places.choose(Next(isNew = true))
        if (masks.size < Mask.LIMIT) state.choose(session, ai, shape)
    }
}

/** The masks of the photo above the [tabs] for the chosen one, or what there is to choose from. */
@Composable
internal fun MaskHeader(session: EditorSession, state: EditorState, tabs: @Composable () -> Unit) {
    val edits = session.edits
    val places = state.places
    if (!places.isChoosing(edits)) {
        if (places.partIn(edits) == null) MaskRow(session, state)
        return tabs()
    }
    val next = places.next ?: Next(isNew = true)
    val title = when {
        next.isNew -> R.string.mask_new
        next.join == Join.ADD -> R.string.mask_add_to
        next.join == Join.SUBTRACT -> R.string.mask_subtract_from
        else -> R.string.mask_overlap_with
    }
    val line = LocalColors.current.line
    BarTextScale {
        Row(
            Modifier.fillMaxWidth().height(48.dp)
                .drawBehind { drawRect(line, size = Size(size.width, hairline())) }
                .padding(horizontal = SideSpace),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(title), Modifier.weight(1f).semantics { heading() },
                size = 16.sp, weight = FontWeight.SemiBold, color = LocalColors.current.tint, maxLines = 1,
            )
            if (edits.masks.isNotEmpty()) TextKey(stringResource(R.string.edit_cancel), { places.choose(null) })
        }
    }
}

@Composable
private fun MaskRow(session: EditorSession, state: EditorState) {
    val places = state.places
    val masks = session.edits.masks
    val chosen = places.placeOf(session.edits)
    val line = LocalColors.current.line
    BarTextScale {
        Row(
            Modifier.fillMaxWidth()
                .drawBehind { drawRect(line, size = Size(size.width, hairline())) }
                .scrollsSideways().padding(horizontal = SideSpace - 4.dp, vertical = 5.dp).selectableGroup(),
        ) {
            masks.forEachIndexed { index, mask ->
                val picture by maskPicture(session, mask)
                MaskKey(mask.shownName(), index == chosen, { places.select(index) }) {
                    Thumb(picture?.bitmap, Modifier.fillMaxSize().alpha(if (mask.isOn) 1f else 0.4f))
                    if (!mask.isOn) {
                        Icon(
                            R.drawable.ic_eye_slash, Modifier.align(Alignment.Center), size = 22.dp,
                            description = stringResource(R.string.mask_is_off),
                        )
                    }
                }
            }
            MaskKey(stringResource(R.string.mask_new), null, { places.choose(Next(isNew = true)) }) {
                Box(Modifier.fillMaxSize().background(LocalColors.current.field), Alignment.Center) {
                    Icon(R.drawable.ic_plus, size = 24.dp, color = LocalColors.current.tint)
                }
            }
        }
    }
}

/** Made again once a finger is done with the mask. */
@Composable
private fun maskPicture(session: EditorSession, mask: Mask): State<MaskPicture?> {
    val settled = session.settled
    val area = if (session.edits == settled) mask.area else null
    return produceState<MaskPicture?>(null, session.photo, area, settled.crop) {
        if (area != null) value = session.places.picture(area, AreaColor.toArgb())
    }
}

/** @param on null for something that cannot be chosen */
@Composable
private fun MaskKey(name: String, on: Boolean?, onClick: () -> Unit, picture: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit) {
    val colors = LocalColors.current
    val touch = rememberTouch()
    val shape = RoundedCornerShape(8.dp)
    val pressed = if (on == null) Modifier.touchable(touch, onClick = onClick)
    else Modifier.selectable(on, touch.interaction, null, role = Role.Tab, onClick = onClick)
    Column(pressed.shrinks(touch, by = 2.dp).width(62.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        val ring = if (on == true) Modifier.border(2.dp, colors.tint, shape).padding(3.5.dp).clip(RoundedCornerShape(5.dp))
        else Modifier.clip(shape)
        Box(Modifier.size(48.dp).then(ring).pressOver(touch), content = picture)
        Text(
            name, Modifier.padding(top = 2.dp), size = 11.5.sp,
            weight = if (on == true) FontWeight.SemiBold else FontWeight.Normal,
            color = if (on == false) colors.muted else colors.tint, align = TextAlign.Center, maxLines = 2,
        )
    }
}

/** What is under the tabs of a mask. */
@Composable
internal fun MaskPanel(session: EditorSession, state: EditorState, histogram: @Composable () -> Histogram?) {
    val places = state.places
    val edits = session.edits
    if (places.isChoosing(edits)) return ShapeChooser(session, state)
    val part = places.partIn(edits)
    if (state.panel == Panel.MASK_AREA && part != null) return PartPanel(session, state, part)
    val mask = places.maskIn(edits) ?: return
    if (state.panel == Panel.MASK_AREA) return AreaPanel(session, state, mask)
    val target = remember(session, places.placeOf(edits)) { MaskTarget(session, places.placeOf(edits)) }
    Padded { MaskSlider(session, state, R.string.mask_strength, mask.strength, 0..100, 100) { copy(strength = it) } }
    when (state.panel) {
        Panel.MASK_CURVE -> Padded {
            CurveEditor(target.edits.curves, histogram(), { target.change(target.edits.with(it)) }, target::commit)
        }
        Panel.MASK_COLOR -> {
            Padded { Panel.COLOR.adjustments.forEach { EditSlider(target, it) } }
            MixPanel(target, state)
        }
        Panel.MASK_GRADE -> GradePanel(target, state)
        Panel.MASK_EFFECT -> {
            Padded {
                Panel.TEXTURE.adjustments.forEach { EditSlider(target, it) }
                PanelTitle(stringResource(R.string.panel_grain))
                Panel.GRAIN.adjustments.forEach { EditSlider(target, it) }
                PanelTitle(stringResource(R.string.panel_glow))
            }
            GlowPanel(target)
        }
        Panel.MASK_DETAIL -> Padded {
            EditSlider(target, Adjustment.MOIRE)
            PanelTitle(stringResource(R.string.panel_sharpen))
            Panel.SHARPEN.adjustments.forEach { EditSlider(target, it) }
            PanelTitle(stringResource(R.string.panel_noise))
            Panel.NOISE.adjustments.forEach { EditSlider(target, it) }
        }
        else -> Padded { state.panel.inMask.forEach { EditSlider(target, it) } }
    }
}

/** A slider for something about the mask itself. */
@Composable
private fun MaskSlider(
    session: EditorSession, state: EditorState, name: Int, value: Int, range: IntRange, default: Int, change: Mask.(Int) -> Mask,
) = PlainSlider(name, value, range, default, session::commit) { to ->
    session.change(session.edits.with(state.places.placeOf(session.edits)) { it.change(to) })
}

/** A slider for something that is not an [Adjustment]. */
@Composable
internal fun PlainSlider(name: Int, value: Int, range: IntRange, default: Int, onDone: () -> Unit = {}, onChange: (Int) -> Unit) =
    ValueSlider(
        stringResource(name), value, range, default, if (range.first < 0 && value > 0) "+$value" else "$value",
        onChange, onDone, origin = if (range.first < 0) 0 else range.first,
    )

@Composable
private fun ShapeChooser(session: EditorSession, state: EditorState) {
    val places = state.places
    if (places.next?.isNew != false && session.edits.masks.size >= Mask.LIMIT) {
        return PanelNote(stringResource(R.string.mask_full, Mask.LIMIT))
    }
    val ai = LocalAi.current
    Padded {
        PanelTitle(stringResource(R.string.mask_auto))
        ShapeGrid(Automatic, { it.kindName() }) { state.choose(session, ai, it) }
        PanelTitle(stringResource(R.string.mask_by_hand))
        ShapeGrid(ByHand, { it.shownName() }) { state.choose(session, ai, it) }
    }
}

@Composable
private fun ShapeGrid(shapes: List<Shape>, name: @Composable (Shape) -> String, onChoose: (Shape) -> Unit) = BarTextScale {
    val scale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = if (maxWidth / scale > 340.dp) 6 else 3
        Column {
            shapes.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth().padding(bottom = 2.dp)) {
                    row.forEach { shape ->
                        val touch = rememberTouch()
                        Column(
                            Modifier.weight(1f).touchable(touch) { onChoose(shape) }.fades(touch).shrinks(touch, by = 3.dp)
                                .heightIn(min = 58.dp).padding(vertical = 5.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(shape.icon, size = 28.dp, color = LocalColors.current.tint)
                            Text(name(shape), Modifier.padding(top = 3.dp), size = 12.sp, align = TextAlign.Center, maxLines = 2)
                        }
                    }
                }
            }
        }
    }
}

private val Join.icon: Int?
    get() = when (this) {
        Join.ADD -> null
        Join.SUBTRACT -> R.drawable.ic_minus
        Join.OVERLAP -> R.drawable.ic_intersect
    }

/** One of the shapes that make up a mask. */
@Composable
private fun PartKey(part: MaskPart, on: Boolean, isFirst: Boolean, onClick: () -> Unit) {
    val colors = LocalColors.current
    val touch = rememberTouch()
    val shape = RoundedCornerShape(8.dp)
    val color = if (on) colors.tint else colors.ink
    Row(
        Modifier.touchable(touch, onClick = onClick).shrinks(touch).clip(shape).background(colors.field)
            .then(if (on) Modifier.border(1.5.dp, colors.tint, shape) else Modifier)
            .pressShade(touch).heightIn(min = 36.dp).padding(horizontal = 10.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!isFirst) part.join.icon?.let {
            val name = if (part.join == Join.SUBTRACT) R.string.mask_subtract else R.string.mask_overlap
            Icon(it, size = 16.dp, color = color, description = stringResource(name))
        }
        Icon(part.shape.icon, size = 19.dp, color = color)
        Text(part.shape.shownName(), size = 14.5.sp, color = color, maxLines = 1)
    }
}

/** What the mask is made of, and how its edge is. */
@Composable
private fun AreaPanel(session: EditorSession, state: EditorState, mask: Mask) {
    val places = state.places
    val picture by maskPicture(session, mask)
    BarTextScale {
        Row(
            Modifier.fillMaxWidth().scrollsSideways().padding(horizontal = SideSpace, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) { mask.parts.forEachIndexed { index, part -> PartKey(part, false, index == 0) { places.open(index) } } }
        Row(
            Modifier.fillMaxWidth().scrollsSideways().padding(horizontal = SideSpace),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            TextKey(stringResource(R.string.mask_add), { places.choose(Next(false, Join.ADD)) }, icon = R.drawable.ic_plus)
            TextKey(stringResource(R.string.mask_subtract), { places.choose(Next(false, Join.SUBTRACT)) }, icon = R.drawable.ic_minus)
            TextKey(stringResource(R.string.mask_overlap), { places.choose(Next(false, Join.OVERLAP)) }, icon = R.drawable.ic_intersect)
        }
    }
    if (picture?.isEmpty == true) PanelNote(stringResource(R.string.mask_nothing_found))
    Padded {
        MaskSlider(session, state, R.string.mask_feather, mask.feather, 0..100, 0) { copy(feather = it) }
        MaskSlider(session, state, R.string.mask_edge, mask.edge, -100..100, 0) { copy(edge = it) }
    }
}

/** One shape of the mask, and what can be changed about it. */
@Composable
private fun PartPanel(session: EditorSession, state: EditorState, part: MaskPart) {
    val places = state.places
    val shape = part.shape
    val mask = places.maskIn(session.edits)
    BarTextScale {
        FlowRow(
            Modifier.fillMaxWidth().padding(horizontal = SideSpace, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Row(Modifier.weight(1f)) {
                PartKey(part, true, isFirst = places.draft == null && places.part == 0) { places.open(null) }
            }
            if (places.draft == null && mask != null && mask.parts.size > 1) {
                TextKey(stringResource(R.string.mask_part_remove), {
                    val gone = places.part
                    places.open(null)
                    session.apply(session.edits.with(places.placeOf(session.edits)) { it.without(gone) })
                })
            }
            TextKey(stringResource(R.string.mask_part_done), { places.open(null) })
        }
    }

    fun change(shape: Shape) = places.put(session, shape)
    Padded {
        when (shape) {
            is Shape.Painted -> {
                BarTextScale {
                    Segments(listOf(false, true), places.brushErases, { stringResource(if (it) R.string.mask_wipe else R.string.mask_paint) }) {
                        places.brushErases = it
                    }
                }
                PlainSlider(R.string.mask_size, places.brushSize, 1..100, 24) { places.brushSize = it }
                PlainSlider(R.string.erase_feather, places.brushFeather, 0..100, 50) { places.brushFeather = it }
                PlainSlider(R.string.mask_flow, places.brushFlow, 1..100, 100) { places.brushFlow = it }
            }
            is Shape.Linear -> Note(R.string.mask_handles_hint)
            is Shape.Radial -> {
                PlainSlider(R.string.erase_feather, shape.feather, 0..100, 50, session::commit) { change(shape.copy(feather = it)) }
                Note(R.string.mask_handles_hint)
            }
            is Shape.Colors -> ColorsPart(session, state, shape)
            is Shape.Brightness -> RangePart(session, shape.from, shape.to, shape.softness) { from, to, soft ->
                change(Shape.Brightness(from, to, soft))
            }
            is Shape.Depth -> RangePart(session, shape.from, shape.to, shape.softness) { from, to, soft ->
                change(Shape.Depth(from, to, soft))
            }
            is Shape.Touched -> Note(R.string.mask_object_hint)
            is Shape.Person -> TextKey(
                stringResource(R.string.mask_choose_people), { state.open(SheetKind.PEOPLE) }, icon = R.drawable.ic_users,
            )
            is Shape.Found -> if (shape.thing in Thing.Landscape) TextKey(
                stringResource(R.string.mask_choose_landscape), { state.open(SheetKind.LANDSCAPE) }, icon = R.drawable.ic_mountains,
            )
        }
    }
}

private fun Mask.without(part: Int?): Mask {
    val left = parts.filterIndexed { index, _ -> index != part }
    // The first one has nothing before it to be taken from.
    return copy(parts = left.mapIndexed { index, one -> if (index == 0) one.copy(join = Join.ADD) else one })
}

@Composable
private fun Note(text: Int) =
    Text(stringResource(text), Modifier.padding(vertical = 8.dp), size = 15.sp, color = LocalColors.current.muted)

/** Both ends can be anywhere, but the first one stays before the second. */
@Composable
private fun RangePart(session: EditorSession, from: Int, to: Int, softness: Int, onChange: (Int, Int, Int) -> Unit) {
    PlainSlider(R.string.mask_from, from, 0..100, 50, session::commit) { onChange(it, maxOf(it, to), softness) }
    PlainSlider(R.string.mask_to, to, 0..100, 100, session::commit) { onChange(minOf(it, from), it, softness) }
    PlainSlider(R.string.mask_softness, softness, 0..100, 20, session::commit) { onChange(from, to, it) }
}

@Composable
private fun ColorsPart(session: EditorSession, state: EditorState, shape: Shape.Colors) {
    val places = state.places
    val tint = LocalColors.current.tint
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).scrollsSideways().selectableGroup(), verticalAlignment = Alignment.CenterVertically) {
            shape.colors.forEachIndexed { index, color ->
                Swatch(
                    Color(0xFF000000 or color.toLong()), stringResource(R.string.mask_picked_color, index + 1),
                    index == places.color && !places.picksColor,
                ) {
                    places.color = index
                    places.picksColor = false
                }
            }
            if (shape.colors.size < Shape.Colors.LIMIT) {
                BareKey({ places.picksColor = !places.picksColor }) {
                    Icon(
                        R.drawable.ic_eyedropper,
                        if (places.picksColor) Modifier.border(2.dp, tint, CircleShape).padding(6.dp) else Modifier,
                        size = if (places.picksColor) 38.dp else 26.dp, color = tint, description = stringResource(R.string.pick_color),
                    )
                }
            }
        }
        if (shape.colors.size > 1) {
            TextKey(stringResource(R.string.pick_remove), {
                val left = shape.colors.filterIndexed { index, _ -> index != places.color }
                places.color = 0
                places.put(session, shape.copy(colors = left))
                session.commit()
            })
        }
    }
    if (shape.colors.isEmpty()) return Note(R.string.mask_color_hint)
    PlainSlider(R.string.mask_range, shape.range, 0..100, 50, session::commit) { places.put(session, shape.copy(range = it)) }
}

/** The switch under the area of a mask. */
@Composable
internal fun MaskSwitch(session: EditorSession, state: EditorState) {
    val places = state.places
    val edits = session.edits
    if (places.isChoosing(edits)) return Spacer(Modifier)
    val part = places.partIn(edits)
    if (part?.shape is Shape.Painted) {
        return SwitchLine(stringResource(R.string.mask_snap), places.brushSnaps, { places.brushSnaps = it })
    }
    // What is not on the photo yet cannot be turned around.
    if (places.draft != null) return Spacer(Modifier)
    val mask = places.maskIn(edits) ?: return
    val change = { next: (Mask) -> Mask -> session.apply(session.edits.with(places.placeOf(session.edits), next)) }
    if (part == null) {
        SwitchLine(stringResource(R.string.mask_invert), mask.inverted, { on -> change { it.copy(inverted = on) } })
    } else {
        SwitchLine(stringResource(R.string.mask_outside), part.inverted, { on ->
            change { it.copy(parts = it.parts.map { one -> if (one === part) one.copy(inverted = on) else one }) }
        })
    }
}
