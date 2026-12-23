package io.github.lsk0522.gyeol.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.AppSettings
import io.github.lsk0522.gyeol.core.Scene
import io.github.lsk0522.gyeol.core.SceneColors
import io.github.lsk0522.gyeol.core.ThemeMode

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ThemeScreen(
    settings: AppSettings,
    onBack: () -> Unit,
    onOpenSceneColors: () -> Unit,
    onSelect: (ThemeMode) -> Unit,
) {
    val colors = LocalColors.current
    Screen(stringResource(R.string.settings_theme), onBack) {
        Group(Modifier.padding(top = 6.dp)) {
            Row(Modifier.selectableGroup().padding(8.dp)) {
                ThemeMode.entries.forEach { mode ->
                    ModeChoice(mode, on = mode == settings.themeMode, settings.sceneColors, Modifier.weight(1f)) {
                        onSelect(mode)
                    }
                }
            }
        }
        val explanation = when {
            settings.themeMode != ThemeMode.SYSTEM -> R.string.theme_fixed_detail
            isSystemInDarkTheme() -> R.string.theme_following_dark
            else -> R.string.theme_following_light
        }
        GroupNote(stringResource(explanation))

        GroupTitle(stringResource(R.string.settings_scene))
        Group {
            FlowRow(
                Modifier.padding(horizontal = RowSpace, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Scene.entries.forEach { scene ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SceneDot(settings.sceneColors.accent(scene, colors.isDark).fill.toColor())
                        Text(stringResource(scene.label), size = 16.sp)
                    }
                }
            }
            Divider(start = RowSpace)
            LinkRow(stringResource(R.string.theme_change_scene), onClick = onOpenSceneColors)
        }
    }
}

@Composable
private fun ModeChoice(
    mode: ThemeMode,
    on: Boolean,
    sceneColors: SceneColors,
    modifier: Modifier,
    onSelect: () -> Unit,
) {
    val colors = LocalColors.current
    val touch = rememberTouch()
    Column(
        modifier
            .selectable(on, touch.interaction, indication = null, role = Role.RadioButton, onClick = onSelect)
            .clip(RoundedCornerShape(8.dp))
            .pressedRow(touch)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ModePreview(mode, sceneColors)
        Text(stringResource(mode.label), size = 15.sp, maxLines = 1)
        if (on) {
            Icon(R.drawable.ic_check_circle_fill, size = 24.dp, color = colors.tint)
        } else {
            Box(Modifier.size(24.dp).padding(2.dp).border(1.5.dp, colors.faint, CircleShape))
        }
    }
}

/** A tiny drawing of the app in [mode]. System shows light and dark split on the diagonal. */
@Composable
private fun ModePreview(mode: ThemeMode, sceneColors: SceneColors) {
    val shape = RoundedCornerShape(10.dp)
    Box(Modifier.fillMaxWidth().height(142.dp).clip(shape).border(1.5.dp, LocalColors.current.line, shape)) {
        if (mode != ThemeMode.DARK) MiniScreen(LightColors, sceneColors)
        if (mode != ThemeMode.LIGHT) {
            val clip = if (mode == ThemeMode.DARK) Modifier else Modifier.drawWithContent {
                val corner = Path().apply {
                    moveTo(size.width, 0f)
                    lineTo(size.width, size.height)
                    lineTo(0f, size.height)
                    close()
                }
                clipPath(corner) { this@drawWithContent.drawContent() }
            }
            MiniScreen(DarkColors, sceneColors, clip)
        }
    }
}

@Composable
private fun MiniScreen(colors: GyeolColors, sceneColors: SceneColors, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxSize().background(colors.page).padding(horizontal = 7.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(Modifier.fillMaxWidth(0.46f).height(9.dp).background(colors.ink, RoundedCornerShape(3.dp)))
        listOf(Scene.LANDSCAPE to Scene.NIGHT, Scene.PORTRAIT to Scene.OVEREXPOSED).forEach { (left, right) ->
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                listOf(left, right).forEach {
                    val fill = sceneColors.accent(it, colors.isDark).fill.toColor()
                    Box(Modifier.weight(1f).fillMaxSize().background(fill, RoundedCornerShape(6.dp)))
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(18.dp).background(colors.cell, RoundedCornerShape(6.dp)))
    }
}
