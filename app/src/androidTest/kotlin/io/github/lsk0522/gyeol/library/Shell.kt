package io.github.lsk0522.gyeol.library

import android.os.ParcelFileDescriptor
import androidx.test.platform.app.InstrumentationRegistry

/** Runs a command as another program would, and waits for it only when the result is called. */
fun startShell(command: String): () -> String {
    val output = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
    return { ParcelFileDescriptor.AutoCloseInputStream(output).bufferedReader().use { it.readText() } }
}

/** Waits until the command is done, and returns what it printed. */
fun shell(command: String): String = startShell(command)()
