package io.github.lsk0522.gyeol.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.AppIcon
import io.github.lsk0522.gyeol.core.IconChoice
import io.github.lsk0522.gyeol.core.ThemeMode
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin

/** The picture in a launcher icon fills 108dp, of which phones show the middle 72dp. */
private const val FULL_TO_SHOWN = 108f / 72f

/** The rounded square many phones cut icons into. */
private val IconShape: Shape = GenericShape { size, _ ->
    fun bend(v: Double) = (0.5 + 0.5 * sign(v) * abs(v).pow(2 / 4.6)).toFloat()
    for (step in 0 until 120) {
        val angle = 2 * PI * step / 120
        val x = bend(cos(angle)) * size.width
        val y = bend(sin(angle)) * size.height
        if (step == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

private val AppIcon.label: Int
    get() = when (this) {
        AppIcon.SILK -> R.string.icon_silk
        AppIcon.RING -> R.string.icon_ring
        AppIcon.WOVEN -> R.string.icon_woven
        AppIcon.FOLDED -> R.string.icon_folded
    }

@DrawableRes
private fun AppIcon.picture(dark: Boolean): Int = when (this) {
    AppIcon.SILK -> if (dark) R.mipmap.ic_silk_dark_full else R.mipmap.ic_silk_light_full
    AppIcon.RING -> if (dark) R.mipmap.ic_ring_dark_full else R.mipmap.ic_ring_light_full
    AppIcon.WOVEN -> if (dark) R.mipmap.ic_woven_dark_full else R.mipmap.ic_woven_light_full
    AppIcon.FOLDED -> if (dark) R.mipmap.ic_folded_dark_full else R.mipmap.ic_folded_light_full
}

@Composable
fun IconPicture(icon: AppIcon, dark: Boolean, size: Dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).clip(IconShape)) {
        Image(painterResource(icon.picture(dark)), null, Modifier.size(size).scale(FULL_TO_SHOWN))
    }
}

@Composable
fun IconScreen(choice: IconChoice, onBack: () -> Unit, onChoose: (IconChoice) -> Unit) {
    val appIsDark = LocalColors.current.isDark
    val follows = choice.mode == ThemeMode.SYSTEM
    val dark = choice.isDark(appIsDark)

    Screen(stringResource(R.string.settings_icon), onBack) {
        Preview(choice.icon, dark, follows)
        Group(Modifier.selectableGroup()) {
            AppIcon.entries.forEachIndexed { index, icon ->
                if (index > 0) Divider(start = RowSpace)
                val on = icon == choice.icon
                if (follows) {
                    PairRow(icon, on) { onChoose(choice.copy(icon = icon)) }
                } else {
                    SplitRow(icon, chosenDark = dark.takeIf { on }) {
                        onChoose(IconChoice(icon, if (it) ThemeMode.DARK else ThemeMode.LIGHT))
                    }
                }
            }
        }
        GroupNote(stringResource(R.string.icon_when))

        Group(Modifier.padding(top = 22.dp)) {
            SwitchRow(stringResource(R.string.icon_follow), follows) { on ->
                // Turning it off keeps the version that is showing now.
                val fixed = if (appIsDark) ThemeMode.DARK else ThemeMode.LIGHT
                onChoose(choice.copy(mode = if (on) ThemeMode.SYSTEM else fixed))
            }
        }
        GroupNote(stringResource(R.string.icon_follow_detail))
    }
}

@Composable
private fun Preview(icon: AppIcon, dark: Boolean, follows: Boolean) {
    val explanation = when {
        follows && dark -> R.string.icon_now_dark
        follows -> R.string.icon_now_light
        dark -> R.string.icon_always_dark
        else -> R.string.icon_always_light
    }
    Column(
        Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        IconPicture(icon, dark, 104.dp)
        Text(
            stringResource(explanation),
            Modifier.padding(top = 10.dp),
            size = 14.sp, color = LocalColors.current.muted, align = TextAlign.Center,
        )
    }
}

/** Light and dark together, chosen as one. */
@Composable
private fun PairRow(icon: AppIcon, on: Boolean, onSelect: () -> Unit) {
    val touch = rememberTouch()
    val choose = Modifier
        .selectable(on, touch.interaction, indication = null, role = Role.RadioButton, onClick = onSelect)
        .pressedRow(touch)
    IconRow(icon, on, choose) { dark -> IconPicture(icon, dark, 50.dp) }
}

/** Light and dark side by side, each chosen on its own. [chosenDark] is null when neither is. */
@Composable
private fun SplitRow(icon: AppIcon, chosenDark: Boolean?, onSelect: (dark: Boolean) -> Unit) {
    val name = stringResource(icon.label)
    val tint = LocalColors.current.tint
    IconRow(icon, on = chosenDark != null) { dark ->
        val on = chosenDark == dark
        val label = stringResource(if (dark) R.string.icon_dark_version else R.string.icon_light_version, name)
        BareKey(
            { onSelect(dark) },
            Modifier.semantics { selected = on; contentDescription = label },
            role = Role.RadioButton,
        ) {
            // The line sits outside the picture, in the space every picture has around it.
            val outline = if (on) Modifier.border(2.dp, tint, IconShape) else Modifier
            Box(outline.padding(4.dp)) { IconPicture(icon, dark, 46.dp) }
        }
    }
}

@Composable
private fun IconRow(
    icon: AppIcon,
    on: Boolean,
    modifier: Modifier = Modifier,
    picture: @Composable (dark: Boolean) -> Unit,
) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 72.dp).padding(horizontal = RowSpace, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        picture(false)
        picture(true)
        Text(stringResource(icon.label), Modifier.weight(1f).padding(start = 6.dp))
        if (on) Icon(R.drawable.ic_check, size = 22.dp, color = LocalColors.current.tint)
    }
}
