package io.github.lsk0522.gyeol.video

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.graphics.scale
import androidx.core.net.toUri
import io.github.lsk0522.gyeol.core.video.SECOND
import io.github.lsk0522.gyeol.core.video.Source
import java.io.Closeable
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Finds out about videos on the phone, and looks at single frames of them. */
class VideoFiles(private val context: Context) {
    private val transfers = ConcurrentHashMap<String, Transfer>()

    /** How brightness is stored in a file that was opened before. */
    fun transferOf(uri: String): Transfer = transfers[uri] ?: Transfer.ORDINARY

    /** Null when the file is damaged, gone, has no picture, or is no longer allowed. */
    suspend fun open(uri: Uri): Source? = withContext(Dispatchers.IO) {
        try {
            read(uri)
        } catch (e: IOException) {
            Log.w("Gyeol", "Could not open $uri", e)
            null
        } catch (e: RuntimeException) {
            // The retriever throws whatever comes to its mind.
            Log.w("Gyeol", "Could not read $uri", e)
            null
        }
    }

    private fun read(uri: Uri): Source? {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, uri, null)
            val formats = (0 until extractor.trackCount).map(extractor::getTrackFormat)
            fun kind(format: MediaFormat) = format.getString(MediaFormat.KEY_MIME).orEmpty()
            val track = formats.indexOfFirst { kind(it).startsWith("video/") }
            if (track < 0) return null
            val video = formats[track]
            val transfer = when (video.number(MediaFormat.KEY_COLOR_TRANSFER)) {
                MediaFormat.COLOR_TRANSFER_HLG -> Transfer.HLG
                MediaFormat.COLOR_TRANSFER_ST2084 -> Transfer.PQ
                else -> Transfer.ORDINARY
            }
            transfers[uri.toString()] = transfer
            extractor.selectTrack(track)
            val rate = rateOf(extractor)
            return MediaMetadataRetriever().useWith(context, uri) { about ->
                fun number(key: Int) = about.extractMetadata(key)?.toLongOrNull()
                val width = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toInt() ?: return null
                val height = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toInt() ?: return null
                val turn = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION) ?: 0
                val length = (number(MediaMetadataRetriever.METADATA_KEY_DURATION) ?: 0) * 1000
                if (width <= 0 || height <= 0 || length <= 0) return null
                val isSideways = turn % 180 != 0L
                Source(
                    uri.toString(), if (isSideways) height else width, if (isSideways) width else height, length,
                    rate, formats.any { kind(it).startsWith("audio/") }, transfer != Transfer.ORDINARY,
                )
            }
        } finally {
            extractor.release()
        }
    }

    /** Counted, because many files say nothing or something wrong about it. */
    private fun rateOf(extractor: MediaExtractor): Float {
        val times = mutableListOf<Long>()
        while (times.size < 60 && extractor.sampleTime >= 0) {
            times += extractor.sampleTime
            extractor.advance()
        }
        // Frames that build on later ones are stored out of order.
        val steps = times.sorted().zipWithNext { a, b -> b - a }.filter { it > 0 }.sorted()
        return if (steps.isEmpty()) 0f else SECOND.toFloat() / steps[steps.size / 2]
    }

    /** Looks at one file. It has to be closed again. */
    fun look(uri: String): FrameReader = FrameReader(context, uri)

    /** One frame, or null when there is none. */
    suspend fun frame(source: Source, time: Long, edge: Int, isExact: Boolean = true): Bitmap? = withContext(Dispatchers.IO) {
        try {
            look(source.uri).use { it.frame(source, time, edge, isExact) }
        } catch (e: IOException) {
            Log.w("Gyeol", "Could not open ${source.uri}", e)
            null
        }
    }
}

private inline fun <T> MediaMetadataRetriever.useWith(context: Context, uri: Uri, work: (MediaMetadataRetriever) -> T): T =
    try {
        setDataSource(context, uri)
        work(this)
    } finally {
        release()
    }

/** Gets single frames out of one file. Not for more than one thread. */
class FrameReader(context: Context, uri: String) : Closeable {
    private val retriever = MediaMetadataRetriever()

    /** Whether Android's own way is worth a try. The one before Android 9 gives other frames than the ones asked for. */
    private var trustsAndroid = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P

    private val lazyDecoder = lazy {
        try {
            FrameDecoder(context, uri.toUri())
        } catch (e: IOException) {
            Log.w("Gyeol", "No decoder for single frames", e)
            null
        }
    }
    private val decoder by lazyDecoder

    init {
        try {
            retriever.setDataSource(context, uri.toUri())
        } catch (e: RuntimeException) {
            retriever.release()
            throw IOException("Could not open $uri", e)
        }
    }

    /**
     * The upright frame at [time] with its longer side at most [edge].
     *
     * @param isExact otherwise a frame nearby will do, which is found much faster
     */
    fun frame(source: Source, time: Long, edge: Int, isExact: Boolean): Bitmap? {
        val scale = minOf(1f, edge.toFloat() / maxOf(source.width, source.height))
        val width = (source.width * scale).roundToInt().coerceAtLeast(1)
        val height = (source.height * scale).roundToInt().coerceAtLeast(1)
        val android = if (trustsAndroid || decoder == null) androids(time, width, height, isExact, scale < 1) else null
        val found = android ?: own(time, width, height, isExact) ?: return null
        if (android == null && trustsAndroid) {
            // It gives up on large frames that build on many others, and takes its time to do so.
            Log.w("Gyeol", "Android has no frame at $time in ${source.uri}, but the decoder has")
            trustsAndroid = false
        }
        val plain = if (found.config == Bitmap.Config.ARGB_8888) found else found.copy(Bitmap.Config.ARGB_8888, false)
        return if (plain.width == width && plain.height == height) plain else plain.scale(width, height)
    }

    private fun androids(time: Long, width: Int, height: Int, isExact: Boolean, isSmaller: Boolean): Bitmap? = try {
        val option = if (isExact) MediaMetadataRetriever.OPTION_CLOSEST else MediaMetadataRetriever.OPTION_CLOSEST_SYNC
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1 && isSmaller) {
            retriever.getScaledFrameAtTime(time, option, width, height)
        } else {
            retriever.getFrameAtTime(time, option)
        }
    } catch (e: RuntimeException) {
        Log.w("Gyeol", "Android has no frame at $time", e)
        null
    }

    private fun own(time: Long, width: Int, height: Int, isExact: Boolean): Bitmap? = try {
        decoder?.frame(time, width, height, isExact)
    } catch (e: RuntimeException) {
        Log.w("Gyeol", "The decoder has no frame at $time", e)
        null
    }

    override fun close() {
        retriever.release()
        if (lazyDecoder.isInitialized()) decoder?.close()
    }
}
