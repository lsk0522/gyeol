package io.github.lsk0522.gyeol.ai

import io.github.lsk0522.gyeol.core.auto.Face
import io.github.lsk0522.gyeol.core.auto.FaceMarks
import io.github.lsk0522.gyeol.core.edit.BodyPart
import io.github.lsk0522.gyeol.core.edit.Cover
import io.github.lsk0522.gyeol.core.edit.Person
import io.github.lsk0522.gyeol.core.edit.Picture
import io.github.lsk0522.gyeol.core.edit.Thing

/** Sees two people under a sky in every picture. */
object FakeFinder : Finder {
    private fun Picture.cover(isIn: (Float, Float) -> Boolean) =
        Cover(width, height, FloatArray(width * height) { if (isIn((it % width + 0.5f) / width, (it / width + 0.5f) / height)) 1f else 0f })

    private fun near(x: Float, y: Float, middleX: Float, middleY: Float, reach: Float) =
        (x - middleX) * (x - middleX) * 2.25f + (y - middleY) * (y - middleY) < reach * reach

    private fun Picture.person(at: Float): Person {
        val head = { x: Float, y: Float -> near(x, y, at, 0.4f, 0.1f) }
        val body = { x: Float, y: Float -> x in at - 0.08f..at + 0.08f && y in 0.5f..0.95f }
        return Person(
            cover { x, y -> head(x, y) || body(x, y) },
            mapOf(
                BodyPart.FACE to cover { x, y -> head(x, y) && y > 0.36f }, BodyPart.HAIR to cover { x, y -> head(x, y) && y <= 0.36f },
                BodyPart.SKIN to cover { x, y -> body(x, y) && y < 0.56f }, BodyPart.CLOTHES to cover { x, y -> body(x, y) && y >= 0.56f },
            ),
            face(at),
        )
    }

    private fun face(at: Float) = Face(
        at - 0.06f, 0.32f, at + 0.06f, 0.5f, 0.9f,
        FaceMarks(at - 0.025f to 0.38f, at + 0.025f to 0.38f, at to 0.42f, at to 0.46f),
    )

    override suspend fun depth(picture: Picture) =
        Cover(picture.width, picture.height, FloatArray(picture.pixels.size) { it.toFloat() / picture.pixels.size })

    override suspend fun subject(picture: Picture) = picture.person(0.35f).all
    override suspend fun places(picture: Picture) = mapOf(
        Thing.SKY to picture.cover { _, y -> y < 0.3f },
        Thing.WATER to picture.cover { _, y -> y in 0.3f..0.5f },
        Thing.GROUND to picture.cover { _, y -> y > 0.5f },
    )

    override suspend fun touched(picture: Picture, touched: Cover) = picture.cover { x, y -> near(x, y, 0.7f, 0.6f, 0.15f) }
    override suspend fun faces(picture: Picture) = listOf(face(0.35f), face(0.7f))
    override suspend fun people(picture: Picture, faces: List<Face>, depth: Cover?) = listOf(picture.person(0.35f), picture.person(0.7f))
}
