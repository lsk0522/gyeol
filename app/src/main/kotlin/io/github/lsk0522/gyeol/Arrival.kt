package io.github.lsk0522.gyeol

import android.content.Intent
import android.net.Uri
import android.os.Build

/** Photos that another app has sent here, or asked to edit. */
data class Arrival(val uris: List<Uri>, val byHand: Boolean) {
    companion object {
        /** Null when [intent] brings none. */
        fun from(intent: Intent, ownPackage: String): Arrival? {
            val uris = when (intent.action) {
                Intent.ACTION_SEND -> listOfNotNull(intent.stream(Uri::class.java))
                Intent.ACTION_SEND_MULTIPLE -> intent.streams()
                Intent.ACTION_EDIT -> listOfNotNull(intent.data)
                else -> emptyList()
            }
            // Anything else could name a file of this app's own, which would end up in the gallery for all to see.
            val safe = uris.filter { it.scheme == "content" && it.authority?.startsWith(ownPackage) != true }.distinct()
            return if (safe.isEmpty()) null else Arrival(safe, byHand = intent.action == Intent.ACTION_EDIT)
        }

        private fun <T> Intent.stream(type: Class<T>): T? =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) getParcelableExtra(Intent.EXTRA_STREAM, type)
            else @Suppress("DEPRECATION") type.cast(getParcelableExtra(Intent.EXTRA_STREAM))

        private fun Intent.streams(): List<Uri> =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
            } else {
                @Suppress("DEPRECATION") getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
            }
    }
}
