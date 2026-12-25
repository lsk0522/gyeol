package io.github.lsk0522.gyeol.ui

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.core.content.getSystemService
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.auto.Style
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The pictures of the introduction, drawn by tools/intro. */
internal class IntroPictures(
    val name: ImageBitmap, val meaning: ImageBitmap, val dull: ImageBitmap, private val natural: ImageBitmap,
    private val vivid: ImageBitmap, private val mood: ImageBitmap, val samples: Map<Style, Bitmap>,
) {
    /** With all of its sky, for a whole screen. */
    val sunset get() = natural

    /** The same part of the sunset in every style, so one can take the place of another. */
    fun painter(style: Style) = when (style) {
        Style.NATURAL -> BitmapPainter(
            natural, IntOffset(0, natural.height - dull.height), IntSize(natural.width, dull.height),
        )
        Style.VIVID -> BitmapPainter(vivid)
        Style.MOOD -> BitmapPainter(mood)
    }
}

/** Null until they have been read, which must not hold up the first thing anyone sees of the app. */
@Composable
internal fun rememberIntroPictures(): IntroPictures? {
    val context = LocalContext.current.applicationContext
    val pictures by produceState<IntroPictures?>(null) {
        value = withContext(Dispatchers.IO) { context.readIntroPictures() }
    }
    return remember(pictures) { pictures }
}

/** Phones with this little memory for an app (MB) or this few pixels across get pictures of half the size. */
private const val LITTLE_MEMORY = 128
private const val FEW_PIXELS = 800

private const val SAMPLE_WIDTH = 330

private fun Context.readIntroPictures(): IntroPictures {
    val screen = resources.displayMetrics
    val isSmall = minOf(screen.widthPixels, screen.heightPixels) <= FEW_PIXELS ||
        (getSystemService<ActivityManager>()?.memoryClass ?: 0) <= LITTLE_MEMORY
    val options = BitmapFactory.Options().apply { inSampleSize = if (isSmall) 2 else 1 }
    fun read(@DrawableRes picture: Int) = BitmapFactory.decodeResource(resources, picture, options)
    val dull = read(R.drawable.intro_sunset_dull)
    val styles = mapOf(
        Style.NATURAL to read(R.drawable.intro_sunset_natural),
        Style.VIVID to read(R.drawable.intro_sunset_vivid),
        Style.MOOD to read(R.drawable.intro_sunset_mood),
    )
    return IntroPictures(
        read(R.drawable.intro_silk_gyeol).asImageBitmap(), read(R.drawable.intro_silk_grain).asImageBitmap(),
        dull.asImageBitmap(), styles.getValue(Style.NATURAL).asImageBitmap(),
        styles.getValue(Style.VIVID).asImageBitmap(), styles.getValue(Style.MOOD).asImageBitmap(),
        styles.mapValues { (_, picture) -> picture.aroundTheSun(dull.height) },
    )
}

/** A small piece of the lowest [shared] rows, which every style has. */
private fun Bitmap.aroundTheSun(shared: Int): Bitmap {
    val height = width * 3 / 4
    val piece = Bitmap.createBitmap(this, 0, this.height - shared + shared / 10, width, height)
    return Bitmap.createScaledBitmap(piece, SAMPLE_WIDTH, SAMPLE_WIDTH * 3 / 4, true)
}
