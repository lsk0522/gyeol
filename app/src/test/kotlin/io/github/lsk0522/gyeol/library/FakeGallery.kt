package io.github.lsk0522.gyeol.library

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.net.Uri
import android.os.ParcelFileDescriptor
import io.github.lsk0522.gyeol.core.MediaKind
import java.io.File
import java.util.Calendar
import java.util.concurrent.CopyOnWriteArrayList

/** Answers like Android's own gallery database, with drawn pictures instead of real photos. */
class FakeGallery : ContentProvider() {
    data class Row(val id: Long, val taken: Long?, val modified: Long = 1, val duration: Long = 0)

    /** The same rows answer for photos and for videos. */
    val rows = CopyOnWriteArrayList<Row>()

    @Volatile
    var reads = 0

    /** Noon of today, so that a run just after midnight has as many pictures under "Today" as any other. */
    val newest: Long = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 12)
        set(Calendar.MINUTE, 0)
    }.timeInMillis

    /** Adds a few days of pictures. */
    fun fill() {
        val hour = 3_600_000L
        rows += List(24) { Row(id = it + 1L, taken = newest - it * it * hour / 6, duration = it * 7_000L + 12_000) }
    }

    fun add(context: Context, row: Row) {
        rows += row
        MediaKind.entries.forEach { context.contentResolver.notifyChange(it.collection, null) }
    }

    override fun query(uri: Uri, columns: Array<String>?, where: String?, args: Array<String>?, order: String?): Cursor {
        reads++
        return MatrixCursor(columns!!).apply {
            rows.forEach { row ->
                addRow(
                    columns.map {
                        when (it) {
                            "_id" -> row.id
                            "datetaken" -> row.taken
                            "date_modified" -> row.modified
                            "duration" -> row.duration
                            "_display_name" -> "2026_${row.id}.jpg"
                            "_size" -> 480_000L
                            else -> error("Unknown column $it")
                        }
                    },
                )
            }
        }
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val hue = uri.lastPathSegment!!.toLong() * 47 % 360f
        val picture = Bitmap.createBitmap(1200, 800, Bitmap.Config.ARGB_8888)
        val top = Color.HSVToColor(floatArrayOf(hue, 0.45f, 0.9f))
        val bottom = Color.HSVToColor(floatArrayOf((hue + 50) % 360, 0.7f, 0.35f))
        val paint = Paint().apply { shader = LinearGradient(0f, 0f, 300f, 800f, top, bottom, Shader.TileMode.CLAMP) }
        Canvas(picture).drawPaint(paint)
        val file = File.createTempFile("picture", ".jpg", context!!.cacheDir)
        file.outputStream().use { picture.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun onCreate() = true
    override fun getType(uri: Uri) = "image/jpeg"
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, where: String?, args: Array<String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, where: String?, args: Array<String>?) = 0
}
