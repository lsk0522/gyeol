package io.github.lsk0522.gyeol.edit

import android.graphics.Bitmap
import android.graphics.Gainmap
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import io.github.lsk0522.gyeol.core.edit.Adjustment
import io.github.lsk0522.gyeol.core.edit.Edits
import io.github.lsk0522.gyeol.core.edit.Exposure
import io.github.lsk0522.gyeol.core.edit.HdrGain
import io.github.lsk0522.gyeol.core.edit.Placement
import io.github.lsk0522.gyeol.core.edit.fromHalf
import io.github.lsk0522.gyeol.core.edit.toLight
import io.github.lsk0522.gyeol.library.EditablePhoto
import java.nio.ByteOrder
import kotlin.math.pow

/** How many pixels of the photo share one of the map, each way. Screens blend between them. */
private const val COARSE = 4

/**
 * What tells HDR screens where [result] is brighter than white. Other screens show the photo as it is.
 *
 * @param photo what [result] was made from, by [placement]
 */
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
internal fun HdrGain.mapFor(result: Bitmap, photo: EditablePhoto, edits: Edits, placement: Placement): Gainmap {
    val width = (result.width / COARSE).coerceAtLeast(1)
    val height = (result.height / COARSE).coerceAtLeast(1)
    val old = result.gainmap
    result.gainmap = null
    val small = result.scale(width, height)
    val pixels = IntArray(width * height).also { small.getPixels(it, 0, width, 0, 0, width, height) }
    val before = old?.gainmapContents?.scale(width, height)?.let { contents ->
        IntArray(width * height).also { contents.getPixels(it, 0, width, 0, 0, width, height) }
    }
    val gain = Exposure(edits[Adjustment.EXPOSURE]).gain
    val fine = photo.fine
    val known = fine?.values?.duplicate()?.order(ByteOrder.nativeOrder())
    val stops = ByteArray(width * height) { index ->
        val pixel = pixels[index]
        val value = maxOf(pixel shr 16 and 0xFF, pixel shr 8 and 0xFF, pixel and 0xFF) / 255f
        val beyond = if (fine == null || known == null) null else {
            val x = (index % width + 0.5f) / width
            val y = (index / width + 0.5f) / height
            val column = (placement.x(x, y) * fine.width).toInt().coerceIn(0, fine.width - 1)
            val row = (placement.y(x, y) * fine.height).toInt().coerceIn(0, fine.height - 1)
            val at = (row * fine.width + column) * 6
            gain * (0..2).maxOf { toLight(fromHalf(known.getShort(at + 2 * it))) }
        }
        val wanted = if (before == null) null else before[index].let { place ->
            val most = maxOf(place shr 16 and 0xFF, place shr 8 and 0xFF, place and 0xFF, if (place and 0xFFFFFF == 0) place ushr 24 else 0)
            val part = (most / 255f).pow(1 / old.gamma.max())
            // Between the two in steps of brightness as the eye sees it.
            old.ratioMin.max().pow(1 - part) * old.ratioMax.max().pow(part)
        }
        at(value, beyond, wanted).toByte()
    }
    val contents = createBitmap(width, height)
    val colors = IntArray(width * height) { index ->
        // A little softer, because grain must not flicker.
        val x = index % width
        val y = index / width
        var sum = 0
        for (row in y - 1..y + 1) for (column in x - 1..x + 1) {
            sum += stops[row.coerceIn(0, height - 1) * width + column.coerceIn(0, width - 1)].toInt() and 0xFF
        }
        val mean = (sum + 4) / 9
        0xFF shl 24 or (mean shl 16) or (mean shl 8) or mean
    }
    contents.setPixels(colors, 0, width, 0, 0, width, height)
    return Gainmap(contents).apply {
        setRatioMin(1f, 1f, 1f)
        setRatioMax(peak, peak, peak)
        setGamma(1f, 1f, 1f)
        setEpsilonSdr(1 / 64f, 1 / 64f, 1 / 64f)
        setEpsilonHdr(1 / 64f, 1 / 64f, 1 / 64f)
        displayRatioForFullHdr = peak
        minDisplayRatioForHdrTransition = 1f
    }
}
