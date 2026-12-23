package io.github.lsk0522.gyeol.edit

import android.net.Uri
import android.util.AtomicFile
import android.util.Log
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** Leaves the file as it was when the phone is full or switched off in the middle. */
internal fun File.replaceText(text: String) {
    val file = AtomicFile(this)
    try {
        parentFile?.mkdirs()
        val out = file.startWrite()
        try {
            out.write(text.toByteArray())
            file.finishWrite(out)
        } catch (e: IOException) {
            file.failWrite(out)
            throw e
        }
    } catch (e: IOException) {
        Log.w("Gyeol", "Could not write $name", e)
    }
}

/** What [replaceText] wrote, or null when there is nothing to read. */
internal fun File.readWhole(): String? = try {
    AtomicFile(this).readFully().decodeToString()
} catch (e: IOException) {
    if (exists()) Log.w("Gyeol", "Could not read $name", e)
    null
}

internal fun File.deleteWhole() = AtomicFile(this).delete()

/** A name for a file about the photo at this address. */
internal fun Uri.asFileName(): String = fingerprint(toString().toByteArray())

internal fun fingerprint(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).take(16).joinToString("") { "%02x".format(it) }
