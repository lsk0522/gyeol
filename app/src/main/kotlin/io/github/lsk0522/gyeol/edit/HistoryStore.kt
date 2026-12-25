package io.github.lsk0522.gyeol.edit

import android.net.Uri
import io.github.lsk0522.gyeol.core.edit.EditHistory
import io.github.lsk0522.gyeol.core.edit.Version
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/** Keeps the steps taken on each photo, and the versions of it that the user wanted to keep. */
class HistoryStore(private val directory: File, scope: CoroutineScope) {
    /** Done one after the other, so what was written last is also what is read next. */
    private val work = Channel<() -> Unit>(Channel.UNLIMITED)

    init {
        scope.launch(Dispatchers.IO) { for (job in work) job() }
    }

    suspend fun history(uri: Uri): EditHistory? = read { file(uri, STEPS).readWhole()?.let(EditHistory::decode) }

    fun put(uri: Uri, history: EditHistory) {
        work.trySend {
            val file = file(uri, STEPS)
            val isNew = !file.exists()
            file.replaceText(history.encode())
            if (isNew) forgetOldest()
        }
    }

    /** Forgets the steps. Versions stay, because the user made them on purpose. */
    fun forget(uri: Uri) {
        work.trySend { file(uri, STEPS).deleteWhole() }
    }

    suspend fun versions(uri: Uri): List<Version> =
        read { file(uri, VERSIONS).readWhole()?.let(Version::decode).orEmpty() }

    fun put(uri: Uri, versions: List<Version>) {
        work.trySend {
            val file = file(uri, VERSIONS)
            if (versions.isEmpty()) file.deleteWhole() else file.replaceText(Version.encode(versions))
        }
    }

    private suspend fun <T> read(from: () -> T): T {
        val result = CompletableDeferred<T>()
        work.trySend { result.complete(from()) }
        return result.await()
    }

    /** Versions stay, because the user made them on purpose. */
    private fun forgetOldest() = directory.listFiles { file -> file.extension == STEPS }.orEmpty()
        .sortedByDescending { it.lastModified() }.drop(LIMIT).forEach { it.deleteWhole() }

    private fun file(uri: Uri, kind: String) = File(directory, "${uri.asFileName()}.$kind")

    private companion object {
        const val STEPS = "steps"
        const val VERSIONS = "versions"
        const val LIMIT = 50
    }
}
