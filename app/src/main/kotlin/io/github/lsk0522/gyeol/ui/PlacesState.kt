package io.github.lsk0522.gyeol.ui

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import io.github.lsk0522.gyeol.core.edit.Edits
import io.github.lsk0522.gyeol.core.edit.Join
import io.github.lsk0522.gyeol.core.edit.Mask
import io.github.lsk0522.gyeol.core.edit.MaskPart
import io.github.lsk0522.gyeol.core.edit.Repair
import io.github.lsk0522.gyeol.core.edit.Shape
import io.github.lsk0522.gyeol.core.edit.Stroke
import io.github.lsk0522.gyeol.edit.EditTarget
import kotlin.math.pow
import kotlin.math.roundToInt

/** Whether the AI may look at photos, and how to let it. */
internal class Ai(val isOn: Boolean, val turnOn: () -> Unit)

internal val LocalAi = staticCompositionLocalOf { Ai(true) {} }

/** Where the shape that is chosen next goes: into a mask of its own, or together with the chosen one. */
internal data class Next(val isNew: Boolean, val join: Join = Join.ADD)

/** What was chosen in the tools that change only some places of the photo. */
@Stable
internal class PlacesState {
    /** Which mask is chosen. */
    var mask by mutableIntStateOf(0)
        private set

    /** Which part of it is being changed. Null while it is about the whole mask. */
    var part by mutableStateOf<Int?>(null)
        private set

    /** Something that starts with a touch on the photo, so it is not among the edits yet. */
    var draft by mutableStateOf<MaskPart?>(null)
        private set

    /** Not null while a shape is being chosen, and until [draft] has its place. */
    var next by mutableStateOf<Next?>(null)
        private set

    var showsArea by mutableStateOf(true)
    var showsDepth by mutableStateOf(false)

    var brushSize by mutableIntStateOf(24)
    var brushFeather by mutableIntStateOf(50)
    var brushFlow by mutableIntStateOf(100)
    var brushErases by mutableStateOf(false)
    var brushSnaps by mutableStateOf(true)

    /** Which of the colours in a colour range is chosen, and whether touching the photo adds one. */
    var color by mutableIntStateOf(0)
    var picksColor by mutableStateOf(false)

    /** Whether things to erase are touched instead of painted. */
    var erasesTouched by mutableStateOf(false)
    var eraseSize by mutableIntStateOf(30)
    var patchSize by mutableIntStateOf(18)
    var patchFeather by mutableIntStateOf(50)
    var patchOpacity by mutableIntStateOf(100)

    /** The chosen one of the places that were repaired. */
    var repair by mutableStateOf<Repair?>(null)

    /** Whether faint spots are made plain to see. */
    var showsDust by mutableStateOf(false)

    /** Whether the last search for red eyes found none. */
    var foundNoEyes by mutableStateOf(false)

    fun enter(panel: Panel) {
        repair = null
        foundNoEyes = false
        picksColor = false
        showsArea = panel == Panel.MASK_AREA
        if (panel != Panel.MASK_AREA) {
            part = null
            draft = null
            next = null
        }
        if (panel != Panel.BLUR) showsDepth = false
        showsDust = false
    }

    fun isChoosing(edits: Edits): Boolean = draft == null && (next != null || edits.masks.isEmpty())

    fun choose(next: Next?) {
        this.next = next
        draft = null
        part = null
    }

    fun select(mask: Int) {
        choose(null)
        this.mask = mask
        showsArea = true
    }

    /** Opens a part of the mask to change it, or closes it. */
    fun open(part: Int?) {
        this.part = part
        if (draft != null) choose(null)
        color = 0
        picksColor = false
    }

    fun placeOf(edits: Edits): Int = mask.coerceIn(0, maxOf(0, edits.masks.lastIndex))

    /** The chosen mask. Null while a new one is being made. */
    fun maskIn(edits: Edits): Mask? = if (next?.isNew == true) null else edits.masks.getOrNull(placeOf(edits))

    /** The part that is being changed. */
    fun partIn(edits: Edits): MaskPart? = draft ?: part?.let { maskIn(edits)?.parts?.getOrNull(it) }

    /** Waits for a touch on the photo to make something of [shape]. */
    fun draft(shape: Shape, edits: Edits) {
        val next = next ?: Next(isNew = edits.masks.isEmpty())
        this.next = next
        draft = MaskPart(shape, next.join)
        part = null
        color = 0
        picksColor = shape is Shape.Colors
        brushErases = false
        showsArea = true
    }

    /** Adds [shape] to the edits, or puts it in the place of the part that is being changed. */
    fun put(target: EditTarget, shape: Shape) {
        val edits = target.edits
        val place = part
        if (draft == null && next == null && place != null && partIn(edits) != null) {
            return target.change(edits.with(placeOf(edits)) { mask ->
                mask.copy(parts = mask.parts.mapIndexed { index, old -> if (index == place) old.copy(shape = shape) else old })
            })
        }
        val new = (draft ?: MaskPart(shape, next?.join ?: Join.ADD)).copy(shape = shape)
        if (next?.isNew != false || edits.masks.isEmpty()) {
            if (edits.masks.size >= Mask.LIMIT) return
            // Nothing comes before the first part that it could be taken from.
            target.change(edits.withMasks(edits.masks + Mask(listOf(new.copy(join = Join.ADD)))))
            mask = edits.masks.size
            part = 0
        } else {
            val old = placeOf(edits)
            target.change(edits.with(old) { it.copy(parts = it.parts + new) })
            part = edits.masks[old].parts.size
        }
        draft = null
        next = null
        showsArea = true
        if (!shape.isShapedByHand) part = null
    }

    /** How things are now, to go back to when a touch turns out to be something else. */
    fun remember(): () -> Unit {
        val (mask, part, draft, next) = listOf(mask, part, draft, next)
        return {
            this.mask = mask as Int
            this.part = part as Int?
            this.draft = draft as MaskPart?
            this.next = next as Next?
        }
    }

    fun save(): IntArray = intArrayOf(
        mask, part ?: -1, next?.let { it.join.ordinal * 2 + if (it.isNew) 1 else 0 } ?: -1,
        showsArea.toInt(), showsDepth.toInt(), brushSize, brushFeather, brushFlow, brushErases.toInt(), brushSnaps.toInt(),
        color, erasesTouched.toInt(), eraseSize, patchSize, patchFeather, patchOpacity,
    )

    fun restore(saved: IntArray) {
        mask = saved[0]
        part = saved[1].takeIf { it >= 0 }
        next = saved[2].takeIf { it >= 0 }?.let { Next(it % 2 == 1, Join.entries[it / 2]) }
        showsArea = saved[3] == 1
        showsDepth = saved[4] == 1
        brushSize = saved[5]
        brushFeather = saved[6]
        brushFlow = saved[7]
        brushErases = saved[8] == 1
        brushSnaps = saved[9] == 1
        color = saved[10]
        erasesTouched = saved[11] == 1
        eraseSize = saved[12]
        patchSize = saved[13]
        patchFeather = saved[14]
        patchOpacity = saved[15]
    }

    private fun Boolean.toInt() = if (this) 1 else 0
}

/** Whether there is more to say about it than what it is called. */
internal val Shape.isShapedByHand: Boolean get() = this !is Shape.Found && this !is Shape.Person

internal fun Edits.with(place: Int, change: (Mask) -> Mask): Edits =
    withMasks(masks.mapIndexed { index, mask -> if (index == place) change(mask) else mask })

/** The radius for a brush size from 1 to 100, in the units of a [Stroke]. Small sizes are finer apart. */
internal fun brushRadius(size: Int): Int = (30 + 1970 * (size / 100f).pow(1.3f)).roundToInt()

/** The size that [brushRadius] made [radius] of. */
internal fun brushSize(radius: Int): Int =
    (((radius - 30).coerceAtLeast(0) / 1970f).pow(1 / 1.3f) * 100).roundToInt().coerceIn(1, 100)

/** The edits of one mask of a photo, for the tools that also change the whole photo. */
internal class MaskTarget(private val whole: EditTarget, private val place: Int) : EditTarget {
    override val edits: Edits get() = whole.edits.masks.getOrNull(place)?.edits ?: Edits()
    override fun change(edits: Edits) = whole.change(whole.edits.with(place) { it.copy(edits = edits) })
    override fun commit() = whole.commit()
    override fun apply(edits: Edits) = whole.apply(whole.edits.with(place) { it.copy(edits = edits) })
}
