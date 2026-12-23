package io.github.lsk0522.gyeol.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.auto.Finding
import io.github.lsk0522.gyeol.core.auto.Plan
import io.github.lsk0522.gyeol.core.auto.Problem
import io.github.lsk0522.gyeol.core.auto.Style
import io.github.lsk0522.gyeol.core.auto.Subject
import io.github.lsk0522.gyeol.core.auto.answerTo
import java.util.Locale
import kotlin.math.abs

@get:StringRes
internal val Subject.label: Int
    get() = when (this) {
        Subject.PORTRAIT -> R.string.scene_portrait
        Subject.LANDSCAPE -> R.string.scene_landscape
        Subject.NIGHT -> R.string.scene_night
        Subject.FOOD -> R.string.subject_food
        Subject.ANIMAL -> R.string.subject_animal
        Subject.INDOOR -> R.string.subject_indoor
        Subject.DOCUMENT -> R.string.subject_document
        Subject.OTHER -> R.string.subject_other
    }

@get:StringRes
internal val Style.label: Int
    get() = when (this) {
        Style.NATURAL -> R.string.style_natural
        Style.VIVID -> R.string.style_vivid
        Style.MOOD -> R.string.style_mood
    }

/** For places with room for one word only. */
@get:StringRes
internal val Style.shortLabel: Int
    get() = when (this) {
        Style.NATURAL -> R.string.style_natural_short
        Style.VIVID -> R.string.style_vivid_short
        Style.MOOD -> R.string.style_mood_short
    }

/**
 * How a problem is told.
 *
 * @property name in one or two words
 * @property reason why the app thinks so. Can take [Finding.measured].
 * @property first what was done, when something else follows
 * @property last what was done, at the end of the sentence
 */
internal class ProblemText(
    @StringRes val name: Int, @StringRes val title: Int, @StringRes val reason: Int,
    @StringRes val first: Int, @StringRes val last: Int, @DrawableRes val icon: Int,
)

internal val Problem.text: ProblemText
    get() = when (this) {
        Problem.BACKLIT -> Backlit
        Problem.LOW_LIGHT -> LowLight
        Problem.DARK -> Dark
        Problem.BRIGHT -> Bright
        Problem.FLAT -> Flat
        Problem.HAZY -> Hazy
        Problem.DEEP_SHADOWS -> DeepShadows
        Problem.STRONG_HIGHLIGHTS -> StrongHighlights
        Problem.WARM_CAST -> WarmCast
        Problem.COOL_CAST -> CoolCast
        Problem.GREEN_CAST -> GreenCast
        Problem.PINK_CAST -> PinkCast
        Problem.DULL -> Dull
        Problem.GARISH -> Garish
        Problem.NOISY -> Noisy
        Problem.BLURRED -> Blurred
        Problem.TILTED -> Tilted
    }

private val Backlit = ProblemText(
    R.string.backlit, R.string.backlit_title, R.string.backlit_reason,
    R.string.fix_shadows_first, R.string.fix_shadows_last, R.drawable.ic_user_focus,
)
private val LowLight = ProblemText(
    R.string.low_light, R.string.low_light_title, R.string.low_light_reason,
    R.string.fix_dark_first, R.string.fix_dark_last, R.drawable.ic_moon_stars,
)
private val Dark = ProblemText(
    R.string.dark, R.string.dark_title, R.string.middle_reason,
    R.string.fix_dark_first, R.string.fix_dark_last, R.drawable.ic_sun_dim,
)
private val Bright = ProblemText(
    R.string.bright, R.string.bright_title, R.string.middle_reason,
    R.string.fix_bright_first, R.string.fix_bright_last, R.drawable.ic_sun,
)
private val Flat = ProblemText(
    R.string.flat, R.string.flat_title, R.string.flat_reason,
    R.string.fix_flat_first, R.string.fix_flat_last, R.drawable.ic_circle_half,
)
private val Hazy = ProblemText(
    R.string.hazy, R.string.hazy_title, R.string.hazy_reason,
    R.string.fix_hazy_first, R.string.fix_hazy_last, R.drawable.ic_cloud_fog,
)
private val DeepShadows = ProblemText(
    R.string.deep_shadows, R.string.deep_shadows_title, R.string.deep_shadows_reason,
    R.string.fix_shadows_first, R.string.fix_shadows_last, R.drawable.ic_mountains,
)
private val StrongHighlights = ProblemText(
    R.string.strong_highlights, R.string.strong_highlights_title, R.string.strong_highlights_reason,
    R.string.fix_bright_first, R.string.fix_bright_last, R.drawable.ic_sun,
)
private val WarmCast = ProblemText(
    R.string.warm_cast, R.string.warm_cast_title, R.string.warm_cast_reason,
    R.string.fix_warm_first, R.string.fix_warm_last, R.drawable.ic_thermometer,
)
private val CoolCast = ProblemText(
    R.string.cool_cast, R.string.cool_cast_title, R.string.cool_cast_reason,
    R.string.fix_cool_first, R.string.fix_cool_last, R.drawable.ic_thermometer,
)
private val GreenCast = ProblemText(
    R.string.green_cast, R.string.green_cast_title, R.string.green_cast_reason,
    R.string.fix_green_first, R.string.fix_green_last, R.drawable.ic_eyedropper,
)
private val PinkCast = ProblemText(
    R.string.pink_cast, R.string.pink_cast_title, R.string.pink_cast_reason,
    R.string.fix_pink_first, R.string.fix_pink_last, R.drawable.ic_eyedropper,
)
private val Dull = ProblemText(
    R.string.dull, R.string.dull_title, R.string.dull_reason,
    R.string.fix_dull_first, R.string.fix_dull_last, R.drawable.ic_drop_half,
)
private val Garish = ProblemText(
    R.string.garish, R.string.garish_title, R.string.garish_reason,
    R.string.fix_garish_first, R.string.fix_garish_last, R.drawable.ic_drop,
)
private val Noisy = ProblemText(
    R.string.noisy, R.string.noisy_title, R.string.noisy_reason,
    R.string.fix_noisy_first, R.string.fix_noisy_last, R.drawable.ic_grains,
)
private val Blurred = ProblemText(
    R.string.blurred, R.string.blurred_title, R.string.blurred_reason,
    R.string.fix_blurred_first, R.string.fix_blurred_last, R.drawable.ic_aperture,
)
private val Tilted = ProblemText(
    R.string.tilted, R.string.tilted_title, R.string.tilted_reason,
    R.string.fix_tilted_first, R.string.fix_tilted_last, R.drawable.ic_angle,
)

/** Such as "풍경, 어두움". */
@Composable
internal fun headline(plan: Plan): String {
    val subject = plan.reading.subject.takeIf { it != Subject.OTHER }?.let { stringResource(it.label) }
    val problem = plan.reading.findings.firstOrNull()?.let { stringResource(it.problem.text.name) }
    return listOfNotNull(subject, problem).joinToString().ifEmpty { stringResource(R.string.auto_even) }
}

/** What was done about the two most important problems, in one sentence. */
@Composable
internal fun summary(plan: Plan): String {
    // Two problems can have the same answer.
    val texts = plan.answered.map { it.text }.distinctBy { it.last }.take(2)
    val sentence = when (texts.size) {
        0 -> stringResource(R.string.auto_light_touch)
        1 -> stringResource(texts[0].last)
        else -> stringResource(R.string.fix_two, stringResource(texts[0].first), stringResource(texts[1].last))
    }
    return sentence.replaceFirstChar { it.uppercase() }
}

@Composable
internal fun reason(finding: Finding): String {
    val text = finding.problem.text
    val number = if (finding.problem == Problem.TILTED) degrees(finding.measured) else "${finding.measured}"
    return stringResource(text.reason, number)
}

/** What answers a problem, such as "노출 +0.80". Null when nothing does. */
@Composable
internal fun answer(plan: Plan, problem: Problem): String? {
    if (problem !in plan.answered) return null
    if (problem == Problem.TILTED) return stringResource(R.string.auto_turned, degrees(plan.edits.crop.angle))
    val adjustment = plan.edits.answerTo(problem) ?: return null
    return "${stringResource(adjustment.label)} ${adjustment.format(plan.edits[adjustment])}"
}

private fun degrees(tenths: Int) = String.format(Locale.ROOT, "%.1f", abs(tenths) / 10f)
