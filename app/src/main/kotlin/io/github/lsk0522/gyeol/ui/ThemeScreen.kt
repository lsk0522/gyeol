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
import androidx.compose.foundation.selection.selectableGroup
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
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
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
        Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            ThemeMode.entries.forEach { mode ->
                val on = mode == settings.themeMode
                val tone = if (on) colors.inkTone else colors.surfaceTone
                Key(
                    { onSelect(mode) },
                    Modifier.weight(1f).semantics { selected = on },
                    tone,
                    radius = 15.dp,
                    role = Role.RadioButton,
                ) {
                    Column(
                        Modifier.padding(7.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        ModePreview(mode, settings.sceneColors)
                        Text(
                            stringResource(mode.label),
                            size = 15.5.sp, weight = FontWeight.Bold, color = tone.content, maxLines = 1,
                        )
                    }
                }
            }
        }

        val (title, detail) = when (settings.themeMode) {
            ThemeMode.SYSTEM -> R.string.theme_following to
                if (isSystemInDarkTheme()) R.string.theme_following_dark else R.string.theme_following_light
            ThemeMode.LIGHT -> R.string.theme_fixed_light to R.string.theme_fixed_detail
            ThemeMode.DARK -> R.string.theme_fixed_dark to R.string.theme_fixed_detail
        }
        Card(Modifier.padding(top = 20.dp)) {
            CardRow(R.drawable.ic_device_mobile, stringResource(title), detail = stringResource(detail))
        }

        SectionTitle(stringResource(R.string.settings_scene))
        Card {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Scene.entries.forEach { scene ->
                        val tone = settings.sceneColors.accent(scene, colors.isDark).toTone()
                        Box(Modifier.raised(tone, radius = 11.dp, depth = 3.dp).padding(horizontal = 13.dp, vertical = 8.dp)) {
                            Text(stringResource(scene.label), size = 15.sp, weight = FontWeight.Bold, color = tone.content)
                        }
                    }
                }
                TextKey(
                    stringResource(R.string.theme_change_scene),
                    onOpenSceneColors,
                    Modifier.fillMaxWidth(),
                    icon = R.drawable.ic_palette,
                    outline = colors.line,
                )
            }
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
        modifier.fillMaxSize().background(colors.background).padding(horizontal = 7.dp, vertical = 9.dp),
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
        Box(Modifier.fillMaxWidth().height(18.dp).background(colors.surface, RoundedCornerShape(6.dp)))
    }
}
