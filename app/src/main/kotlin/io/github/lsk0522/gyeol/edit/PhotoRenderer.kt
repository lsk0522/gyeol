package io.github.lsk0522.gyeol.edit

import android.content.res.Resources
import android.graphics.Bitmap
import android.opengl.GLES30
import android.opengl.GLUtils
import androidx.annotation.RawRes
import androidx.compose.ui.geometry.Rect
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.edit.ABERRATION_STEP
import io.github.lsk0522.gyeol.core.edit.Adjustment
import io.github.lsk0522.gyeol.core.edit.ColorCube
import io.github.lsk0522.gyeol.core.edit.ColorTables
import io.github.lsk0522.gyeol.core.edit.Edits
import io.github.lsk0522.gyeol.core.edit.Exposure
import io.github.lsk0522.gyeol.core.edit.GlowMap
import io.github.lsk0522.gyeol.core.edit.LensBlur
import io.github.lsk0522.gyeol.core.edit.LocalMaps
import io.github.lsk0522.gyeol.core.edit.Mask
import io.github.lsk0522.gyeol.core.edit.MaskMap
import io.github.lsk0522.gyeol.core.edit.NoisePass
import io.github.lsk0522.gyeol.core.edit.Picture
import io.github.lsk0522.gyeol.core.edit.Placement
import io.github.lsk0522.gyeol.core.edit.ToneTable
import io.github.lsk0522.gyeol.core.edit.WhiteBalance
import io.github.lsk0522.gyeol.core.edit.noisePasses
import io.github.lsk0522.gyeol.core.edit.recoloring
import io.github.lsk0522.gyeol.core.edit.shade
import io.github.lsk0522.gyeol.core.edit.toValue
import io.github.lsk0522.gyeol.core.edit.withFilterEffects
import io.github.lsk0522.gyeol.library.EditablePhoto
import io.github.lsk0522.gyeol.raw.FinePixels
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt

/** A part of a picture, measured against its width and height: 0 is left or top, 1 is right or bottom. */
data class Region(val left: Float, val top: Float, val width: Float, val height: Float) {
    companion object {
        val All = Region(0f, 0f, 1f, 1f)
    }
}

/**
 * What a blurred background is made from.
 *
 * @property photo a small copy of all of the photo
 * @property depth how near everything is
 */
class LensSource(val photo: Bitmap, val depth: MaskMap)

/** A mask to mark on top of the picture, and the colour for it as red, green and blue. */
data class Overlay(val area: Mask, val tint: Triple<Float, Float, Float>)

/**
 * One rectangle to draw of an edited photo.
 *
 * @property placement where the result comes from in the photo
 * @property region the part of the result to draw, into [width] x [height] pixels
 * @property scale drawn pixels for each pixel of the full photo
 * @property frame the part of the result that is kept, when its surroundings are drawn too
 */
data class Tile(
    val placement: Placement, val region: Region, val width: Int, val height: Int, val scale: Float,
    val frame: Region = Region.All,
)

/**
 * Applies [Edits] to a photo on the graphics chip. The screen and saved files both come from here, so they match.
 *
 * Must be made, used and forgotten on one thread with a [GlContext].
 *
 * @param colorFiles finds a colour file that the user has opened
 */
class PhotoRenderer(private val resources: Resources, colorFiles: (String) -> ColorCube?) {
    private val frame = Program(R.raw.frame)
    private val denoise = Program(R.raw.denoise)
    private val develop = Program(R.raw.develop)
    private val show = Program(R.raw.show)
    private val prepareLens by lazy { Program(R.raw.lens_prepare) }
    private val blurLens by lazy { Program(R.raw.lens_blur) }
    private val smoothLens by lazy { Program(R.raw.lens_smooth) }
    private val mixLens by lazy { Program(R.raw.lens_mix) }
    private val overlay by lazy { Program(R.raw.overlay) }

    /** The largest picture this chip can hold, along each side. */
    val largestTexture: Int = IntArray(1).also { GLES30.glGetIntegerv(GLES30.GL_MAX_TEXTURE_SIZE, it, 0) }[0]

    private var photo: Texture? = null
    private var photoPart = Region.All

    /** The width of the photo divided by its height. */
    private var aspect = 1f
    private var tones: Texture? = null
    private var details: Texture? = null
    private var haze = FloatArray(3)

    /** A small copy of the photo, for effects that spread over it. */
    private var picture: Picture? = null

    private val colorTables = ColorTables(colorFiles)

    // Each mask has values of its own, so there can be several of these.
    private val tables = Shelf<Edits>()
    private val recolors = Shelf<Edits?>()
    private val glows = Shelf<Edits>()

    /** Which places each mask means, by what decides it. */
    private val masks = HashMap<Mask, Texture>()

    private var lensPhoto: Texture? = null
    private var lensDepth: Texture? = null
    private var blurred: Texture? = null
    private var blurredFor: LensBlur? = null

    // The photo cut to size and free of noise, kept while only light and colour change.
    private var framed: Texture? = null
    private var framedFor: FramedFor? = null
    private var spare: Texture? = null
    private var lensed: Texture? = null
    private var lensedFor: Pair<LensBlur, Boolean>? = null

    /** What the masks made of it, kept while only the values for the whole photo change. */
    private var masked: Texture? = null
    private var maskedFor: List<Mask>? = null
    private var maskedSpare: Texture? = null
    private val calmed = arrayOfNulls<Texture>(2)
    private var developed: Texture? = null
    private var marked: Texture? = null
    private var result: Texture? = null

    private data class FramedFor(val tile: Tile, val passes: List<NoisePass>, val fringe: Pair<Float, Float>)

    /** The last few textures that were worked out for some settings. */
    private class Shelf<K> {
        private val all = LinkedHashMap<K, Texture>(8, 0.75f, true)

        fun get(settings: K, make: () -> Texture): Texture {
            all[settings]?.let { return it }
            if (all.size >= MOST) all.remove(all.keys.first())?.delete()
            return make().also { all[settings] = it }
        }

        fun clear() {
            all.values.forEach { it.delete() }
            all.clear()
        }

        private companion object {
            const val MOST = 12
        }
    }

    /** Whether this chip can draw brighter than white, which it takes to get everything out of a raw photo. */
    private val canGoBeyondWhite: Boolean = GLES30.glGetString(GLES30.GL_EXTENSIONS).orEmpty().split(' ')
        .any { it == "GL_EXT_color_buffer_half_float" || it == "GL_EXT_color_buffer_float" }

    /** Whether everything is drawn with as many steps between dark and bright as the chip can. */
    var isDeep = false

    /** The brightest light in the photo, where 1 is white. */
    private var headroom = 1f
    private val top: Float get() = toValue(headroom)

    /** The [Exposure.rollOff] that made the photo look as it does without any edits. */
    private val heldBack: Float get() = Exposure(0, headroom).rollOff

    /**
     * Uses [photo], or only [part] of its pixels. [shrinks] says whether it will be drawn much smaller.
     *
     * One that has [EditablePhoto.fine] pixels cannot be drawn before [setMaps].
     */
    fun setPhoto(photo: EditablePhoto, part: android.graphics.Rect? = null, shrinks: Boolean = false) {
        val bitmap = photo.bitmap
        val region = part?.let {
            Region(
                it.left.toFloat() / bitmap.width, it.top.toFloat() / bitmap.height,
                it.width().toFloat() / bitmap.width, it.height().toFloat() / bitmap.height,
            )
        } ?: Region.All
        aspect = photo.width.toFloat() / photo.height
        val fine = photo.fine
        if (fine != null && canGoBeyondWhite) {
            setPhoto(fine, part ?: android.graphics.Rect(0, 0, fine.width, fine.height), region, shrinks)
        } else {
            val source = if (part == null) bitmap else Bitmap.createBitmap(bitmap, part.left, part.top, part.width(), part.height())
            setPhoto(source, region, shrinks)
            if (source !== bitmap) source.recycle()
        }
    }

    private fun setPhoto(pixels: FinePixels, part: android.graphics.Rect, region: Region, shrinks: Boolean) {
        photo?.delete()
        val texture = Texture(part.width(), part.height())
        val rows = pixels.values.duplicate()
        rows.position((part.top * pixels.width + part.left) * FinePixels.BYTES_PER_PIXEL)
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 2)
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ROW_LENGTH, pixels.width)
        GLES30.glTexImage2D(
            GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGB16F, texture.width, texture.height, 0,
            GLES30.GL_RGB, GLES30.GL_HALF_FLOAT, rows,
        )
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ROW_LENGTH, 0)
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 4)
        photo = if (shrinks) {
            // Chips make smaller copies only of what they can also draw into.
            val copy = Texture(texture.width, texture.height).apply { hold(GLES30.GL_RGBA16F, withSmaller = true) }
            copy(texture, copy)
            texture.delete()
            copy.apply { makeSmaller() }
        } else {
            texture
        }
        headroom = pixels.headroom
        photoPart = region
        framedFor = null
        checkGl("load the raw photo")
    }

    private fun copy(from: Texture, to: Texture) = show.run(to, "photo" to from) {
        region("area", Region.All)
        // Places that the photo does not reach are saved as white paper.
        floats("background", floatArrayOf(1f, 1f, 1f))
        int("isWide", 0)
        int("warnings", 0)
        int("toScreen", 0)
        float("corner", 0f)
    }

    /** Uses [bitmap], which holds [part] of the photo. [shrinks] says whether it will be drawn much smaller. */
    fun setPhoto(bitmap: Bitmap, part: Region = Region.All, shrinks: Boolean = false) {
        photo?.delete()
        headroom = 1f
        val texture = Texture(bitmap.width, bitmap.height)
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bitmap, 0)
        if (shrinks) {
            GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
        }
        photo = texture
        photoPart = part
        framedFor = null
        checkGl("load the photo")
    }

    /** Uses the texture [id], which belongs to somebody else and holds all of a picture with its top row first. */
    fun setPicture(id: Int, width: Int, height: Int) {
        photo?.delete()
        photo = Texture(width, height, id)
        photoPart = Region.All
        framedFor = null
    }

    /** @param picture the small copy that [maps] were made from */
    fun setMaps(maps: LocalMaps, picture: Picture) {
        this.picture = picture
        glows.clear()
        maskedFor = null
        tones?.delete()
        details?.delete()
        tones = floats(maps.width, maps.height, maps.tones)
        details = floats(maps.width, maps.height, maps.details)
        haze = maps.haze
        checkGl("load the maps")
    }

    /**
     * Uses [maps] for masks from now on, by [Mask.area]. Those that are already known can be left out of it.
     *
     * @param wanted the areas that are still needed. All others are forgotten.
     */
    fun setMasks(maps: Map<Mask, MaskMap>, wanted: Set<Mask> = maps.keys) {
        if (maps.isEmpty() && masks.keys.all { it in wanted }) return
        (masks.keys - wanted + maps.keys).forEach { masks.remove(it)?.delete() }
        for ((area, map) in maps) masks[area] = floats(map.width, map.height, map.lines)
        maskedFor = null
        checkGl("load the masks")
    }

    fun hasMask(area: Mask) = area in masks

    /** What to blur the background with, or null to leave it sharp. */
    fun setLens(source: LensSource?) {
        listOf(lensPhoto, lensDepth, blurred).forEach { it?.delete() }
        lensPhoto = null
        lensDepth = null
        blurred = null
        blurredFor = null
        lensedFor = null
        maskedFor = null
        if (source == null) return
        lensPhoto = Texture(source.photo.width, source.photo.height)
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, source.photo, 0)
        lensDepth = floats(source.depth.width, source.depth.height, source.depth.lines)
        checkGl("load the depth")
    }

    val hasLens: Boolean get() = lensPhoto != null

    /** Frees everything that belongs to one photo. */
    fun forget() {
        setLens(null)
        setMasks(emptyMap())
        listOf(tables, recolors, glows).forEach { it.clear() }
        listOf(photo, tones, details, framed, spare, lensed, masked, maskedSpare, calmed[0], calmed[1], developed, marked)
            .forEach { it?.delete() }
        photo = null
        tones = null
        details = null
        picture = null
        framed = null
        framedFor = null
        spare = null
        lensed = null
        masked = null
        maskedSpare = null
        calmed.fill(null)
        developed = null
        marked = null
        result = null
    }

    /** Moves the grain. A video needs another place for each frame, or the grain would stick to the screen. */
    var grainPlace = 0f to 0f

    /**
     * Draws [tile] off screen. [read] and [show] then use it.
     *
     * Masks and a blurred background are left out while [setMasks] and [setLens] have not brought what they need.
     *
     * @param showsDepth how near everything is, instead of the photo
     */
    fun draw(edits: Edits, tile: Tile, mark: Overlay? = null, showsDepth: Boolean = false) {
        drawAll(edits.withFilterEffects(), tile, showsDepth)
        val area = mark?.let { masks[it.area] } ?: return
        val target = fitting(marked, tile).also { marked = it }
        overlay.run(target, "photo" to result!!, "sharp" to framed!!, "mask" to area) {
            place(tile)
            floats("tint", mark.tint.toList().toFloatArray())
            float("heldBack", heldBack)
        }
        result = target
        checkGl("mark a mask")
    }

    private fun drawAll(edits: Edits, tile: Tile, showsDepth: Boolean) {
        val source = checkNotNull(photo) { "No photo" }
        val fringe = if (edits[Adjustment.ABERRATION] == 0) {
            0f to 0f
        } else {
            edits[Adjustment.ABERRATION_RED] * ABERRATION_STEP to edits[Adjustment.ABERRATION_BLUE] * ABERRATION_STEP
        }
        val passes = edits.noisePasses(tile.scale)
        val wanted = FramedFor(tile, passes, fringe)
        if (wanted != framedFor) {
            var target = fitting(framed, tile).also { framed = it }
            frame.run(target, "photo" to source) {
                place(tile)
                region("loaded", photoPart)
                floats("fringe", floatArrayOf(fringe.first, fringe.second))
            }
            for (pass in passes) {
                val next = fitting(spare, tile).also { spare = it }
                denoise(target, next, pass)
                spare = target
                framed = next
                target = next
            }
            framedFor = wanted
            lensedFor = null
            maskedFor = null
        }
        val sharp = checkNotNull(framed)
        val before = blurred(edits, tile, sharp, showsDepth)
        // Without the maps there is nothing to judge the surroundings by, so the photo waits as it is.
        result = if ((edits.changesColors || headroom > 1) && tones != null && !showsDepth) {
            val from = masked(edits, tile, before)
            val target = fitting(developed, tile).also { developed = it }
            develop(edits.withMasks(emptyList()), tile, target, from, before)
            target
        } else {
            before
        }
        checkGl("draw")
    }

    private fun denoise(from: Texture, to: Texture, pass: NoisePass) = denoise.run(to, "photo" to from) {
        int("reach", pass.reach)
        float("brightnessLimit", pass.brightnessLimit)
        float("colorLimit", pass.colorLimit)
        float("colorEdge", pass.colorEdge)
        float("top", top)
    }

    /** [sharp] with its background out of focus, if that is wanted. */
    private fun blurred(edits: Edits, tile: Tile, sharp: Texture, showsDepth: Boolean): Texture {
        val whole = lensPhoto ?: return sharp
        val depth = lensDepth ?: return sharp
        val blur = LensBlur.of(edits) ?: LensBlur.of(edits.with(Adjustment.LENS_BLUR, 1)).takeIf { showsDepth } ?: return sharp
        val radius = blur.radius * maxOf(whole.width, whole.height)
        if (blur != blurredFor) {
            val prepared = Texture(whole.width, whole.height).apply { hold(GLES30.GL_RGBA8, withSmaller = true) }
            prepareLens.run(prepared, "photo" to whole, "depth" to depth) {
                float("focus", blur.focus)
                float("range", blur.range)
            }
            prepared.makeSmaller()
            val target = blurred ?: Texture(whole.width, whole.height).apply { hold(GLES30.GL_RGB10_A2) }.also { blurred = it }
            val rough = Texture(whole.width, whole.height).apply { hold(GLES30.GL_RGB10_A2) }
            blurLens.run(rough, "photo" to prepared) {
                float("radius", radius)
                float("lights", blur.lights)
                int("shape", blur.shape.ordinal)
            }
            smoothLens.run(target, "blurred" to rough, "photo" to prepared) { float("radius", radius) }
            rough.delete()
            prepared.delete()
            blurredFor = blur
            lensedFor = null
        }
        val target = fitting(lensed, tile).also { lensed = it }
        if (lensedFor != blur to showsDepth) {
            mixLens.run(target, "photo" to sharp, "blurred" to blurred!!, "depth" to depth) {
                place(tile)
                float("focus", blur.focus)
                float("range", blur.range)
                float("radius", radius)
                int("showsDepth", if (showsDepth) 1 else 0)
                float("heldBack", heldBack)
                float("top", top)
            }
            lensedFor = blur to showsDepth
            maskedFor = null
        }
        return target
    }

    /** [before] with what every mask does, one after the other. */
    private fun masked(edits: Edits, tile: Tile, before: Texture): Texture {
        val active = edits.masks.filter { it.changesSomething && it.area in masks }
        if (active.isEmpty()) return before
        if (active == maskedFor) return masked!!
        var under = before
        for (mask in active) {
            var from = under
            for (pass in mask.edits.noisePasses(tile.scale)) {
                // Takes turns between two, so that nothing is read and written at once.
                val place = if (from === calmed[0]) 1 else 0
                val next = fitting(calmed[place], tile).also { calmed[place] = it }
                denoise(from, next, pass)
                from = next
            }
            val target = fitting(maskedSpare, tile)
            develop(mask.edits, tile, target, from, before, under, masks.getValue(mask.area), mask.strength / 100f)
            maskedSpare = masked
            masked = target
            under = target
        }
        maskedFor = active
        return under
    }

    /**
     * Applies light, colour and detail to [from].
     *
     * @param before what the maps and the masks go by
     * @param under what stays where [mask] is not
     */
    private fun develop(
        edits: Edits, tile: Tile, target: Texture, from: Texture, before: Texture,
        under: Texture = from, mask: Texture? = null, strength: Float = -1f,
    ) {
        val table = tables.get(edits) { floats(ToneTable.SIZE, 1, ToneTable(edits, headroom).values) }
        val recoloring = edits.recoloring
        val recolor = recolors.get(recoloring) { cube(recoloring?.let(colorTables::of) ?: ColorCube(2, FloatArray(24))) }
        val glow = if (edits[Adjustment.GLOW] == 0) null else GlowMap.settings(edits).let { settings ->
            glows.get(settings) { GlowMap.of(picture!!, settings).let { floats(it.width, it.height, it.light) } }
        }
        val limit = if (mask == null) 1f else headroom
        val exposure = Exposure(edits[Adjustment.EXPOSURE], headroom, limit)
        develop.run(
            target, "photo" to from, "tones" to tones!!, "details" to details!!, "table" to table,
            "recolor" to recolor, "glow" to (glow ?: tones!!),
            "before" to before, "under" to under, "mask" to (mask ?: tones!!),
        ) {
            place(tile)
            float("masked", strength)
            float("heldBack", heldBack)
            float("top", toValue(limit))
            // Whatever is drawn on needs finer steps than what is saved.
            float("ditherStep", if (mask == null && !isDeep) 1 / 255f else 1 / 1023f)
            int("recolors", if (recoloring != null) 1 else 0)
            float("glowAmount", if (glow != null) 1.5f * edits.amount(Adjustment.GLOW) else 0f)
            float("curveSaturation", edits.amount(Adjustment.CURVE_SATURATION))
            placeEffects(edits, tile)
            floats("haze", haze)
            val (shade, shadeFar) = edits.shade
            floats("shade", floatArrayOf(shade, shadeFar, aspect))
            floats("balance", WhiteBalance(edits[Adjustment.TEMPERATURE], edits[Adjustment.TINT]).gains())
            float("gain", exposure.gain)
            float("rollOff", exposure.rollOff)
            float("dehaze", edits.amount(Adjustment.DEHAZE))
            float("clarity", edits.amount(Adjustment.CLARITY))
            float("textureAmount", edits.amount(Adjustment.TEXTURE))
            float("vibrance", edits.amount(Adjustment.VIBRANCE))
            float("saturation", edits.amount(Adjustment.SATURATION))
            float("sharpen", edits.amount(Adjustment.SHARPEN))
            float("sharpenRadius", edits[Adjustment.SHARPEN_RADIUS] / 10f * tile.scale)
            float("sharpenDetail", edits.amount(Adjustment.SHARPEN_DETAIL))
            float("sharpenMask", edits.amount(Adjustment.SHARPEN_MASK))
            // Whole pixels from the corner of the result.
            val left = (tile.region.left * tile.width / tile.region.width).roundToInt()
            val top = (tile.region.top * tile.height / tile.region.height).roundToInt()
            floats("ditherStart", floatArrayOf(left.toFloat(), top.toFloat()))
        }
    }

    private fun Program.placeEffects(edits: Edits, tile: Tile) {
        val width = tile.width / tile.region.width / tile.scale
        val height = tile.height / tile.region.height / tile.scale
        float("scale", tile.scale)
        floats("size", floatArrayOf(width, height))
        region("frame", tile.frame)
        fun reach(range: Adjustment) = 1 - cos((15 + 45 * edits.amount(range)) * PI.toFloat() / 180)
        floats(
            "defringe", floatArrayOf(edits.amount(Adjustment.DEFRINGE_PURPLE), edits.amount(Adjustment.DEFRINGE_GREEN)),
        )
        floats(
            "defringeReach",
            floatArrayOf(reach(Adjustment.DEFRINGE_PURPLE_RANGE), reach(Adjustment.DEFRINGE_GREEN_RANGE)),
        )
        float("defringeRadius", (4 * tile.scale).coerceAtLeast(1f))
        float("vignette", edits.amount(Adjustment.VIGNETTE))
        float("vignetteMiddle", edits.amount(Adjustment.VIGNETTE_MIDDLE))
        float("vignetteRoundness", edits.amount(Adjustment.VIGNETTE_ROUNDNESS))
        float("vignetteFeather", edits.amount(Adjustment.VIGNETTE_FEATHER))
        float("vignetteHighlights", edits.amount(Adjustment.VIGNETTE_HIGHLIGHTS))
        float("grain", edits.amount(Adjustment.GRAIN))
        // Measured against the photo, so that it looks alike on photos with few and with many pixels.
        float("grainCell", maxOf(width, height) * (0.0003f + 0.0022f * edits.amount(Adjustment.GRAIN_SIZE)))
        floats("grainPlace", floatArrayOf(grainPlace.first, grainPlace.second))
        float("grainRoughness", edits.amount(Adjustment.GRAIN_ROUGHNESS))
    }

    /**
     * Puts the last drawn tile into [area] of the current window, which is [width] x [height] pixels.
     *
     * @param window a framebuffer that is used in place of the window
     */
    fun show(
        width: Int, height: Int, area: Region, background: FloatArray, isWide: Boolean, warnings: Boolean, window: Int = 0,
    ) {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, window)
        GLES30.glViewport(0, 0, width, height)
        show.draw("photo" to checkNotNull(result) { "Nothing drawn" }) {
            region("area", area)
            floats("background", background)
            int("isWide", if (isWide) 1 else 0)
            int("warnings", if (warnings) 1 else 0)
            int("toScreen", 1)
            float("corner", 0f)
        }
        checkGl("show")
    }

    /** Lays the last drawn tile over what is there, in [area] of a window that is [height] pixels high. */
    fun showOnTop(height: Int, area: Rect, corner: Float, background: FloatArray, isWide: Boolean) {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(
            area.left.roundToInt(), height - area.bottom.roundToInt(), area.width.roundToInt(), area.height.roundToInt(),
        )
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFuncSeparate(
            GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA, GLES30.GL_ZERO, GLES30.GL_ONE,
        )
        show.draw("photo" to checkNotNull(result) { "Nothing drawn" }) {
            region("area", Region.All)
            floats("background", background)
            int("isWide", if (isWide) 1 else 0)
            int("warnings", 0)
            int("toScreen", 1)
            float("corner", corner)
            floats("shape", floatArrayOf(area.width, area.height))
        }
        GLES30.glDisable(GLES30.GL_BLEND)
        checkGl("show on top")
    }

    /** The last drawn tile as pixels, row by row from the top, four bytes each: red, green, blue, alpha. */
    fun read(): ByteBuffer {
        val drawn = checkNotNull(result) { "Nothing drawn" }
        // The working format has finer colours than a photo, so the chip rounds them on the way out.
        val target = Texture(drawn.width, drawn.height)
        GLES30.glTexStorage2D(GLES30.GL_TEXTURE_2D, 1, GLES30.GL_RGBA8, drawn.width, drawn.height)
        copy(drawn, target)
        checkGl("round")
        val pixels = ByteBuffer.allocateDirect(drawn.width * drawn.height * 4).order(ByteOrder.nativeOrder())
        GLES30.glReadPixels(0, 0, drawn.width, drawn.height, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, pixels)
        target.delete()
        checkGl("read")
        return pixels
    }

    /** Like [read], but with 0 to 1 for red, green, blue and alpha, in finer steps than bytes have. */
    fun readDeep(): FloatBuffer {
        val drawn = checkNotNull(result) { "Nothing drawn" }
        val room = drawn.width * drawn.height * 4
        if (!canGoBeyondWhite) {
            val bytes = read()
            return FloatBuffer.allocate(room).apply {
                repeat(room) { put((bytes.get(it).toInt() and 0xFF) / 255f) }
                rewind()
            }
        }
        // What was drawn without the last step, or from a photo of another kind, is not always in this format.
        val target = Texture(drawn.width, drawn.height).apply { hold(GLES30.GL_RGBA16F) }
        copy(drawn, target)
        val pixels = ByteBuffer.allocateDirect(room * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        GLES30.glReadPixels(0, 0, drawn.width, drawn.height, GLES30.GL_RGBA, GLES30.GL_FLOAT, pixels)
        target.delete()
        checkGl("read finely")
        return pixels
    }

    /** @param values four numbers for each place, or three */
    private fun floats(width: Int, height: Int, values: FloatArray): Texture {
        val texture = Texture(width, height)
        val hasFour = values.size == width * height * 4
        GLES30.glTexImage2D(
            GLES30.GL_TEXTURE_2D, 0, if (hasFour) GLES30.GL_RGBA16F else GLES30.GL_RGB16F, width, height, 0,
            if (hasFour) GLES30.GL_RGBA else GLES30.GL_RGB, GLES30.GL_FLOAT, FloatBuffer.wrap(values),
        )
        return texture
    }

    /** The layers of a cube one below the other, because older chips lose all but the first layer of a real one. */
    private fun cube(cube: ColorCube): Texture = floats(cube.size, cube.size * cube.size, cube.moves())

    /** [old] when it has the right size, or else a new one in its place. */
    private fun fitting(old: Texture?, tile: Tile): Texture {
        if (old != null && old.width == tile.width && old.height == tile.height) return old
        old?.delete()
        return Texture(tile.width, tile.height).apply {
            hold(if (headroom > 1 || isDeep && canGoBeyondWhite) GLES30.GL_RGBA16F else GLES30.GL_RGB10_A2)
        }
    }

    /** A picture on the graphics chip. Making one also selects it, so it can be filled right away. */
    private class Texture(val width: Int, val height: Int, private val borrowed: Int = 0) {
        val id = if (borrowed != 0) borrowed else IntArray(1).also { GLES30.glGenTextures(1, it, 0) }[0]

        init {
            if (borrowed == 0) prepare()
        }

        private fun prepare() {
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, id)
            for (side in intArrayOf(GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_TEXTURE_WRAP_T)) {
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, side, GLES30.GL_CLAMP_TO_EDGE)
            }
            for (filter in intArrayOf(GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_TEXTURE_MAG_FILTER)) {
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, filter, GLES30.GL_LINEAR)
            }
        }

        /** Makes room for a picture that is going to be drawn, and for [smaller copies][makeSmaller] of it. */
        fun hold(format: Int, withSmaller: Boolean = false) {
            val levels = if (withSmaller) 32 - Integer.numberOfLeadingZeros(maxOf(width, height)) else 1
            GLES30.glTexStorage2D(GLES30.GL_TEXTURE_2D, levels, format, width, height)
        }

        fun makeSmaller() {
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, id)
            GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
        }

        /** Each picture that is drawn into has its own, because pictures take turns being read and drawn. */
        private var target = 0

        /** Everything drawn from now on ends up in this picture. */
        fun drawInto() {
            if (target != 0) {
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, target)
            } else {
                target = IntArray(1).also { GLES30.glGenFramebuffers(1, it, 0) }[0]
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, target)
                GLES30.glFramebufferTexture2D(
                    GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, id, 0,
                )
            }
            GLES30.glViewport(0, 0, width, height)
        }

        fun delete() {
            if (target != 0) GLES30.glDeleteFramebuffers(1, intArrayOf(target), 0)
            if (borrowed == 0) GLES30.glDeleteTextures(1, intArrayOf(id), 0)
        }
    }

    private inner class Program(@RawRes fragment: Int) {
        private val id = GLES30.glCreateProgram()
        private val places = HashMap<String, Int>()

        init {
            for ((type, source) in listOf(
                GLES30.GL_VERTEX_SHADER to R.raw.whole_picture,
                GLES30.GL_FRAGMENT_SHADER to fragment,
            )) {
                val shader = GLES30.glCreateShader(type)
                GLES30.glShaderSource(shader, text(source).replace(INCLUDE, text(R.raw.placement)))
                GLES30.glCompileShader(shader)
                val state = IntArray(1)
                GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, state, 0)
                if (state[0] == 0) {
                    throw GlException("${resources.getResourceEntryName(source)}: ${GLES30.glGetShaderInfoLog(shader)}")
                }
                GLES30.glAttachShader(id, shader)
                GLES30.glDeleteShader(shader)
            }
            GLES30.glLinkProgram(id)
            val state = IntArray(1)
            GLES30.glGetProgramiv(id, GLES30.GL_LINK_STATUS, state, 0)
            if (state[0] == 0) throw GlException(GLES30.glGetProgramInfoLog(id))
        }

        private fun text(@RawRes file: Int) = resources.openRawResource(file).bufferedReader().use { it.readText() }

        /** Fills [output] with what this program makes of [inputs]. */
        fun run(output: Texture, vararg inputs: Pair<String, Texture>, values: Program.() -> Unit) {
            output.drawInto()
            draw(*inputs, values = values)
        }

        /** Like [run], for the target that is already chosen. */
        fun draw(vararg inputs: Pair<String, Texture>, values: Program.() -> Unit) {
            GLES30.glUseProgram(id)
            inputs.forEachIndexed { slot, (name, texture) ->
                GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + slot)
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texture.id)
                int(name, slot)
            }
            values()
            GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        }

        private fun at(name: String) = places.getOrPut(name) { GLES30.glGetUniformLocation(id, name) }

        fun int(name: String, value: Int) = GLES30.glUniform1i(at(name), value)

        fun float(name: String, value: Float) = GLES30.glUniform1f(at(name), value)

        fun floats(name: String, values: FloatArray) = when (values.size) {
            2 -> GLES30.glUniform2fv(at(name), 1, values, 0)
            3 -> GLES30.glUniform3fv(at(name), 1, values, 0)
            else -> error("$name has ${values.size} values")
        }

        fun region(name: String, region: Region) =
            GLES30.glUniform4f(at(name), region.left, region.top, region.width, region.height)

        fun place(tile: Tile) {
            val p = tile.placement
            // Column by column.
            val matrix = floatArrayOf(p.a, p.d, p.g, p.b, p.e, p.h, p.c, p.f, 1f)
            GLES30.glUniformMatrix3fv(at("placement"), 1, false, matrix, 0)
            floats("lens", floatArrayOf(p.bend, p.aspect))
            region("region", tile.region)
        }
    }

    private companion object {
        /** Stands in a shader where placement.glsl belongs. */
        const val INCLUDE = "#pragma placement"
    }

    private fun checkGl(what: String) {
        val error = GLES30.glGetError()
        if (error != GLES30.GL_NO_ERROR) throw GlException("Could not $what: OpenGL error 0x${error.toString(16)}")
    }
}
