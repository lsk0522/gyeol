package io.github.lsk0522.gyeol.auto

import android.content.res.AssetManager
import android.util.Log
import io.github.lsk0522.gyeol.ai.FACE_MODEL
import io.github.lsk0522.gyeol.ai.Models
import io.github.lsk0522.gyeol.ai.look
import io.github.lsk0522.gyeol.ai.numbers
import io.github.lsk0522.gyeol.ai.squared
import io.github.lsk0522.gyeol.ai.toFloats
import io.github.lsk0522.gyeol.ai.toInput
import io.github.lsk0522.gyeol.core.auto.Face
import io.github.lsk0522.gyeol.core.auto.Guess
import io.github.lsk0522.gyeol.core.auto.SubjectHead
import io.github.lsk0522.gyeol.core.edit.Picture
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What the image models saw in a photo. */
data class Seen(val guess: Guess, val faces: List<Face>)

/** Something that can say what a photo is of. Null when it cannot, and then the app goes on without. */
fun interface Eyes {
    suspend fun look(picture: Picture): Seen?
}

/** Tells the kind of a photo with the two smallest models in the app. */
class SceneModels(private val models: Models, private val assets: AssetManager) : Eyes {
    private var head: SubjectHead? = null

    override suspend fun look(picture: Picture): Seen? {
        val head = head ?: open()?.also { head = it } ?: return null
        val guess = models.use("scene/mobilenet_v3_small.tflite") { model ->
            val seen = numbers(model.getOutputTensor(0).numElements())
            // Trained on photos squeezed into a square, so they are given that way.
            model.run(picture.squared(SUBJECT_EDGE).toInput(), seen)
            head.guess(seen.toFloats())
        } ?: return null
        val faces = models.use(FACE_MODEL) { it.look(picture) } ?: return null
        return Seen(guess, faces)
    }

    private suspend fun open(): SubjectHead? = withContext(Dispatchers.IO) {
        try {
            val bytes = assets.open("scene/subjects.bin").use { it.readBytes() }
            val floats = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
            SubjectHead(FloatArray(floats.remaining()).also(floats::get))
        } catch (e: IOException) {
            Log.w("Gyeol", "The scenes cannot be told apart", e)
            null
        }
    }

    private companion object {
        const val SUBJECT_EDGE = 224
    }
}
