package io.github.lsk0522.gyeol.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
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
fun IconScreen(saved: IconChoice, onBack: () -> Unit, onApply: (IconChoice) -> Unit) {
    val appIsDark = LocalColors.current.isDark
    var icon by rememberSaveable { mutableStateOf(saved.icon) }
    var mode by rememberSaveable { mutableStateOf(saved.mode) }
    val choice = IconChoice(icon, mode)
    val follows = mode == ThemeMode.SYSTEM
    val dark = choice.isDark(appIsDark)

    Screen(stringResource(R.string.settings_icon), onBack) {
        Preview(icon, dark, follows)
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            AppIcon.entries.chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    row.forEach { each ->
                        Column(Modifier.weight(1f)) {
                            if (follows) {
                                PairTile(each, on = each == icon) { icon = each }
                            } else {
                                SplitTile(each, chosenDark = dark.takeIf { each == icon }) {
                                    icon = each
                                    mode = if (it) ThemeMode.DARK else ThemeMode.LIGHT
                                }
                            }
                            IconName(each, on = each == icon)
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        SwitchRow(
            R.drawable.ic_circle_half,
            stringResource(R.string.icon_follow),
            stringResource(R.string.icon_follow_detail),
            checked = follows,
        ) { on -> mode = if (on) ThemeMode.SYSTEM else if (appIsDark) ThemeMode.DARK else ThemeMode.LIGHT }

        MainKey(
            stringResource(R.string.icon_apply),
            { onApply(choice) },
            Modifier.padding(top = 14.dp),
            enabled = choice != saved,
        )
        Text(
            stringResource(R.string.icon_when),
            Modifier.fillMaxWidth().padding(top = 14.dp),
            size = 14.5.sp, color = LocalColors.current.muted, align = TextAlign.Center,
        )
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
        Modifier.fillMaxWidth().padding(bottom = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        IconPicture(icon, dark, 120.dp)
        Text(stringResource(R.string.app_name), Modifier.padding(top = 10.dp), size = 17.sp, weight = FontWeight.Bold)
        Text(stringResource(explanation), size = 14.5.sp, color = LocalColors.current.muted, align = TextAlign.Center)
    }
}

/** Light and dark together, chosen as one. */
@Composable
private fun PairTile(icon: AppIcon, on: Boolean, onSelect: () -> Unit) {
    val name = stringResource(icon.label)
    Key(
        onSelect,
        Modifier.fillMaxWidth().semantics { selected = on; contentDescription = name },
        radius = 18.dp,
        role = Role.RadioButton,
    ) {
        Row(
            Modifier.selectionOutline(on, radius = 18.dp).fillMaxWidth().padding(vertical = 17.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        ) {
            IconPicture(icon, dark = false, 60.dp)
            IconPicture(icon, dark = true, 60.dp)
        }
    }
}

/** Light and dark side by side, each chosen on its own. [chosenDark] is null when neither is. */
@Composable
private fun SplitTile(icon: AppIcon, chosenDark: Boolean?, onSelect: (dark: Boolean) -> Unit) {
    val name = stringResource(icon.label)
    val surface = LocalColors.current.surface
    Row(
        Modifier
            .fillMaxWidth()
            .drawBehind { drawRoundRect(surface, cornerRadius = CornerRadius(18.dp.toPx())) }
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.Center,
    ) {
        listOf(false, true).forEach { dark ->
            val on = chosenDark == dark
            val label = stringResource(if (dark) R.string.icon_dark_version else R.string.icon_light_version, name)
            BareKey(
                { onSelect(dark) },
                Modifier.semantics { selected = on; contentDescription = label },
                role = Role.RadioButton,
            ) {
                Box(Modifier.selectionOutline(on, radius = 22.dp).padding(horizontal = 6.dp, vertical = 9.dp)) {
                    IconPicture(icon, dark, 60.dp)
                }
            }
        }
    }
}

@Composable
private fun IconName(icon: AppIcon, on: Boolean) {
    Row(
        Modifier.padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(icon.label), size = 15.5.sp, weight = if (on) FontWeight.ExtraBold else FontWeight.Medium)
        if (on) Icon(R.drawable.ic_check_circle_fill, size = 18.dp)
    }
}
