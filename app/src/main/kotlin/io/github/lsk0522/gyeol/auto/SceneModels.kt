package io.github.lsk0522.gyeol.auto

import android.content.res.AssetManager
import android.util.Log
import io.github.lsk0522.gyeol.core.auto.Face
import io.github.lsk0522.gyeol.core.auto.FaceReader
import io.github.lsk0522.gyeol.core.auto.Guess
import io.github.lsk0522.gyeol.core.auto.SubjectHead
import io.github.lsk0522.gyeol.core.edit.Picture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.tensorflow.lite.Interpreter
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** What the image models saw in a photo. */
data class Seen(val guess: Guess, val faces: List<Face>)

/** Something that can say what a photo is of. Null when it cannot, and then the app goes on without. */
fun interface Eyes {
    suspend fun look(picture: Picture): Seen?
}

/** The two image models in the app. They run on the phone and are opened when they are first needed. */
class SceneModels(private val assets: AssetManager) : Eyes {
    private class Models(val subjects: Interpreter, val head: SubjectHead, val faces: Interpreter)

    // The models keep their numbers in one place, so two photos cannot be looked at together.
    private val oneAtATime = Mutex()
    private var models: Models? = null
    private var isBroken = false

    override suspend fun look(picture: Picture): Seen? = oneAtATime.withLock {
        withContext(Dispatchers.Default) {
            try {
                (models ?: open())?.let { Seen(guess(it, picture), faces(it, picture)) }
            } catch (e: IllegalArgumentException) {
                giveUp(e)
            } catch (e: IllegalStateException) {
                giveUp(e)
            }
        }
    }

    private fun open(): Models? {
        if (isBroken) return null
        return try {
            Models(interpreter("mobilenet_v3_small.tflite"), SubjectHead(numbers("subjects.bin")), interpreter("blaze_face_short_range.tflite"))
                .also { models = it }
        } catch (e: IOException) {
            giveUp(e)
        } catch (e: UnsatisfiedLinkError) {
            // A phone with a processor the library was not built for.
            giveUp(e)
        }
    }

    private fun giveUp(reason: Throwable): Nothing? {
        Log.w("Gyeol", "The image models do not work here", reason)
        isBroken = true
        models = null
        return null
    }

    private fun interpreter(name: String) = Interpreter(read(name), Interpreter.Options().setNumThreads(THREADS))

    private fun numbers(name: String): FloatArray {
        val floats = read(name).asFloatBuffer()
        return FloatArray(floats.remaining()).also(floats::get)
    }

    private fun read(name: String): ByteBuffer {
        val bytes = assets.open("scene/$name").use { it.readBytes() }
        return ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.LITTLE_ENDIAN).apply {
            put(bytes)
            rewind()
        }
    }

    private fun guess(models: Models, picture: Picture): Guess {
        val seen = Array(1) { FloatArray(models.subjects.getOutputTensor(0).numElements()) }
        // Trained on photos squeezed into a square, so they are given that way.
        models.subjects.run(input(picture, SUBJECT_EDGE, SUBJECT_EDGE, SUBJECT_EDGE) { it / 255f }, seen)
        return models.head.guess(seen[0])
    }

    private fun faces(models: Models, picture: Picture): List<Face> {
        // Faces have to keep their shape, so the rest of the square stays empty.
        val longest = maxOf(picture.width, picture.height)
        val width = (picture.width * FaceReader.EDGE / longest).coerceAtLeast(1)
        val height = (picture.height * FaceReader.EDGE / longest).coerceAtLeast(1)
        val boxes = Array(1) { Array(FaceReader.PLACES) { FloatArray(FaceReader.NUMBERS_PER_PLACE) } }
        val scores = Array(1) { Array(FaceReader.PLACES) { FloatArray(1) } }
        models.faces.runForMultipleInputsOutputs(
            arrayOf(input(picture, FaceReader.EDGE, width, height) { it / 127.5f - 1 }),
            mapOf(models.faces.getOutputIndex("regressors") to boxes, models.faces.getOutputIndex("classificators") to scores),
        )
        return FaceReader.read(
            boxes[0].flatMap { it.asList() }.toFloatArray(), FloatArray(FaceReader.PLACES) { scores[0][it][0] },
            width.toFloat() / FaceReader.EDGE, height.toFloat() / FaceReader.EDGE,
        )
    }

    /** The picture shrunk to [width] x [height] in the top left of a square of [edge]. The rest is black. */
    private fun input(picture: Picture, edge: Int, width: Int, height: Int, number: (Int) -> Float): ByteBuffer {
        val small = picture.shrunk(width, height)
        val numbers = ByteBuffer.allocateDirect(edge * edge * 3 * Float.SIZE_BYTES).order(ByteOrder.nativeOrder())
        for (y in 0 until edge) for (x in 0 until edge) {
            val pixel = if (x < width && y < height) small.pixels[y * width + x] else 0
            numbers.putFloat(number(pixel shr 16 and 0xFF))
            numbers.putFloat(number(pixel shr 8 and 0xFF))
            numbers.putFloat(number(pixel and 0xFF))
        }
        numbers.rewind()
        return numbers
    }

    private companion object {
        const val SUBJECT_EDGE = 224
        const val THREADS = 2
    }
}
