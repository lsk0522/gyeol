package io.github.lsk0522.gyeol.ui

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.retain.retain
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import io.github.lsk0522.gyeol.auto.AutoMemory
import io.github.lsk0522.gyeol.auto.AutoSession
import io.github.lsk0522.gyeol.auto.AutoTools
import io.github.lsk0522.gyeol.core.AppSettings
import io.github.lsk0522.gyeol.core.auto.AutoSettings
import io.github.lsk0522.gyeol.core.auto.Choice

private val MemorySaver = listSaver<AutoMemory, String?>({ it.encode() }, { AutoMemory.decode(it) })

/** Where a photo starts: with the three styles, or corrected and saved right away. */
private fun AutoSettings.start() =
    if (appliesAtOnce) AutoMemory(Choice(style = style), choosing = false) else AutoMemory()

/** Holds on to [AutoSession] while the screen is turned, and to what was decided for longer than that. */
@Composable
internal fun rememberAutoSession(
    corrected: Corrected, tools: AutoTools, settings: AppSettings, start: AutoMemory = settings.auto.start(),
): AutoSession {
    var memory by rememberSaveable(corrected, stateSaver = MemorySaver) { mutableStateOf(start) }
    val session = retain(corrected) { AutoSession(tools, corrected.uri, settings.auto, memory) }
    LaunchedEffect(session) { snapshotFlow { session.memory }.collect { memory = it } }
    return session
}

/** Corrects one photo of its own. */
@Composable
internal fun AutoPages(
    corrected: Corrected,
    tools: AutoTools,
    settings: AppSettings,
    @StringRes backTo: Int,
    onBack: () -> Unit,
    onFinish: () -> Unit,
    onEdit: (Edited) -> Unit,
    update: ((AppSettings) -> AppSettings) -> Unit,
) {
    val session = rememberAutoSession(corrected, tools, settings)
    AutoScreen(
        session, settings, backTo,
        AutoEnd.Save(
            hasPlace = corrected.takenAt != null,
            onEdit = { onEdit(Edited(corrected.uri, corrected.takenAt, start = it)) },
            onLearn = { plan ->
                update { it.copy(auto = it.auto.learned(plan.reading.subject, plan.style, plan.strength)) }
            },
            onFinish = onFinish,
        ),
        onBack,
    )
}
