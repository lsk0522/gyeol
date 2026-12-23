package io.github.lsk0522.gyeol.ai

import io.github.lsk0522.gyeol.core.auto.Face
import io.github.lsk0522.gyeol.core.auto.FaceReader
import io.github.lsk0522.gyeol.core.auto.within
import io.github.lsk0522.gyeol.core.auto.withoutDoubles
import io.github.lsk0522.gyeol.core.edit.Cover
import io.github.lsk0522.gyeol.core.edit.PeopleReader
import io.github.lsk0522.gyeol.core.edit.Person
import io.github.lsk0522.gyeol.core.edit.Picture
import io.github.lsk0522.gyeol.core.edit.Point
import io.github.lsk0522.gyeol.core.edit.PlaceReader
import io.github.lsk0522.gyeol.core.edit.Shape
import io.github.lsk0522.gyeol.core.edit.Thing
import io.github.lsk0522.gyeol.core.edit.depthOf
import io.github.lsk0522.gyeol.core.edit.refined
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.tensorflow.lite.Interpreter

internal const val FACE_MODEL = "scene/blaze_face_short_range.tflite"

/** The faces that [FACE_MODEL] sees. */
internal fun Interpreter.look(picture: Picture): List<Face> {
    val longest = maxOf(picture.width, picture.height)
    val width = (picture.width * FaceReader.EDGE / longest).coerceAtLeast(1)
    val height = (picture.height * FaceReader.EDGE / longest).coerceAtLeast(1)
    val small = picture.shrunk(width, height)
    val input = numbers(FaceReader.EDGE * FaceReader.EDGE * 3)
    // Faces have to keep their shape, so the rest of the square stays empty.
    for (y in 0 until FaceReader.EDGE) for (x in 0 until FaceReader.EDGE) {
        val pixel = if (x < width && y < height) small.pixels[y * width + x] else 0
        for (shift in intArrayOf(16, 8, 0)) input.putFloat((pixel shr shift and 0xFF) / 127.5f - 1)
    }
    input.rewind()
    val boxes = numbers(FaceReader.PLACES * FaceReader.NUMBERS_PER_PLACE)
    val scores = numbers(FaceReader.PLACES)
    runForMultipleInputsOutputs(
        arrayOf(input), mapOf(getOutputIndex("regressors") to boxes, getOutputIndex("classificators") to scores),
    )
    return FaceReader.read(
        boxes.toFloats(), scores.toFloats(), width.toFloat() / FaceReader.EDGE, height.toFloat() / FaceReader.EDGE,
    )
}

/** Says what is where in any picture. Each answer is null when that cannot be told here. */
interface Finder {
    /** How near each place is, 0 to 1. */
    suspend fun depth(picture: Picture): Cover?

    /** What the picture is about. */
    suspend fun subject(picture: Picture): Cover?
    suspend fun places(picture: Picture): Map<Thing, Cover>?

    /** The thing that [touched] lies on. */
    suspend fun touched(picture: Picture, touched: Cover): Cover?
    suspend fun faces(picture: Picture): List<Face>?

    /** People from left to right. */
    suspend fun people(picture: Picture, faces: List<Face>, depth: Cover?): List<Person>?
}

/** Asks the image models in the app. */
class ModelFinder(private val models: Models) : Finder {
    override suspend fun depth(picture: Picture): Cover? = models.use("ai/depth.tflite") { model ->
        val answer = numbers(DEPTH_EDGE * DEPTH_EDGE)
        model.run(picture.squared(DEPTH_EDGE).toInput(), answer)
        picture.depthOf(Cover(DEPTH_EDGE, DEPTH_EDGE, answer.toFloats()))
    }

    override suspend fun subject(picture: Picture): Cover? = models.use("ai/subject.tflite") { model ->
        val answer = numbers(SUBJECT_EDGE * SUBJECT_EDGE)
        model.run(picture.squared(SUBJECT_EDGE).toInput(), answer)
        picture.refined(Cover(SUBJECT_EDGE, SUBJECT_EDGE, answer.toFloats()))
    }

    /** What the landscape consists of. Only things that are there are named. */
    override suspend fun places(picture: Picture): Map<Thing, Cover>? = models.use("ai/places.tflite") { model ->
        val small = picture.squared(PLACES_EDGE)
        val input = ByteBuffer.allocateDirect(PLACES_EDGE * PLACES_EDGE * 3)
        for (pixel in small.pixels) {
            for (shift in intArrayOf(16, 8, 0)) input.put(((pixel shr shift and 0xFF) - 128).toByte())
        }
        input.rewind()
        val answer = ByteBuffer.allocateDirect(PLACES_GRID * PLACES_GRID * PlaceReader.KINDS)
        model.run(input, answer)
        val scale = model.getOutputTensor(0).quantizationParams().scale
        PlaceReader.read(PLACES_GRID, PLACES_GRID, FloatArray(answer.capacity()) { answer.get(it) * scale })
    }

    /** The thing at the places where [touched] is 1. */
    override suspend fun touched(picture: Picture, touched: Cover): Cover? = models.use("ai/touched.tflite") { model ->
        val answer = numbers(TOUCHED_EDGE * TOUCHED_EDGE)
        model.run(picture.squared(TOUCHED_EDGE).toInput(more = 1) { putFloat(touched.values[it]) }, answer)
        Cover(TOUCHED_EDGE, TOUCHED_EDGE, answer.toFloats())
    }

    override suspend fun faces(picture: Picture): List<Face>? = models.use(FACE_MODEL) { model ->
        // The model knows near faces only, so parts of the photo are looked at too.
        val found = model.look(picture).toMutableList()
        for (edge in listOf(minOf(picture.width, picture.height), maxOf(picture.width, picture.height) * 2 / 5)) {
            for (top in starts(picture.height, edge)) for (left in starts(picture.width, edge)) {
                val width = minOf(edge, picture.width)
                val height = minOf(edge, picture.height)
                found += model.look(picture.cut(left, top, width, height)).map {
                    it.within(
                        left.toFloat() / picture.width, top.toFloat() / picture.height,
                        width.toFloat() / picture.width, height.toFloat() / picture.height,
                    )
                }
            }
        }
        found.withoutDoubles()
    }

    private fun starts(length: Int, edge: Int): List<Int> {
        if (edge >= length) return listOf(0)
        val steps = -(-(length - edge) * 3 / 2).floorDiv(edge)
        return (0..steps).map { (length - edge) * it / steps }
    }

    override suspend fun people(picture: Picture, faces: List<Face>, depth: Cover?): List<Person>? {
        val longest = maxOf(picture.width, picture.height)
        val width = (picture.width.toLong() * PEOPLE_GRID / longest).toInt().coerceAtLeast(1)
        val height = (picture.height.toLong() * PEOPLE_GRID / longest).toInt().coerceAtLeast(1)
        val kinds = models.use("ai/people.tflite") { model ->
            fun look(part: Picture): List<Cover> {
                val answer = numbers(PEOPLE_EDGE * PEOPLE_EDGE * PeopleReader.KINDS)
                model.run(part.squared(PEOPLE_EDGE).toInput(), answer)
                val likely = PeopleReader.likelihoods(answer.toFloats())
                return List(PeopleReader.KINDS) { kind ->
                    Cover(PEOPLE_EDGE, PEOPLE_EDGE, FloatArray(PEOPLE_EDGE * PEOPLE_EDGE) { likely[it * PeopleReader.KINDS + kind] })
                }
            }
            val all = look(picture).map { it.resized(width, height) }
            // People far away are too small in the whole photo, so they are looked at again from near.
            for (face in faces) {
                val size = (face.bottom - face.top) * picture.height
                if (size > longest / 5f) continue
                val edge = (size * 7).roundToInt().coerceIn(64, longest)
                val left = ((face.left + face.right) / 2 * picture.width - edge / 2f).roundToInt()
                val top = (face.top * picture.height - size).roundToInt()
                val near = look(picture.cut(left, top, edge, edge))
                for (y in 0 until height) for (x in 0 until width) {
                    val across = ((x + 0.5f) / width * picture.width - left) / edge
                    val down = ((y + 0.5f) / height * picture.height - top) / edge
                    // Goes over into the first look towards the rim.
                    val inside = minOf(across, 1 - across, down, 1 - down)
                    val share = (inside / 0.1f).coerceIn(0f, 1f)
                    if (share <= 0) continue
                    val at = y * width + x
                    for (kind in all.indices) {
                        all[kind].values[at] += share * (near[kind].at(across, down) - all[kind].values[at])
                    }
                }
            }
            all
        }
        return kinds?.let { PeopleReader.read(it, faces, depth) }
    }

    companion object {
        private const val DEPTH_EDGE = 392
        private const val SUBJECT_EDGE = 320
        private const val PLACES_EDGE = 512
        private const val PLACES_GRID = 64
        internal const val TOUCHED_EDGE = 512
        private const val PEOPLE_EDGE = 256
        private const val PEOPLE_GRID = 512
    }
}

/** What is in one photo. Each question is worked out once, when it is first asked. */
class Findings(private val picture: Picture, private val finder: Finder?) {
    private val asking = Mutex()
    private val covers = ConcurrentHashMap<Shape, Cover>()
    private val empty by lazy { Cover(picture.width, picture.height) }

    // Only touched while asking. A list holds one answer, or none when there was none.
    private var depth: List<Cover>? = null
    private var faces: List<Face>? = null
    private var people: List<Person>? = null
    private var places: Map<Thing, Cover>? = null
    private var subject: Cover? = null

    /** What was already found, or null. Never waits. */
    fun known(shape: Shape): Cover? = covers[shape.question]

    /** Where [shape] is in the photo. Empty when it is not there, or when the models do not run on this phone. */
    suspend fun find(shape: Shape): Cover = asking.withLock {
        covers.getOrPut(shape.question) { look(shape) ?: empty }
    }

    suspend fun depth(): Cover? = asking.withLock { nearness() }

    suspend fun faces(): List<Face> = asking.withLock { theFaces() }

    /** From left to right. */
    suspend fun people(): List<Person> = asking.withLock { thePeople() }

    /** What there is in the landscape. */
    suspend fun things(): Set<Thing> = asking.withLock { thePlaces().keys }

    private suspend fun nearness(): Cover? =
        (depth ?: listOfNotNull(finder?.depth(picture)).also { depth = it }).firstOrNull()

    private suspend fun theFaces() = faces ?: finder?.faces(picture).orEmpty().also { faces = it }

    private suspend fun thePeople() = people ?: finder?.people(picture, theFaces(), nearness()).orEmpty()
        .let { all -> all.map { it.filledUp(all - it) } }.also { people = it }

    /** The model for parts of the body leaves holes in what people wear. The one that finds things by a touch does not. */
    private suspend fun Person.filledUp(others: List<Person>): Person {
        val touched = finder?.touched(picture, mark(listOf(all.likeliest().first)))?.resized(all.width, all.height) ?: return this
        for (other in others) for (i in touched.values.indices) touched.values[i] *= 1 - other.all.values[i]
        return if (touched.agreesWith(all) && touched.values.sum() < 2 * all.values.sum()) with(touched) else this
    }

    /** Where the most of it is close together, and how much that is. */
    private fun Cover.likeliest(): Pair<Point, Float> {
        val even = blurred(maxOf(width, height) / 40f)
        val best = even.values.indices.maxBy { even.values[it] }
        return Point.at((best % width + 0.5f) / width, (best / width + 0.5f) / height) to even.values[best]
    }

    private suspend fun thePlaces() = places ?: finder?.places(picture).orEmpty().also { places = it }

    private suspend fun look(shape: Shape): Cover? = when (shape) {
        is Shape.Depth -> nearness()
        is Shape.Found -> when (shape.thing) {
            Thing.SUBJECT -> subject()
            Thing.BACKGROUND -> subject()?.map { 1 - it }
            else -> thePlaces()[shape.thing]?.let { picture.refined(it) }
        }
        is Shape.Person -> {
            val meant = if (shape.number == Shape.Person.EVERYONE) thePeople() else listOfNotNull(thePeople().getOrNull(shape.number))
            meant.flatMap { person -> if (shape.parts.isEmpty()) listOf(person.all) else shape.parts.map(person.parts::getValue) }
                .reduceOrNull { all, one -> all.with(one) { a, b -> minOf(a + b, 1f) } }
                ?.let { picture.refined(it, step = PEOPLE_STEP) }
        }
        is Shape.Touched -> touched(shape)
        else -> null
    }

    /**
     * What the photo is about.
     *
     * The model for this knows well where to look but often finds only a piece, so what it points at is touched as well,
     * and people always count.
     */
    private suspend fun subject(): Cover? = subject ?: run {
        val all = thePeople()
        val most = all.maxOfOrNull { it.size } ?: 0f
        // Not those who only pass by in the background.
        val people = all.filter { it.size > most / 6 }.map { picture.refined(it.all, step = PEOPLE_STEP) }
            .reduceOrNull { some, one -> some.with(one) { a, b -> maxOf(a, b) } }
        var seen = finder?.subject(picture)?.map { ((it - 0.25f) / 0.5f).coerceIn(0f, 1f) } ?: return people
        if (people != null) seen = seen.reachedFrom(people)
        val (place, strength) = seen.likeliest()
        val whole = if (people == null && strength > 0.05f) touched(Shape.Touched(listOf(place))) else null
        listOfNotNull(whole?.takeIf { it.agreesWith(seen) }, people)
            .fold(seen) { some, one -> some.with(one) { a, b -> maxOf(a, b) } }
            .also { subject = it }
    }

    /** Whether most of what was [seen] is in it, and it is not nearly the whole photo. */
    private fun Cover.agreesWith(seen: Cover): Boolean {
        val both = values.indices.sumOf { minOf(values[it], seen.values[it]).toDouble() }
        return both > 0.4 * seen.values.sumOf { it.toDouble() } && values.average() < 0.7
    }

    private suspend fun touched(shape: Shape.Touched): Cover? {
        val edge = ModelFinder.TOUCHED_EDGE
        val from = shape.from
        val to = shape.to
        if (from == null || to == null) return finder?.touched(picture, mark(shape.points))?.let { picture.refined(it) }
        // A box says that its middle is the thing, and that nothing beyond it is.
        val middle = (-4..4).flatMap { step ->
            listOf(
                Point.at((from.x + to.x) / 2 + (to.x - from.x) * step * 0.06f, (from.y + to.y) / 2),
                Point.at((from.x + to.x) / 2, (from.y + to.y) / 2 + (to.y - from.y) * step * 0.06f),
            )
        }
        val left = minOf(from.x, to.x)
        val right = maxOf(from.x, to.x)
        val top = minOf(from.y, to.y)
        val bottom = maxOf(from.y, to.y)
        val raw = finder?.touched(picture, mark(shape.points + middle)) ?: return null
        return picture.refined(
            Cover(edge, edge, FloatArray(edge * edge) {
                val x = (it % edge + 0.5f) / edge
                val y = (it / edge + 0.5f) / edge
                if (x in left..right && y in top..bottom) raw.values[it] else 0f
            }),
        )
    }

    /** Touches at [points], the way the model wants to see them. */
    private fun mark(points: List<Point>): Cover {
        val edge = ModelFinder.TOUCHED_EDGE
        val marked = Cover(edge, edge)
        for (point in points) for (row in -MARK..MARK) for (column in -MARK..MARK) {
            if (row * row + column * column > MARK * MARK) continue
            val x = (point.x * edge).toInt() + column
            val y = (point.y * edge).toInt() + row
            if (x in 0 until edge && y in 0 until edge) marked.values[y * edge + x] = 1f
        }
        return marked
    }

    private companion object {
        const val PEOPLE_STEP = 4f

        /** How large a touch is for the model, in its pixels. */
        const val MARK = 5
    }
}

/** What to ask the models for. One depth map serves every range of depths. */
private val Shape.question: Shape get() = if (this is Shape.Depth) Shape.Depth(0, 100) else this
