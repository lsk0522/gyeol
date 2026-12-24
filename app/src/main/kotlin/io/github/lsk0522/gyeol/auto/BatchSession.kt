package io.github.lsk0522.gyeol.auto

import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import android.util.LruCache
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.retain.RetainObserver
import androidx.compose.runtime.setValue
import io.github.lsk0522.gyeol.core.auto.AutoSettings
import io.github.lsk0522.gyeol.core.auto.Choice
import io.github.lsk0522.gyeol.core.auto.Measures
import io.github.lsk0522.gyeol.core.auto.PhotoFacts
import io.github.lsk0522.gyeol.core.auto.Plan
import io.github.lsk0522.gyeol.core.auto.Style
import io.github.lsk0522.gyeol.core.edit.Edits
import io.github.lsk0522.gyeol.core.edit.Preset
import io.github.lsk0522.gyeol.edit.GlException
import io.github.lsk0522.gyeol.library.openToEdit
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** One of many photos. */
@Stable
class BatchItem(val uri: Uri) {
    var facts by mutableStateOf<PhotoFacts?>(null)
        internal set
    var isUnreadable by mutableStateOf(false)
        internal set
    var choice by mutableStateOf(Choice())

    /** Taken out by the user. */
    var isLeftOut by mutableStateOf(false)
    val isRead: Boolean get() = facts != null || isUnreadable
}

/** Many photos that are corrected together, each for itself. It stays while the screen is turned. */
@Stable
class BatchSession(private val tools: AutoTools, uris: List<Uri>, private val settings: AutoSettings) : RetainObserver {
    private val scope = MainScope()
    val items: List<BatchItem> = uris.distinct().map(::BatchItem)

    /** The style of all photos, or null for the one that suits each. */
    var style by mutableStateOf<Style?>(null)
        private set

    /** The same edits for every photo, instead of a correction of its own for each. */
    var look by mutableStateOf<Preset?>(null)
        private set

    /** Those that would be saved now. */
    val chosen: List<BatchItem> get() = items.filter { !it.isLeftOut && !it.isUnreadable }
    val read: Int get() = items.count { it.isRead }

    // Small, but there can be hundreds of them.
    private val pictures = LruCache<Pair<Uri, Edits>, Bitmap>(KEPT_PICTURES)

    init {
        scope.launch {
            for (item in items) {
                val photo = tools.editor.resolver.openToEdit(item.uri, Measures.EDGE)
                if (photo == null) item.isUnreadable = true
                else item.facts = tools.reader.read(item.uri, photo, settings.usesAi)
            }
        }
    }

    fun use(look: Preset) {
        this.look = look
    }

    /** One style for all, also for those that had been given another one. */
    fun choose(style: Style?) {
        look = null
        this.style = style
        items.forEach { it.choice = it.choice.copy(style = null) }
    }

    fun plan(item: BatchItem): Plan? =
        item.facts?.plan(item.choice.copy(style = item.choice.style ?: style), settings)

    /** What will be done to a photo. Null while nobody knows. */
    fun edits(item: BatchItem): Edits? = if (item.isUnreadable) null else look?.applyTo(Edits()) ?: plan(item)?.edits

    /** The corrected photo, small. Null when it cannot be made. */
    suspend fun picture(item: BatchItem, edits: Edits): Bitmap? {
        pictures[item.uri to edits]?.let { return it }
        val photo = tools.editor.resolver.openToEdit(item.uri, PICTURE_EDGE) ?: return null
        val picture = try {
            tools.render(photo, edits)
        } catch (e: GlException) {
            Log.w("Gyeol", "Could not draw the corrected photo", e)
            photo.bitmap
        }
        pictures.put(item.uri to edits, picture)
        return picture
    }

    fun jobs(): List<SaveJob> = chosen.mapNotNull { item -> edits(item)?.let { SaveJob(item.uri, it) } }

    override fun onRetained() = Unit
    override fun onEnteredComposition() = Unit
    override fun onExitedComposition() = Unit
    override fun onUnused() = scope.cancel()
    override fun onRetired() = scope.cancel()

    companion object {
        /** More would take minutes to read. */
        const val MOST = 300
        private const val KEPT_PICTURES = 40
        private const val PICTURE_EDGE = 480
    }
}
