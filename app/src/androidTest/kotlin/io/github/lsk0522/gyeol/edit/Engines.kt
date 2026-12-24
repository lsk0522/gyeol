package io.github.lsk0522.gyeol.edit

import org.junit.rules.ExternalResource

/** Closes every [PhotoEngine] of a test. Forgotten ones would end at any time, in the middle of what another test draws. */
class Engines : ExternalResource() {
    private val open = ArrayList<PhotoEngine>()

    fun add(engine: PhotoEngine): PhotoEngine = engine.also { open += it }

    override fun after() = open.forEach { it.close() }
}
