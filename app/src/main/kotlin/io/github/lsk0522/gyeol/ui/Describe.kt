package io.github.lsk0522.gyeol.ui

import android.text.format.DateFormat
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.edit.Adjustment
import io.github.lsk0522.gyeol.core.edit.Change
import io.github.lsk0522.gyeol.core.edit.ColorFile
import io.github.lsk0522.gyeol.core.edit.CurveChannel
import io.github.lsk0522.gyeol.core.edit.Edits
import io.github.lsk0522.gyeol.core.edit.Filter
import io.github.lsk0522.gyeol.core.edit.GlowStyle
import io.github.lsk0522.gyeol.core.edit.GradedZone
import io.github.lsk0522.gyeol.core.edit.LightShape
import io.github.lsk0522.gyeol.core.edit.LookChoice
import io.github.lsk0522.gyeol.core.edit.Part
import io.github.lsk0522.gyeol.core.edit.Preset
import io.github.lsk0522.gyeol.core.edit.Profile
import io.github.lsk0522.gyeol.core.edit.Repair
import io.github.lsk0522.gyeol.core.edit.changesTo
import io.github.lsk0522.gyeol.core.edit.countIn
import java.text.SimpleDateFormat
import java.util.Date

/** The colour files that were opened, for their names. */
internal val LocalColorFiles = staticCompositionLocalOf<List<ColorFile>> { emptyList() }

@get:StringRes
internal val Part.label: Int
    get() = when (this) {
        Part.FILTER -> R.string.panel_filters
        Part.LIGHT -> R.string.group_light
        Part.CURVE -> R.string.panel_curve
        Part.COLOR -> R.string.group_color
        Part.EFFECT -> R.string.group_effect
        Part.DETAIL -> R.string.group_detail
        Part.FRAME -> R.string.group_crop
        Part.PLACES -> R.string.part_places
    }

/** What [edits] have of this part, next to its name. */
@Composable
internal fun Part.detail(edits: Edits): String = when (this) {
    Part.FILTER -> edits.filter?.name().orEmpty()
    Part.CURVE -> stringResource(R.string.history_changed)
    Part.FRAME, Part.PLACES -> stringResource(R.string.part_frame_note)
    else -> edits.countIn(this).let { pluralStringResource(R.plurals.part_count, it, it) }
}

/** The name of a filter, a profile or a colour file. */
@Composable
internal fun LookChoice.name(): String {
    val known = Filter.find(id)?.label ?: Profile.find(id)?.label
    return if (known != null) stringResource(known) else LocalColorFiles.current.find { it.id == id }?.name.orEmpty()
}

@Composable
internal fun Preset.shownName(place: Int): String = name.ifEmpty { stringResource(R.string.preset_numbered, place + 1) }

/** Measured on the way, or said by the strength that goes with it. */
private val Quiet: Set<Adjustment> =
    setOf(
        Adjustment.ABERRATION_RED, Adjustment.ABERRATION_BLUE,
        Adjustment.LENS, Adjustment.LENS_BEND, Adjustment.LENS_SHADE, Adjustment.LENS_SHADE_FAR,
    ) + GradedZone.entries.map { it.hue }

/** What is worth telling about the way from these edits to [next]. */
private fun Edits.worthTelling(next: Edits): List<Change> {
    val all = changesTo(next)
    return all.filterNot { it is Change.Value && it.adjustment in Quiet }.ifEmpty { all }
}

@Composable
private fun Adjustment.told(value: Int): String = when {
    this == Adjustment.GLOW_STYLE -> stringResource(GlowStyle.entries[value].label)
    this == Adjustment.LENS_BLUR_SHAPE -> stringResource(LightShape.entries[value].label)
    range == 0..1 -> stringResource(if (value == 1) R.string.value_on else R.string.value_off)
    else -> format(value)
}

@Composable
private fun Change.name(): String = when (this) {
    is Change.Value -> adjustment.fullName()
    is Change.Bend -> stringResource(R.string.panel_curve).let {
        if (channel == CurveChannel.ALL) it else stringResource(R.string.name_of, it, stringResource(channel.label))
    }
    is Change.Frame -> stringResource(R.string.panel_crop)
    Change.Picked -> stringResource(R.string.panel_pick)
    is Change.Profiled -> stringResource(R.string.panel_profile)
    is Change.Filtered -> stringResource(R.string.panel_filters)
    is Change.Masked -> stringResource(R.string.history_mask)
    is Change.Repaired -> stringResource(
        when (val last = repair) {
            is Repair.Patch -> if (last.heals) R.string.panel_heal else R.string.panel_clone
            is Repair.RedEye -> R.string.panel_red_eye
            is Repair.Erase, null -> R.string.history_repair
        },
    )
}

/** How it is now, or null when there is nothing short to say. */
@Composable
private fun Change.value(): String? = when (this) {
    is Change.Value -> adjustment.told(to)
    is Change.Bend, Change.Picked -> null
    is Change.Frame -> ratioName(ratio)
    is Change.Profiled -> choice?.name() ?: stringResource(R.string.history_removed)
    is Change.Filtered -> choice?.name() ?: stringResource(R.string.history_removed)
    is Change.Masked -> count?.let { pluralStringResource(R.plurals.mask_count, it, it) }
    is Change.Repaired -> if (repair == null) null else stringResource(R.string.mask_added)
}

/** One step of the history: what was changed, and how. */
@Composable
internal fun describeStep(from: Edits, to: Edits): Pair<String, String> {
    val changes = from.worthTelling(to)
    val first = changes.firstOrNull() ?: return "" to ""
    if (changes.size > 1) {
        return stringResource(R.string.history_and_more, first.name(), changes.size - 1) to ""
    }
    val value = if (first is Change.Value) {
        stringResource(R.string.history_from_to, first.adjustment.told(first.from), first.adjustment.told(first.to))
    } else {
        first.value() ?: stringResource(R.string.history_changed)
    }
    return first.name() to value
}

/** Such as "Exposure +0.34, Contrast +12 and 3 more". */
@Composable
internal fun summary(edits: Edits): String {
    val changes = Edits().worthTelling(edits)
    val told = changes.take(MOST_TOLD).map { change -> listOfNotNull(change.name(), change.value()).joinToString(" ") }
        .joinToString()
    val rest = changes.size - MOST_TOLD
    return if (rest > 0) stringResource(R.string.history_and_more, told, rest) else told
}

private const val MOST_TOLD = 3

/** The names of what was changed. */
@Composable
internal fun changedNames(edits: Edits): String = Edits().worthTelling(edits).map { it.name() }.joinToString()

/** Such as "오늘 오전 9:41", or only the day when it was longer ago. */
@Composable
internal fun whenEdited(millis: Long): String {
    val today = epochDay(System.currentTimeMillis())
    val day = epochDay(millis)
    val name = dayName(day, today)
    if (day < today - 1) return name
    val locale = LocalConfiguration.current.language
    val hours = if (DateFormat.is24HourFormat(LocalContext.current)) "Hm" else "hm"
    val time = SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, hours), locale).format(Date(millis))
    return "$name $time"
}
