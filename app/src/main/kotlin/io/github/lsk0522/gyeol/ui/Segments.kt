package io.github.lsk0522.gyeol.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * A few short choices side by side, one of them on. [selected] is null when none of them fits.
 *
 * @param fills whether they take up all of the width
 * @param isSmall whether they share a line with something else
 */
@Composable
fun <T> Segments(
    options: List<T>,
    selected: T?,
    name: @Composable (T) -> String,
    fills: Boolean = false,
    isSmall: Boolean = false,
    onSelect: (T) -> Unit,
) {
    val colors = LocalColors.current
    val shape = RoundedCornerShape(8.dp)
    Row(
        Modifier.clip(shape).background(colors.field).padding(2.dp).selectableGroup(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEach { option ->
            val on = option == selected
            val touch = rememberTouch()
            Box(
                // Longer words get more room.
                (if (fills) Modifier.weight(name(option).length + 3f) else Modifier)
                    .selectable(on, touch.interaction, indication = null, role = Role.RadioButton) { onSelect(option) }
                    .shrinks(touch)
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (!on) Color.Transparent else if (colors.isDark) colors.faint else colors.cell)
                    .pressShade(touch)
                    .heightIn(min = 34.dp)
                    .padding(horizontal = if (fills) 4.dp else if (isSmall) 7.dp else 13.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    name(option),
                    size = if (isSmall) 13.sp else 14.5.sp,
                    weight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (on) colors.tint else colors.ink,
                    maxLines = 1,
                )
            }
        }
    }
}
