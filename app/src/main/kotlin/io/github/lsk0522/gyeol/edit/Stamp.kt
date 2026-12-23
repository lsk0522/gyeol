package io.github.lsk0522.gyeol.edit

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.createBitmap
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.edit.Watermark
import kotlin.math.ceil
import kotlin.math.roundToInt

/** A [Watermark] as a picture of its own, and where it belongs. */
class Stamp(val picture: Bitmap, val left: Int, val top: Int)

/** Null when there is nothing to write. */
fun Watermark.stamp(context: Context, width: Int, height: Int): Stamp? {
    if (!shows) return null
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = ResourcesCompat.getFont(context, R.font.pretendard_semibold)
        color = Color.WHITE
        alpha = 255 * strength / 100
        textSize = letters(width, height)
    }
    // A long text gets smaller instead of being cut off.
    val most = width - 2 * margin(width, height)
    val wide = paint.measureText(text)
    if (wide > most) paint.textSize *= most / wide
    // Dark around the letters, or nobody could read them on white.
    paint.setShadowLayer(paint.textSize * 0.12f, 0f, paint.textSize * 0.03f, Color.argb(150 * strength / 100, 0, 0, 0))
    val metrics = paint.fontMetrics
    val textWidth = paint.measureText(text)
    val textHeight = metrics.descent - metrics.ascent
    val rim = ceil(paint.textSize * 0.3f)
    val picture = createBitmap(ceil(textWidth + 2 * rim).toInt().coerceAtLeast(1), ceil(textHeight + 2 * rim).toInt().coerceAtLeast(1))
    Canvas(picture).drawText(text, rim, rim - metrics.ascent, paint)
    val (left, top) = start(width, height, textWidth, textHeight)
    return Stamp(picture, (left - rim).roundToInt(), (top - rim).roundToInt())
}

/** Writes this watermark onto [photo]. */
fun Watermark.drawOn(photo: Bitmap, context: Context) {
    val stamp = stamp(context, photo.width, photo.height) ?: return
    Canvas(photo).drawBitmap(stamp.picture, stamp.left.toFloat(), stamp.top.toFloat(), null)
}
