package io.github.lsk0522.gyeol.ui

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.edit.Adjustment
import io.github.lsk0522.gyeol.core.edit.LightShape
import io.github.lsk0522.gyeol.core.edit.lightShape
import io.github.lsk0522.gyeol.edit.EditorSession

@get:DrawableRes
private val LightShape.icon: Int
    get() = when (this) {
        LightShape.CIRCLE -> R.drawable.ic_circle
        LightShape.BUBBLE -> R.drawable.ic_circle_notch
        LightShape.PENTAGON -> R.drawable.ic_pentagon
        LightShape.RING -> R.drawable.ic_record
        LightShape.CAT_EYE -> R.drawable.ic_eye
        LightShape.OVAL -> R.drawable.ic_egg
    }

@get:DrawableRes
private val LightShape.selectedIcon: Int
    get() = when (this) {
        LightShape.CIRCLE -> R.drawable.ic_circle_fill
        LightShape.BUBBLE -> R.drawable.ic_circle_notch_fill
        LightShape.PENTAGON -> R.drawable.ic_pentagon_fill
        LightShape.RING -> R.drawable.ic_record_fill
        LightShape.CAT_EYE -> R.drawable.ic_eye_fill
        LightShape.OVAL -> R.drawable.ic_egg_fill
    }

/** Blurs what is behind, as a large lens does. */
@Composable
internal fun BlurPanel(session: EditorSession, state: EditorState) = Padded {
    IconSegments(
        LightShape.entries, session.edits.lightShape, { stringResource(it.label) }, { if (it) selectedIcon else icon },
    ) { session.apply(session.edits.with(Adjustment.LENS_BLUR_SHAPE, it.ordinal)) }
    Panel.BLUR.adjustments.forEach { adjustment ->
        when (adjustment) {
            Adjustment.LENS_BLUR_SHAPE -> Unit
            Adjustment.LENS_BLUR -> AiSlider(session, state, adjustment) {
                val isUntouched = session.edits.let {
                    it[Adjustment.LENS_BLUR_FOCUS] == Adjustment.LENS_BLUR_FOCUS.default &&
                        it[Adjustment.LENS_BLUR_RANGE] == Adjustment.LENS_BLUR_RANGE.default
                }
                if (isUntouched) session.places.focusOnSubject()
            }
            else -> EditSlider(session, adjustment)
        }
    }
}

/** Shows near places in red and far ones in blue. */
@Composable
internal fun DepthRow(state: EditorState) {
    val ai = LocalAi.current
    val places = state.places
    SwitchLine(stringResource(R.string.blur_show_depth), places.showsDepth, { on ->
        if (on) state.withAi(ai) { places.showsDepth = true } else places.showsDepth = false
    })
}
