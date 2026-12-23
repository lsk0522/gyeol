package io.github.lsk0522.gyeol.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lsk0522.gyeol.core.AppSettings
import io.github.lsk0522.gyeol.core.BottomBar
import io.github.lsk0522.gyeol.core.Destination

private const val MAX_LABEL_SCALE = 1.2f

/** The pages inside the settings tab. */
enum class SettingsPage { HOME, BAR, THEME, SCENE_COLORS }

private data class Place(val destination: Destination, val page: SettingsPage)

/** Tabs fade. Pages inside settings also slide a little: in from the right, back out to it. */
private fun AnimatedContentTransitionScope<Place>.pageChange(): ContentTransform {
    val fade = fadeIn(tween(180)) togetherWith fadeOut(tween(140))
    if (initialState.destination != targetState.destination) return fade
    val side = if (targetState.page.ordinal > initialState.page.ordinal) 1 else -1
    return slideInHorizontally(tween(220)) { side * it / 8 } + fadeIn(tween(180)) togetherWith
        slideOutHorizontally(tween(220)) { -side * it / 8 } + fadeOut(tween(140))
}

@Composable
fun GyeolRoot(settings: AppSettings, update: ((AppSettings) -> AppSettings) -> Unit) {
    CompositionLocalProvider(LocalTouchVibration provides settings.touchVibration) { Tabs(settings, update) }
}

@Composable
private fun Tabs(settings: AppSettings, update: ((AppSettings) -> AppSettings) -> Unit) {
    val bar = settings.bottomBar
    val start = bar.tabs.first()
    var current by rememberSaveable { mutableStateOf(start) }
    var page by rememberSaveable { mutableStateOf(SettingsPage.HOME) }
    val saved = rememberSaveableStateHolder()

    val open = { destination: Destination ->
        current = destination
        page = SettingsPage.HOME
    }
    // A tab that is not in the bar was reached from the menu, so back returns there.
    val previous = if (current in bar.tabs) start else BottomBar.PINNED
    BackHandler(enabled = current != start || page != SettingsPage.HOME) {
        if (page != SettingsPage.HOME) page = SettingsPage.HOME else open(previous)
    }

    Column(Modifier.fillMaxSize().background(LocalColors.current.background)) {
        Box(Modifier.weight(1f)) {
            // The old page stays for a moment, which also lets a pressed button finish moving.
            AnimatedContent(Place(current, page), transitionSpec = { pageChange() }, label = "page") { place ->
                saved.SaveableStateProvider("$place") {
                    when (place.destination) {
                        Destination.MENU -> MenuScreen(open)
                        Destination.SETTINGS -> SettingsPages(place.page, { page = it }, settings, update)
                        else -> PlaceholderScreen(place.destination)
                    }
                }
            }
        }
        BottomBarView(bar, selected = if (current in bar.tabs) current else BottomBar.PINNED, open)
    }
}

@Composable
private fun SettingsPages(
    page: SettingsPage,
    onOpen: (SettingsPage) -> Unit,
    settings: AppSettings,
    update: ((AppSettings) -> AppSettings) -> Unit,
) {
    val back = { onOpen(SettingsPage.HOME) }
    when (page) {
        SettingsPage.HOME -> SettingsScreen(settings, onOpen, update)
        SettingsPage.BAR -> BarEditScreen(settings.bottomBar, back) { change ->
            update { it.copy(bottomBar = change(it.bottomBar)) }
        }
        SettingsPage.THEME -> ThemeScreen(settings, back, { onOpen(SettingsPage.SCENE_COLORS) }) { mode ->
            update { it.copy(themeMode = mode) }
        }
        SettingsPage.SCENE_COLORS -> SceneColorsScreen(settings.sceneColors, back) { change ->
            update { it.copy(sceneColors = change(it.sceneColors)) }
        }
    }
}

@Composable
private fun BottomBarView(bar: BottomBar, selected: Destination, onSelect: (Destination) -> Unit) {
    val colors = LocalColors.current
    // Five labels share one line, so they grow with the text setting only up to a point.
    val density = LocalDensity.current
    val capped = Density(density.density, density.fontScale.coerceAtMost(MAX_LABEL_SCALE))
    CompositionLocalProvider(LocalDensity provides capped) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(colors.bar)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                .padding(horizontal = 8.dp)
                .selectableGroup(),
        ) {
            bar.tabs.forEach { tab ->
                val on = tab == selected
                val touch = rememberTouch()
                val focused by touch.interaction.collectIsFocusedAsState()
                Column(
                    Modifier
                        .weight(1f)
                        .selectable(on, touch.interaction, indication = null, role = Role.Tab) { onSelect(tab) }
                        .padding(top = 9.dp, bottom = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier
                            .size(54.dp, 38.dp)
                            .shrinks(touch, by = 3.dp)
                            .then(
                                if (on) {
                                    Modifier.raised(colors.inkTone, radius = 11.dp, touch = touch)
                                } else {
                                    Modifier.drawBehind {
                                        val alpha = if (focused) 1f else touch.shade
                                        drawRoundRect(colors.line, cornerRadius = CornerRadius(11.dp.toPx()), alpha = alpha)
                                    }.padding(bottom = 4.dp)
                                },
                            )
                            .graphicsLayer { translationY = touch.depth * 4.dp.toPx() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (on) tab.selectedIcon else tab.icon,
                            color = if (on) colors.onInk else colors.muted,
                        )
                    }
                    Text(
                        stringResource(tab.label),
                        Modifier.padding(top = 3.dp),
                        size = 13.5.sp,
                        weight = if (on) FontWeight.ExtraBold else FontWeight.Bold,
                        color = if (on) colors.ink else colors.muted,
                        align = TextAlign.Center,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
