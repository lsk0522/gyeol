package io.github.lsk0522.gyeol.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.maxLengthTrim
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.Hsv
import io.github.lsk0522.gyeol.core.Rgb
import io.github.lsk0522.gyeol.core.Scene
import io.github.lsk0522.gyeol.core.SceneColors
import io.github.lsk0522.gyeol.core.toHsv
import kotlinx.coroutines.flow.filterNotNull

private const val SWATCHES_PER_ROW = 9
private val HandleSize = 26.dp

@Composable
fun SceneColorsScreen(
    sceneColors: SceneColors,
    onBack: () -> Unit,
    update: ((SceneColors) -> SceneColors) -> Unit,
) {
    val dark = LocalColors.current.isDark
    var scene by rememberSaveable { mutableStateOf(Scene.LANDSCAPE) }
    // The picker keeps its own hue and saturation, which grey and black would otherwise lose.
    var hsv by remember { mutableStateOf(sceneColors.picked(scene).toHsv()) }
    val code = rememberTextFieldState(sceneColors.picked(scene).toHex())

    fun show(color: Rgb, picked: Hsv = color.toHsv()) {
        hsv = picked
        code.setTextAndPlaceCursorAtEnd(color.toHex())
    }
    fun pick(color: Rgb, picked: Hsv = color.toHsv()) {
        show(color, picked)
        update { it.with(scene, color) }
    }

    // Only typing gets past the check: every other change already matches the picker.
    LaunchedEffect(Unit) {
        snapshotFlow { Rgb.parse(code.text.toString()) }.filterNotNull().collect { typed ->
            if (typed != hsv.toRgb()) {
                hsv = typed.toHsv()
                update { it.with(scene, typed) }
            }
        }
    }

    val name = stringResource(scene.label)
    Screen(
        stringResource(R.string.settings_scene),
        onBack,
        action = {
            TextKey(stringResource(R.string.scene_reset), {
                update { SceneColors() }
                show(scene.light)
            })
        },
    ) {
        ScenePicker(sceneColors, scene) {
            scene = it
            show(sceneColors.picked(it))
        }

        SectionTitle(stringResource(R.string.scene_color_for, name))
        Palette(selected = sceneColors.picked(scene), dark, onPick = { pick(it) })

        SectionTitle(stringResource(R.string.scene_custom))
        Card {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                ShadeField(hsv) { pick(it.toRgb(), it) }
                HueBar(hsv) { pick(it.toRgb(), it) }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CodeField(code)
                    Verdict(Rgb.parse(code.text.toString()), dark)
                }
            }
        }

        SectionTitle(stringResource(R.string.scene_preview))
        val tone = sceneColors.accent(scene, dark).toTone()
        Row(
            Modifier.fillMaxWidth().raised(tone).heightIn(min = 56.dp).padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(scene.icon, color = tone.content)
            Text(name, size = 18.sp, weight = FontWeight.Bold, color = tone.content)
        }
    }
}

@Composable
private fun ScenePicker(sceneColors: SceneColors, selected: Scene, onSelect: (Scene) -> Unit) {
    val colors = LocalColors.current
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Scene.entries.chunked(if (hasLargeText()) 2 else 3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                row.forEach { scene ->
                    val on = scene == selected
                    val tone = sceneColors.accent(scene, colors.isDark).toTone()
                    Key(
                        { onSelect(scene) },
                        Modifier
                            .weight(1f)
                            .border(3.dp, if (on) colors.ink else Color.Transparent, RoundedCornerShape(16.dp))
                            .padding(5.dp)
                            .heightIn(min = 48.dp)
                            .semantics { this.selected = on },
                        tone,
                        radius = 11.dp,
                        depth = 3.dp,
                        role = Role.RadioButton,
                    ) {
                        Row(
                            Modifier.padding(horizontal = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(scene.icon, size = 18.dp, color = tone.content)
                            Text(
                                stringResource(scene.label),
                                size = 14.5.sp, weight = FontWeight.Bold, color = tone.content, maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Palette(selected: Rgb, dark: Boolean, onPick: (Rgb) -> Unit) {
    val check = if (dark) DarkColors.onInk else Color.White
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SceneColors.Palette.chunked(SWATCHES_PER_ROW).forEach { row ->
            Row {
                row.forEach { color ->
                    val on = color == selected
                    val touch = rememberTouch()
                    Box(
                        Modifier
                            .weight(1f)
                            .touchable(touch, role = Role.RadioButton) { onPick(color) }
                            .semantics { this.selected = on; contentDescription = color.toHex() }
                            .shrinks(touch, by = 5.dp)
                            .padding(3.dp)
                            .height(40.dp)
                            .background(SceneColors.readable(color, dark).toColor(), RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (on) Icon(R.drawable.ic_check, size = 21.dp, color = check)
                    }
                }
            }
        }
    }
}

/** Left to right is saturation, bottom to top is brightness. */
@Composable
private fun ShadeField(hsv: Hsv, onChange: (Hsv) -> Unit) {
    val current by rememberUpdatedState(hsv)
    val label = stringResource(R.string.scene_shade)
    var held by remember { mutableStateOf(false) }
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .height(148.dp)
            .semantics { contentDescription = label }
            .pickPosition({ held = it }) { x, y -> onChange(current.copy(saturation = x, value = 1 - y)) }
            .background(Hsv(hsv.hue, 1f, 1f).toRgb().toColor(), RoundedCornerShape(9.dp))
            .background(Brush.horizontalGradient(listOf(Color.White, Color.White.copy(alpha = 0f))), RoundedCornerShape(9.dp))
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)), RoundedCornerShape(9.dp)),
    ) {
        Handle(maxWidth * hsv.saturation, maxHeight * (1 - hsv.value), hsv.toRgb(), held)
    }
}

@Composable
private fun HueBar(hsv: Hsv, onChange: (Hsv) -> Unit) {
    val current by rememberUpdatedState(hsv)
    val label = stringResource(R.string.scene_hue)
    val haptics = rememberHaptics()
    var held by remember { mutableStateOf(false) }
    val rainbow = remember { Brush.horizontalGradient((0..6).map { Hsv(it * 60f, 1f, 1f).toRgb().toColor() }) }
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .height(40.dp)
            .semantics {
                contentDescription = label
                progressBarRangeInfo = ProgressBarRangeInfo(hsv.hue, 0f..MAX_HUE)
                setProgress { onChange(current.copy(hue = it.coerceIn(0f, MAX_HUE))); true }
            }
            .pickPosition({ held = it }) { x, _ ->
                val hue = x * MAX_HUE
                if ((hue / HUE_MARK).toInt() != (current.hue / HUE_MARK).toInt()) haptics.tick()
                onChange(current.copy(hue = hue))
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.fillMaxWidth().height(18.dp).background(rainbow, RoundedCornerShape(6.dp)))
        Handle(maxWidth * (hsv.hue / 360f), maxHeight / 2, Hsv(hsv.hue, 1f, 1f).toRgb(), held)
    }
}

/** 360 is red again, the same as 0, so the bar stops just short of it. */
private const val MAX_HUE = 359.9f

/** Degrees between the marks that can be felt while sliding. */
private const val HUE_MARK = 15f

@Composable
private fun BoxScope.Handle(x: Dp, y: Dp, color: Rgb, held: Boolean) {
    val scale by animateFloatAsState(if (held) 1.35f else 1f, spring(dampingRatio = 0.55f, stiffness = 700f))
    val shape = RoundedCornerShape(9.dp)
    Box(
        Modifier
            .align(Alignment.TopStart)
            .offset(x - HandleSize / 2, y - HandleSize / 2)
            .size(HandleSize)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .background(color.toColor(), shape)
            .border(1.5.dp, LightColors.ink, shape)
            .padding(1.5.dp)
            .border(3.5.dp, Color.White, RoundedCornerShape(7.5.dp)),
    )
}

/** Reports where the finger is, as fractions of the width and height, from the first touch on. */
private fun Modifier.pickPosition(onHold: (Boolean) -> Unit, onPick: (x: Float, y: Float) -> Unit): Modifier =
    pointerInput(Unit) {
        awaitEachGesture {
            fun report(x: Float, y: Float) =
                onPick((x / size.width).coerceIn(0f, 1f), (y / size.height).coerceIn(0f, 1f))

            val down = awaitFirstDown()
            down.consume()
            onHold(true)
            report(down.position.x, down.position.y)
            drag(down.id) {
                it.consume()
                report(it.position.x, it.position.y)
            }
            onHold(false)
        }
    }

@Composable
private fun CodeField(state: TextFieldState) {
    val colors = LocalColors.current
    val label = stringResource(R.string.scene_code)
    BasicTextField(
        state,
        Modifier.width(104.dp).semantics { contentDescription = label },
        textStyle = TextStyle(colors.ink, 15.5.sp, FontWeight.Bold, fontFamily = Pretendard),
        inputTransformation = InputTransformation.maxLengthTrim(7),
        lineLimits = TextFieldLineLimits.SingleLine,
        cursorBrush = SolidColor(colors.ink),
        keyboardOptions = KeyboardOptions(KeyboardCapitalization.Characters, autoCorrectEnabled = false),
        decorator = { field ->
            Box(
                Modifier
                    .border(1.5.dp, colors.muted, RoundedCornerShape(9.dp))
                    .heightIn(min = 44.dp)
                    .padding(horizontal = 11.dp),
                contentAlignment = Alignment.CenterStart,
            ) { field() }
        },
    )
}

/** Tells whether the typed colour can be used as it is; null means it is not a colour. */
@Composable
private fun Verdict(color: Rgb?, dark: Boolean) {
    val message = when {
        color == null -> R.string.scene_code_wrong
        dark || SceneColors.readable(color, dark = false) == color -> R.string.scene_readable
        else -> R.string.scene_adjusted
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (message == R.string.scene_readable) Icon(R.drawable.ic_check_circle_fill, size = 18.dp)
        Text(stringResource(message), size = 14.5.sp)
    }
}
