package io.github.lsk0522.gyeol.ui

import android.graphics.Bitmap
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lsk0522.gyeol.core.edit.Edits
import io.github.lsk0522.gyeol.edit.EditorSession

/** Looks to choose from, each shown on the photo itself. */
@Composable
internal fun LookStrip(state: LazyListState = rememberLazyListState(), content: LazyListScope.() -> Unit) = LazyRow(
    Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 6.dp).selectableGroup(),
    state,
    PaddingValues(horizontal = SideSpace),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    content = content,
)

/** The photo of [session] with [edits] and a name under it. */
@Composable
internal fun Look(session: EditorSession, name: String, edits: Edits, on: Boolean, onClick: () -> Unit) {
    val picture by produceState<Bitmap?>(null, session.photo, edits) { value = session.picture(edits) }
    LookFrame(name, on, onClick) { Thumb(picture, Modifier.fillMaxSize()) }
}

/** Something to press that is not a look, at the end of a [LookStrip]. */
@Composable
internal fun LookKey(name: String, @DrawableRes icon: Int, onClick: () -> Unit) = LookFrame(name, null, onClick) {
    Box(Modifier.fillMaxSize().background(LocalColors.current.field), Alignment.Center) {
        Icon(icon, size = 30.dp, color = LocalColors.current.tint)
    }
}

/** @param on null for something that cannot be chosen */
@Composable
internal fun LookFrame(name: String, on: Boolean?, onClick: () -> Unit, picture: @Composable () -> Unit) {
    val colors = LocalColors.current
    val touch = rememberTouch()
    val shape = RoundedCornerShape(8.dp)
    val pressed = if (on == null) Modifier.touchable(touch, onClick = onClick)
    else Modifier.selectable(on, touch.interaction, null, role = Role.RadioButton, onClick = onClick)
    Column(pressed.shrinks(touch, by = 3.dp).width(86.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        val ring = if (on == true) {
            Modifier.border(2.dp, colors.tint, shape).padding(4.dp).clip(RoundedCornerShape(5.dp))
        } else {
            Modifier.clip(shape)
        }
        Box(Modifier.size(86.dp).then(ring).pressOver(touch)) { picture() }
        Text(
            name, Modifier.padding(top = 5.dp),
            size = 12.5.sp,
            weight = if (on == true) FontWeight.SemiBold else FontWeight.Normal,
            color = if (on == false) colors.muted else colors.tint,
            align = TextAlign.Center, maxLines = if (hasLargeText()) 2 else 1,
        )
    }
}

/** A small square picture, or an empty place for it. */
@Composable
internal fun Thumb(picture: Bitmap?, modifier: Modifier) {
    Box(modifier.background(LocalColors.current.field)) {
        picture?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}
