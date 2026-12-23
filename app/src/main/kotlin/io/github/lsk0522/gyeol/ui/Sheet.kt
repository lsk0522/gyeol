package io.github.lsk0522.gyeol.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lsk0522.gyeol.R

/**
 * Slides up from below over a darkened screen. Touching the dark part or going back closes it.
 *
 * @param content a [SheetPage]
 */
@Composable
internal fun Sheet(
    isOpen: Boolean,
    onClose: () -> Unit,
    background: Color = LocalColors.current.sheet,
    content: @Composable () -> Unit,
) {
    BackHandler(isOpen, onClose)
    // One that is open from the start slides in as well.
    val motion = remember { MutableTransitionState(false) }.apply { targetState = isOpen }
    AnimatedVisibility(motion, enter = fadeIn(tween(180)), exit = fadeOut(tween(180))) {
        val close = stringResource(R.string.sheet_close)
        Spacer(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.42f)).clickable(
                remember { MutableInteractionSource() }, null,
                onClick = onClose,
            ).semantics { contentDescription = close },
        )
    }
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(
            motion, enter = slideInVertically(tween(260)) { it }, exit = slideOutVertically(tween(200)) { it },
        ) {
            Box(
                Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxWidth()
                    .heightIn(max = this@BoxWithConstraints.maxHeight * 0.86f)
                    .clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp))
                    .background(background)
                    // Keeps touches from reaching what is behind.
                    .pointerInput(Unit) {}
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                    .padding(horizontal = SideSpace),
            ) { content() }
        }
    }
}

/** What a [Sheet] shows: a [bar] that stays, above what can be scrolled. */
@Composable
internal fun SheetPage(
    title: String, bar: @Composable (title: String) -> Unit = { SheetBar(it) }, content: @Composable ColumnScope.() -> Unit,
) = Column(Modifier.semantics { paneTitle = title }) {
    bar(title)
    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 12.dp), content = content)
}

/** The usual bar of a [SheetPage]: what else can be done, the title or [middle], and the way out. */
@Composable
internal fun SheetBar(
    title: String,
    start: @Composable () -> Unit = {},
    end: @Composable () -> Unit = {},
    middle: @Composable () -> Unit = {
        Text(title, Modifier.semantics { heading() }, weight = FontWeight.SemiBold, maxLines = 1)
    },
) = BarTextScale {
    Row(Modifier.fillMaxWidth().height(54.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f), Alignment.CenterStart) { start() }
        middle()
        Box(Modifier.weight(1f), Alignment.CenterEnd) { end() }
    }
}

/** What was there last, for the moment in which something that has ended is still sliding away. */
@Composable
internal fun <T : Any> rememberLast(value: T?): T? {
    val last = remember { arrayOfNulls<Any>(1) }
    if (value != null) last[0] = value
    @Suppress("UNCHECKED_CAST")
    return last[0] as T?
}

/** Asks before something is lost for good. */
@Composable
internal fun AskPage(text: String, note: String, answer: String, onAnswer: () -> Unit, onClose: () -> Unit) = SheetPage(text, {}) {
    Text(text, Modifier.padding(top = 22.dp), weight = FontWeight.SemiBold)
    Text(note, Modifier.padding(top = 5.dp, bottom = 18.dp), size = 15.sp, color = LocalColors.current.muted)
    MainKey(answer, onAnswer)
    Box(Modifier.fillMaxWidth().padding(top = 4.dp), Alignment.Center) {
        TextKey(stringResource(R.string.edit_cancel), onClose)
    }
}

/** One line to type a name into. [hint] is what it will be called when left empty. */
@Composable
internal fun NameField(state: TextFieldState, hint: String, modifier: Modifier = Modifier) {
    val colors = LocalColors.current
    val name = stringResource(R.string.edit_name)
    BasicTextField(
        state,
        modifier.fillMaxWidth().semantics { contentDescription = name },
        inputTransformation = InputTransformation.maxLength(MOST_LETTERS),
        textStyle = TextStyle(colors.ink, 17.sp, fontFamily = Pretendard),
        lineLimits = TextFieldLineLimits.SingleLine,
        cursorBrush = SolidColor(colors.tint),
        decorator = { field ->
            Box(
                Modifier
                    .background(colors.cell, RoundedCornerShape(10.dp))
                    .heightIn(min = 50.dp)
                    .padding(horizontal = RowSpace),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (state.text.isEmpty()) Text(hint, color = colors.muted, maxLines = 1)
                field()
            }
        },
    )
}

private const val MOST_LETTERS = 24
