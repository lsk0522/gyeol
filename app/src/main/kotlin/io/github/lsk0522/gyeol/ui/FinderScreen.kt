package io.github.lsk0522.gyeol.ui

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.edit.Adjustment
import io.github.lsk0522.gyeol.core.edit.OnlyForPhotos
import io.github.lsk0522.gyeol.core.edit.ToolList
import io.github.lsk0522.gyeol.core.edit.Wish
import io.github.lsk0522.gyeol.core.edit.exampleWith
import io.github.lsk0522.gyeol.core.edit.examplesOf
import io.github.lsk0522.gyeol.edit.EditorSession
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Finds a tool by its name or by what is wrong with the photo, and does the usual thing about it right away.
 *
 * @param groups the tools that there are
 */
@Composable
internal fun FinderScreen(
    session: EditorSession, state: EditorState, tools: ToolList, onBack: () -> Unit,
    onTools: ((ToolList) -> ToolList) -> Unit, groups: List<ToolGroup> = ToolGroup.OfPhotos,
) {
    BackHandler(onBack = onBack)
    val search = rememberTextFieldState()
    val query = search.text.trim().toString()
    val open = { found: Found ->
        when (found) {
            is Found.Value -> state.open(found.adjustment)
            is Found.Place -> state.open(found.group, found.panel)
        }
        onBack()
    }
    Screen(stringResource(R.string.find_tool), onBack, R.string.edit_short) {
        SearchField(search, stringResource(R.string.find_hint))
        if (query.isEmpty()) {
            val used = session.edits.changed.filter { it in ToolList.Choices }.take(MOST_USED)
            if (used.isNotEmpty()) {
                GroupTitle(stringResource(R.string.find_used))
                Words(used.map { it to it.fullName() }) { open(Found.Value(it)) }
            }
            GroupTitle(stringResource(R.string.find_examples))
            Words(Examples.map { stringResource(it) }.map { it to it }) { search.setTextAndPlaceCursorAtEnd(it) }
            GroupNote(stringResource(R.string.find_note))
        } else {
            val wish = Wish.find(query)
            if (wish != null) {
                MainKey(
                    stringResource(R.string.find_apply, describe(wish)),
                    {
                        session.apply(wish.applyTo(session.edits))
                        open(Found.Value(wish.tools.first()))
                    },
                    Modifier.padding(top = 18.dp),
                )
            }
            val found = find(query, wish, groups, session.isVideo)
            if (found.isNotEmpty()) {
                GroupTitle(stringResource(R.string.find_results))
                Group {
                    found.forEachIndexed { index, one ->
                        if (index > 0) Divider()
                        FoundRow(one, tools, { open(one) }) { tool -> onTools { it.toggled(tool) } }
                    }
                }
            } else if (wish == null) {
                Text(
                    stringResource(R.string.find_nothing), Modifier.fillMaxWidth().padding(top = 40.dp),
                    color = LocalColors.current.muted, align = TextAlign.Center,
                )
            }
        }
        // The last rows can be scrolled above the keyboard.
        Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.safeDrawing))
    }
}

private const val MOST_USED = 8
private const val MOST_FOUND = 20

private val Examples = listOf(
    R.string.find_brighter, R.string.find_warmer, R.string.find_hazy, R.string.find_blurry, R.string.find_backlit,
    R.string.find_tilted,
)

internal sealed interface Found {
    val group: ToolGroup
    val panel: Panel

    data class Value(val adjustment: Adjustment) : Found {
        override val panel = Panel.entries.first { adjustment in it.adjustments }
        override val group = panel.group
    }

    data class Place(override val group: ToolGroup, override val panel: Panel) : Found
}

/** Words for whole panels, in every language of the app at once, as in [Wish]. */
private val Panel.words: List<String>
    get() = when (this) {
        Panel.FILTERS -> listOf("분위기", "느낌", "look", "mood", "style")
        Panel.CURVE -> listOf("커브", "rgb")
        Panel.CROP -> listOf("기울", "비뚤", "수평", "구도", "크롭", "반전", "tilted", "crooked", "straighten", "rotate", "flip")
        Panel.WARP -> listOf("건물", "비스듬", "기울", "building", "keystone", "upright")
        Panel.PICK -> listOf("한가지색", "특정색", "onecolor")
        Panel.LENS -> listOf("보라색테두리", "테두리", "fringe")
        Panel.BLUR -> listOf(
            "배경흐리게", "배경을흐리", "아웃포커", "보케", "인물모드", "심도", "bokeh", "blurbackground", "blurthebackground", "portraitmode",
            "depthoffield",
        )
        Panel.MASK_AREA -> listOf(
            "만밝게", "만어둡게", "얼굴만", "하늘만", "배경만", "피사체", "인물만", "부분보정", "일부만", "브러시", "그라데이션",
            "onlytheface", "onlythesky", "onlythe", "brush", "gradient", "selective", "facebrighter", "brightentheface",
        )
        Panel.ERASE_OBJECT -> listOf(
            "지우기", "지우고", "없애", "사람지우", "사람을지우", "지나가는사람", "remove", "eraseaperson", "eraseperson", "removepeople",
        )
        Panel.HEAL -> listOf("지저분", "얼룩", "먼지", "자국", "점지우", "점없애", "spot", "dust", "stain", "dirt", "messy")
        Panel.CLONE -> listOf("도장", "stamp", "copyaplace")
        Panel.BLEMISH -> listOf("여드름", "뾰루지", "피부", "acne", "pimple", "skin")
        Panel.RED_EYE -> listOf("빨간눈", "눈이빨", "눈동자", "redeyes", "redpupil")
        Panel.TRIM -> listOf("컷", "길이", "cut", "length", "shorten")
        Panel.SPEED -> listOf("빠르게", "느리게", "슬로", "배속", "slow", "fast")
        Panel.ORDER -> listOf("합치", "이어", "붙이", "join", "merge", "add")
        Panel.SOUND -> listOf("음량", "음소거", "바람", "볼륨", "volume", "mute", "wind", "audio")
        else -> emptyList()
    }

/**
 * What fits to [query], what the [wish] is about first.
 *
 * @param nameOf what a panel is called where it is looked for
 */
@Composable
internal fun find(
    query: String, wish: Wish?, groups: List<ToolGroup>, isVideo: Boolean, nameOf: (Panel) -> Int = Panel::label,
): List<Found> {
    val squeezed = query.lowercase().filterNot { it.isWhitespace() }
    val places = groups.flatMap { group -> group.panelsFor(isVideo).map { Found.Place(group, it) } }
        .filter { (group, panel) ->
            // "Basic" is what two of them are called.
            nameOf(panel) != R.string.panel_basic && stringResource(nameOf(panel)).contains(query, ignoreCase = true) ||
                panel.words.any { it in squeezed || squeezed.length > 1 && it.startsWith(squeezed) } ||
                stringResource(group.label).equals(query, ignoreCase = true)
        }
    val values = ToolList.Choices.filter { !(isVideo && it in OnlyForPhotos) && it.fullName().contains(query, ignoreCase = true) }
    return (wish?.tools.orEmpty().map(Found::Value) + places + values.map(Found::Value)).distinct().take(MOST_FOUND)
}

/** What the wish changes, such as "Exposure +0.35". */
@Composable
private fun describe(wish: Wish): String = wish.steps.map { (adjustment, by) ->
    if (adjustment == Adjustment.MONO) adjustment.fullName()
    else stringResource(R.string.find_step, adjustment.fullName(), (if (by > 0 && adjustment.range.first >= 0) "+" else "") + adjustment.format(by))
}.joinToString(", ")

@Composable
private fun <T> Words(words: List<Pair<T, String>>, onClick: (T) -> Unit) = FlowRow(
    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
) {
    words.forEach { (value, word) ->
        Key({ onClick(value) }, Modifier.heightIn(min = 48.dp)) {
            Text(word, Modifier.padding(horizontal = 14.dp, vertical = 8.dp), size = 16.sp)
        }
    }
}

@Composable
private fun FoundRow(found: Found, tools: ToolList, onOpen: () -> Unit, onToggle: (Adjustment) -> Unit) {
    val colors = LocalColors.current
    val touch = rememberTouch()
    val group = stringResource(found.group.label)
    val name: String
    val place: String
    when (found) {
        is Found.Value -> {
            name = found.adjustment.fullName()
            place = stringResource(R.string.tools_place, group, stringResource(found.panel.label))
        }
        is Found.Place -> {
            name = stringResource(found.panel.label)
            place = group
        }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier
                .weight(1f)
                .touchable(touch, onClick = onOpen)
                .pressedRow(touch)
                .heightIn(min = 58.dp)
                .padding(start = RowSpace, top = 6.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(RowIconGap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(found.group.icon, size = RowIconSize, color = colors.tint)
            Column(Modifier.weight(1f)) {
                Text(name, maxLines = 2)
                Text(place, size = 14.sp, color = colors.muted, maxLines = 1)
            }
            if (found is Found.Place) LinkArrow()
        }
        if (found is Found.Value && found.adjustment in ToolList.Choices) {
            val on = found.adjustment in tools.all
            BareKey(
                { onToggle(found.adjustment) },
                Modifier.padding(end = 6.dp).semantics { toggleableState = if (on) ToggleableState.On else ToggleableState.Off },
                role = Role.Checkbox,
            ) {
                Icon(
                    if (on) R.drawable.ic_star_fill else R.drawable.ic_star, size = 24.dp,
                    color = if (on) colors.tint else colors.muted, description = stringResource(R.string.find_keep, name),
                )
            }
        } else {
            Spacer(Modifier.padding(end = RowSpace))
        }
    }
}

/** What a value does, for the one whose name was held. */
@Composable
internal fun ExplainPage(adjustment: Adjustment, session: EditorSession, onClose: () -> Unit) = SheetPage(
    adjustment.fullName(), { SheetBar(it, end = { TextKey(stringResource(R.string.edit_done), onClose) }) },
) {
    Text(stringResource(adjustment.help), Modifier.padding(bottom = 10.dp))
    ExamplePictures(adjustment, session)
    Text(
        stringResource(R.string.explain_reset, adjustment.format(adjustment.default)),
        Modifier.padding(bottom = 14.dp), size = 15.sp, color = LocalColors.current.muted,
    )
}

/** The user's own photo with a low, a usual and a high value. Left out where that makes no visible difference. */
@Composable
private fun ExamplePictures(adjustment: Adjustment, session: EditorSession) {
    if (adjustment.needsAi && !LocalAi.current.isOn) return
    val values = examplesOf(adjustment)
    val pictures by produceState<List<Bitmap>?>(null, adjustment, session.photo) {
        val made = values.mapNotNull { session.picture(session.edits.exampleWith(adjustment, it)) }
        value = made.takeIf { it.size == values.size && withContext(Dispatchers.Default) { it.first().looksUnlike(it.last()) } }.orEmpty()
    }
    if (pictures?.isEmpty() == true) return
    Column(Modifier.padding(bottom = 12.dp).semantics(mergeDescendants = true) {}) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            values.forEachIndexed { index, value ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Thumb(pictures?.get(index), Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(8.dp)))
                    Text(adjustment.format(value), Modifier.padding(top = 4.dp), size = 13.sp, color = LocalColors.current.muted)
                }
            }
        }
        Text(stringResource(R.string.explain_examples), Modifier.padding(top = 4.dp), size = 13.sp, color = LocalColors.current.muted)
    }
}

/** Whether someone would see a difference. Without a graphics chip, both are the photo itself. */
private fun Bitmap.looksUnlike(other: Bitmap): Boolean {
    if (width != other.width || height != other.height) return true
    val here = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }
    val there = IntArray(width * height).also { other.getPixels(it, 0, width, 0, 0, width, height) }
    val changed = here.indices.count { index ->
        listOf(16, 8, 0).any { abs((here[index] shr it and 255) - (there[index] shr it and 255)) > 6 }
    }
    return changed > here.size / 200
}
