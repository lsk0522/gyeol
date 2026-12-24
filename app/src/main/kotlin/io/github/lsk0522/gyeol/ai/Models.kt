package io.github.lsk0522.gyeol.ai

import android.content.res.AssetManager
import android.util.Log
import io.github.lsk0522.gyeol.core.edit.Picture
import java.io.FileInputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.tensorflow.lite.Interpreter

/**
 * The image models that come with the app. All of them run on the phone.
 *
 * They need up to 250 MB while they are open, so only one works at a time, and only the last few stay open.
 *
 * @param mostOpen how many may be open together
 */
class Models(private val assets: AssetManager, private val mostOpen: Int = 3) {
    private val oneAtATime = Mutex()
    private val open = LinkedHashMap<String, Interpreter>(4, 0.75f, true)
    private val broken = HashSet<String>()

    /**
     * What [work] makes of the model in [file], or null when it does not run on this phone.
     *
     * @param staysOpen whether it is likely to be needed again soon
     */
    suspend fun <T : Any> use(file: String, staysOpen: Boolean = true, work: (Interpreter) -> T): T? = oneAtATime.withLock {
        withContext(Dispatchers.Default) {
            if (file in broken) return@withContext null
            try {
                val model = open.getOrPut(file) {
                    closeAllBut(mostOpen - 1)
                    Interpreter(read(file), Interpreter.Options().setNumThreads(threads))
                }
                work(model).also { if (!staysOpen) open.remove(file)?.close() }
            } catch (e: IOException) {
                giveUp(file, e)
            } catch (e: IllegalArgumentException) {
                giveUp(file, e)
            } catch (e: IllegalStateException) {
                giveUp(file, e)
            } catch (e: UnsatisfiedLinkError) {
                // A phone with a processor the library was not built for.
                giveUp(file, e)
            }
        }
    }

    /** Gives their memory back while nobody looks. They are opened again when they are needed. */
    suspend fun close() = oneAtATime.withLock { closeAllBut(0) }

    private fun closeAllBut(count: Int) {
        while (open.size > count) open.remove(open.keys.first())?.close()
    }

    private fun giveUp(file: String, reason: Throwable): Nothing? {
        Log.w("Gyeol", "$file does not work here", reason)
        broken += file
        open.remove(file)?.close()
        return null
    }

    /** Without copying it, which works because models are not packed inside of the app. */
    private fun read(file: String): ByteBuffer = assets.openFd(file).use { place ->
        FileInputStream(place.fileDescriptor).channel.use {
            it.map(FileChannel.MapMode.READ_ONLY, place.startOffset, place.declaredLength)
        }
    }

    private companion object {
        val threads = Runtime.getRuntime().availableProcessors().coerceIn(1, 4)
    }
}

/** Room for [count] numbers that a model reads or writes. */
internal fun numbers(count: Int): ByteBuffer = ByteBuffer.allocateDirect(count * Float.SIZE_BYTES).order(ByteOrder.nativeOrder())

/** Every number that was written into this. */
internal fun ByteBuffer.toFloats(): FloatArray {
    rewind()
    return FloatArray(capacity() / Float.SIZE_BYTES).also { asFloatBuffer().get(it) }
}

/** Red, green and blue from 0 to 1 for each pixel, and [more] numbers after them. */
internal inline fun Picture.toInput(more: Int = 0, extra: ByteBuffer.(Int) -> Unit = {}): ByteBuffer {
    val input = numbers(pixels.size * (3 + more))
    pixels.forEachIndexed { place, pixel ->
        input.putFloat((pixel shr 16 and 0xFF) / 255f)
        input.putFloat((pixel shr 8 and 0xFF) / 255f)
        input.putFloat((pixel and 0xFF) / 255f)
        input.extra(place)
    }
    input.rewind()
    return input
}

/** The picture squeezed or stretched to a square, as the models take it. */
internal fun Picture.squared(edge: Int): Picture = if (width >= edge && height >= edge) shrunk(edge, edge) else stretched(edge, edge)

/** Any other size, between the pixels where it gets larger. */
internal fun Picture.stretched(width: Int, height: Int): Picture {
    val result = IntArray(width * height)
    for (y in 0 until height) {
        val row = ((y + 0.5f) * this.height / height - 0.5f).coerceIn(0f, this.height - 1f)
        val top = row.toInt()
        val bottom = minOf(top + 1, this.height - 1)
        for (x in 0 until width) {
            val column = ((x + 0.5f) * this.width / width - 0.5f).coerceIn(0f, this.width - 1f)
            val left = column.toInt()
            val right = minOf(left + 1, this.width - 1)
            val a = pixels[top * this.width + left]
            val b = pixels[top * this.width + right]
            val c = pixels[bottom * this.width + left]
            val d = pixels[bottom * this.width + right]
            val across = column - left
            val down = row - top
            var pixel = 0xFF shl 24
            for (shift in intArrayOf(16, 8, 0)) {
                val upper = (a shr shift and 0xFF) * (1 - across) + (b shr shift and 0xFF) * across
                val lower = (c shr shift and 0xFF) * (1 - across) + (d shr shift and 0xFF) * across
                pixel = pixel or ((upper + (lower - upper) * down + 0.5f).toInt() shl shift)
            }
            result[y * width + x] = pixel
        }
    }
    return Picture(width, height, result)
}
