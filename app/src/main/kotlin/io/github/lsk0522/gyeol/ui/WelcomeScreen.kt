package io.github.lsk0522.gyeol.ui

import android.os.Build
import android.view.Window
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import io.github.lsk0522.gyeol.R
import io.github.lsk0522.gyeol.core.LibraryAccess
import io.github.lsk0522.gyeol.core.Scene
import io.github.lsk0522.gyeol.core.SceneColors
import io.github.lsk0522.gyeol.core.auto.Style
import io.github.lsk0522.gyeol.library.LibraryStore
import kotlin.math.pow
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** One sunset goes through all of them: what the name means, a dull photo, what the app does for it, and the start. */
private enum class IntroPage {
    NAME, PHOTO, CHOOSE, ADJUST, ALLOW, START;

    /** Shows the sunset above its words. On the way from one to the next, only the words move. */
    val hasPhoto get() = this == PHOTO || this == CHOOSE || this == ADJUST

    /** One picture fills the screen, the same in light and dark mode. */
    val isFull get() = this == NAME || this == START
}

/** Behind the silk, and next to a picture that does not reach across the screen. */
private val Night = Color(0xFF0B0C0F)
private val OnNight = Color.White
private val NightTone = Tone(Color.White, Color(0xFF0B0B0D))

/**
 * Seen once, and again when asked for: a short story about what the app does, which ends in the questions that Android asks.
 *
 * @param isFirst false for someone who already uses the app, whom "Skip" takes back to where they were
 */
@Composable
fun WelcomeScreen(library: LibraryStore, sceneColors: SceneColors, isFirst: Boolean, onDone: () -> Unit) {
    val pages = IntroPage.entries
    val pager = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    val pictures = rememberIntroPictures()
    val go = { page: IntroPage -> scope.launch { pager.animateScrollToPage(page.ordinal) }.let {} }
    // Where the swipe or the button is heading, so the button already says what it will do there.
    val page = pages[pager.targetPage]
    BackHandler(enabled = page != IntroPage.NAME || !isFirst) {
        if (page == IntroPage.NAME) onDone() else go(pages[page.ordinal - 1])
    }
    LightSystemBars(status = page != IntroPage.ALLOW, navigation = page.isFull)

    val access by library.allowed.collectAsState()
    val context = LocalContext.current
    // Counts the answers, because nothing else tells that notifications were allowed.
    var answers by remember { mutableIntStateOf(0) }
    val notifications = remember(answers, access) { context.notificationsToAskFor() }
    val request = rememberLibraryRequest(library, listOfNotNull(notifications)) {
        answers++
        go(IntroPage.START)
    }
    val isAsking = page == IntroPage.ALLOW && (access != LibraryAccess.ALL || notifications != null)

    BoxWithConstraints(Modifier.fillMaxSize().background(LocalColors.current.background)) {
        val isWide = maxWidth > maxHeight * 0.8f
        val photoHeight = maxHeight * if (hasLargeText() || maxHeight < 700.dp) 0.36f else 0.5f
        var barHeight by remember { mutableIntStateOf(0) }
        val space = with(LocalDensity.current) { barHeight.toDp() }
        HorizontalPager(pager, Modifier.fillMaxSize()) { index ->
            when (val shown = pages[index]) {
                IntroPage.NAME -> NamePage(pictures, isWide, space, isShown = pager.settledPage == index)
                IntroPage.ALLOW -> AllowPage(access, notifications == null, isWide, space)
                IntroPage.START -> StartPage(pictures, access, isWide, space)
                else -> PhotoPage(shown, pager, pictures, sceneColors, isWide, photoHeight, space)
            }
        }
        AnimatedVisibility(
            page < IntroPage.ALLOW,
            Modifier.align(Alignment.TopEnd).windowInsetsPadding(
                WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
            ),
            enter = fadeIn(), exit = fadeOut(),
        ) {
            BareKey({ if (isFirst) go(IntroPage.ALLOW) else onDone() }, Modifier.padding(horizontal = SideSpace)) {
                // In a wide window it is next to the picture instead of on it.
                val color = if (isWide && !page.isFull) LocalColors.current.tint else OnNight
                Text(stringResource(R.string.intro_skip), color = color, maxLines = 1)
            }
        }
        Column(
            Modifier
                .align(if (isWide) Alignment.BottomEnd else Alignment.BottomCenter)
                .fillMaxWidth(if (isWide) 0.5f else 1f)
                .onSizeChanged { barHeight = it.height }
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                .padding(start = SideSpace, end = SideSpace, top = 12.dp, bottom = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Dots(page)
            MainKey(
                stringResource(
                    when {
                        page == IntroPage.START -> R.string.intro_start
                        isAsking -> R.string.intro_ask
                        else -> R.string.intro_next
                    },
                ),
                onClick = {
                    when {
                        // Two quick touches on the page before must not answer something that nobody has read yet.
                        pager.isScrollInProgress && page >= IntroPage.ALLOW -> Unit
                        page == IntroPage.START -> onDone()
                        isAsking -> request.ask()
                        else -> go(pages[page.ordinal + 1])
                    }
                },
                Modifier.padding(top = 14.dp).widthIn(max = 480.dp),
                tone = if (page.isFull) NightTone else LocalColors.current.tintTone,
            )
            AnimatedVisibility(isAsking) {
                TextKey(
                    stringResource(R.string.welcome_later), { go(IntroPage.START) },
                    Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

/** Which page this is, for the eye and for screen readers. */
@Composable
private fun Dots(page: IntroPage) {
    val colors = LocalColors.current
    val on by animateColorAsState(if (page.isFull) OnNight else colors.tint)
    val off by animateColorAsState(if (page.isFull) OnNight.copy(alpha = 0.4f) else colors.faint)
    val count = IntroPage.entries.size
    val place = stringResource(R.string.intro_place, page.ordinal + 1, count)
    Row(
        Modifier.clearAndSetSemantics { contentDescription = place },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        repeat(count) { index -> Spacer(Modifier.size(7.dp).drawBehind { drawCircle(if (index == page.ordinal) on else off) }) }
    }
}

/** White icons on the pictures. What the app's mode asks for comes back at the end. */
@Composable
private fun LightSystemBars(status: Boolean, navigation: Boolean) {
    val window = LocalActivity.current?.window ?: return
    val isDark by rememberUpdatedState(LocalColors.current.isDark)
    LaunchedEffect(status, navigation, isDark) {
        window.useDarkIcons(status = !status && !isDark, navigation = !navigation && !isDark)
    }
    DisposableEffect(window) { onDispose { window.useDarkIcons(!isDark, !isDark) } }
}

private fun Window.useDarkIcons(status: Boolean, navigation: Boolean) =
    WindowCompat.getInsetsController(this, decorView).run {
        isAppearanceLightStatusBars = status
        isAppearanceLightNavigationBars = navigation
    }

/** How long the word can be read before it turns into the letter, and how long that takes. */
private const val READING_MILLIS = 1700L
private const val TURNING_MILLIS = 1700

/** Light passes over the silk, and Gyeol turns out to be a Korean word. */
@Composable
private fun NamePage(pictures: IntroPictures?, isWide: Boolean, space: Dp, isShown: Boolean) {
    var isAnswered by rememberSaveable { mutableStateOf(false) }
    val light = remember { Animatable(if (isAnswered) 1f else 0f) }
    LaunchedEffect(pictures != null, isShown) {
        if (pictures == null || !isShown || light.value == 1f) return@LaunchedEffect
        delay(READING_MILLIS)
        isAnswered = true
        light.animateTo(1f, tween(TURNING_MILLIS, easing = FastOutSlowInEasing))
    }
    val description = stringResource(R.string.intro_name_picture)
    FullPage(
        isWide, space, Arrangement.Bottom,
        picture = { modifier ->
            Box(modifier.semantics { contentDescription = description }) {
                if (pictures != null) {
                    // The word is a little above the middle of the cloth, and stays in view whatever is cut off.
                    val place = BiasAlignment(0f, -0.2f)
                    Image(BitmapPainter(pictures.name), null, Modifier.fillMaxSize(), place, ContentScale.Crop)
                    Image(
                        BitmapPainter(pictures.meaning), null, Modifier.fillMaxSize().behindLight { light.value },
                        place, ContentScale.Crop,
                    )
                }
            }
        },
    ) {
        Crossfade(isAnswered, animationSpec = tween(TURNING_MILLIS / 2)) { answered ->
            Column(
                Modifier.fillMaxWidth().semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    stringResource(if (answered) R.string.intro_name_answer else R.string.intro_name_question),
                    Modifier.semantics { heading() },
                    size = 27.sp, weight = FontWeight.Bold, color = OnNight, align = TextAlign.Center,
                )
                // Takes its room before it is there, so the question does not jump.
                Text(
                    stringResource(R.string.intro_name_detail),
                    if (answered) Modifier.padding(top = 8.dp)
                    else Modifier.padding(top = 8.dp).graphicsLayer { alpha = 0f }.clearAndSetSemantics {},
                    color = OnNight.copy(alpha = 0.85f), align = TextAlign.Center,
                )
            }
        }
    }
}

/** Shows only what a slanted beam has passed, on its way from the left at 0 to the right at 1, and the beam itself. */
private fun Modifier.behindLight(passed: () -> Float) =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
        val part = passed()
        if (part == 0f) return@drawWithContent
        drawContent()
        if (part == 1f) return@drawWithContent
        val beam = size.width * 0.35f
        val slant = Offset(beam, beam * 0.35f)
        val front = Offset((size.width + size.height * 0.35f + 2 * beam) * part - beam, 0f)
        drawRect(
            Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.22f), Color.Transparent), front - slant, front + slant),
            blendMode = BlendMode.Plus,
        )
        drawRect(Brush.linearGradient(listOf(Color.Black, Color.Transparent), front, front + slant), blendMode = BlendMode.DstIn)
    }

/** The brightest sunset fills the screen, and the app is ready. */
@Composable
private fun StartPage(pictures: IntroPictures?, access: LibraryAccess, isWide: Boolean, space: Dp) {
    val description = stringResource(R.string.intro_sunset)
    FullPage(
        isWide, space, Arrangement.Top,
        picture = { modifier ->
            Box(modifier.semantics { contentDescription = description }) {
                if (pictures != null) {
                    Image(
                        BitmapPainter(pictures.sunset), null, Modifier.fillMaxSize(), Alignment.BottomCenter, ContentScale.Crop,
                    )
                }
            }
        },
    ) {
        Text(
            stringResource(R.string.intro_ready), Modifier.fillMaxWidth().semantics { heading() },
            size = 31.sp, weight = FontWeight.Bold, color = OnNight, align = TextAlign.Center,
        )
        Text(
            stringResource(
                when (access) {
                    LibraryAccess.ALL -> R.string.intro_ready_all
                    LibraryAccess.SELECTED -> R.string.intro_ready_some
                    LibraryAccess.NONE -> R.string.intro_ready_none
                },
            ),
            Modifier.fillMaxWidth().padding(top = 10.dp),
            color = OnNight.copy(alpha = 0.9f), align = TextAlign.Center,
        )
    }
}

/** Words on a picture that fills the screen, or next to it in a wide window. */
@Composable
private fun FullPage(
    isWide: Boolean, space: Dp, words: Arrangement.Vertical,
    picture: @Composable (Modifier) -> Unit, content: @Composable ColumnScope.() -> Unit,
) {
    Box(Modifier.fillMaxSize().background(Night)) {
        picture(Modifier.align(Alignment.CenterStart).fillMaxHeight().fillMaxWidth(if (isWide) 0.5f else 1f))
        if (!isWide) {
            // Keeps the words and the button readable.
            Spacer(
                Modifier.fillMaxSize().drawBehind {
                    drawRect(Brush.verticalGradient(0f to Color(0x59091438), 0.4f to Color.Transparent))
                    drawRect(Brush.verticalGradient(0.62f to Color.Transparent, 1f to Color(0xB3000000)))
                },
            )
        }
        Column(
            Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .fillMaxWidth(if (isWide) 0.5f else 1f)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .padding(top = if (isWide) 52.dp else 72.dp, bottom = space + 12.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 28.dp),
            verticalArrangement = if (isWide) Arrangement.Center else words,
            content = content,
        )
    }
}

/** What the sliders start at, where the photo looks right. At 0 it is as dull as it was taken. */
private const val START_EXPOSURE = 46
private const val START_SATURATION = 38

/** The sunset on top, what to know about it below, and something to try. */
@Composable
private fun PhotoPage(
    page: IntroPage, pager: PagerState, pictures: IntroPictures?, sceneColors: SceneColors,
    isWide: Boolean, photoHeight: Dp, space: Dp,
) {
    var style by rememberSaveable { mutableStateOf(Style.VIVID) }
    var exposure by rememberSaveable { mutableIntStateOf(START_EXPOSURE) }
    var saturation by rememberSaveable { mutableIntStateOf(START_SATURATION) }
    val colors = LocalColors.current
    val photo = @Composable { modifier: Modifier ->
        Box(modifier.staysInPlace(page, pager).background(Night)) {
            if (pictures != null) {
                when (page) {
                    IntroPage.CHOOSE -> Crossfade(style, animationSpec = tween(260)) { Sunset(pictures.painter(it)) }
                    IntroPage.ADJUST -> Sunset(pictures.painter(Style.NATURAL), developed(exposure, saturation))
                    else -> Sunset(BitmapPainter(pictures.dull))
                }
            }
            // Behind the clock and "Skip".
            Spacer(
                Modifier.fillMaxWidth().height(110.dp)
                    .drawBehind { drawRect(Brush.verticalGradient(listOf(Color(0x80000000), Color.Transparent))) },
            )
            if (page == IntroPage.CHOOSE) {
                Row(
                    Modifier.align(Alignment.BottomStart).fillMaxWidth()
                        .drawBehind { drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color(0x99000000)))) }
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Start))
                        .padding(start = SideSpace, end = SideSpace, top = 28.dp, bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SceneDot(sceneColors.accent(Scene.LANDSCAPE, true).fill.toColor())
                    // Written the way the app writes what it sees in a photo.
                    Text(
                        listOf(stringResource(R.string.scene_landscape), stringResource(R.string.dark)).joinToString(),
                        size = 15.5.sp, weight = FontWeight.SemiBold, color = OnNight,
                    )
                }
            }
        }
    }
    val words = @Composable { modifier: Modifier ->
        Column(modifier.padding(bottom = space).verticalScroll(rememberScrollState()).padding(top = 20.dp, bottom = 8.dp)) {
            val (title, detail) = when (page) {
                IntroPage.CHOOSE -> R.string.intro_choose to R.string.intro_choose_detail
                IntroPage.ADJUST -> R.string.intro_adjust to R.string.intro_adjust_detail
                else -> R.string.intro_photo to R.string.intro_photo_detail
            }
            Text(
                stringResource(title), Modifier.padding(horizontal = 24.dp).semantics { heading() },
                size = 27.sp, weight = FontWeight.Bold,
            )
            Text(
                stringResource(detail), Modifier.padding(start = 24.dp, end = 24.dp, top = 7.dp, bottom = 14.dp),
                size = 16.5.sp, color = colors.muted,
            )
            if (page == IntroPage.CHOOSE) {
                Row(
                    Modifier.fillMaxWidth().selectableGroup().padding(horizontal = SideSpace),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Style.entries.forEach {
                        Sample(pictures?.samples?.get(it), it, it == style, enabled = true, Modifier.weight(1f)) { style = it }
                    }
                }
            }
            if (page == IntroPage.ADJUST) {
                Column(Modifier.padding(horizontal = SideSpace)) {
                    ValueSlider(
                        stringResource(R.string.adjust_exposure), exposure, -100..100, 0, signed(exposure), { exposure = it }, {},
                    )
                    ValueSlider(
                        stringResource(R.string.adjust_saturation), saturation, -100..100, 0, signed(saturation),
                        { saturation = it }, {},
                    )
                }
            }
        }
    }
    if (isWide) {
        Row(Modifier.fillMaxSize()) {
            photo(Modifier.fillMaxHeight().weight(1f))
            words(
                Modifier.weight(1f).fillMaxHeight()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.End))
                    .padding(top = 44.dp),
            )
        }
    } else {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            photo(Modifier.fillMaxWidth().height(photoHeight))
            words(Modifier.widthIn(max = 600.dp).fillMaxSize())
        }
    }
}

private fun signed(value: Int) = if (value > 0) "+$value" else "$value"

@Composable
private fun Sunset(painter: Painter, filter: ColorFilter? = null) = Image(
    painter, stringResource(R.string.intro_sunset), Modifier.fillMaxSize(),
    BiasAlignment(0f, 0.24f), ContentScale.Crop, colorFilter = filter,
)

/** A light version of what the real sliders do, which needs no graphics engine for one drawn picture. */
private fun developed(exposure: Int, saturation: Int): ColorFilter {
    val light = 2f.pow((exposure - START_EXPOSURE) / 60f)
    val matrix = ColorMatrix().apply { setToSaturation((1 + (saturation - START_SATURATION) / 70f).coerceAtLeast(0f)) }
    repeat(3) { row -> repeat(3) { column -> matrix[row, column] *= light } }
    return ColorFilter.colorMatrix(matrix)
}

/** Between two pages with the photo, it does not move with the words: the next one appears on top of it. */
private fun Modifier.staysInPlace(page: IntroPage, pager: PagerState) = graphicsLayer {
    // Below 0 while this page is still to come, above it once it is on its way out.
    val passed = pager.currentPage - page.ordinal + pager.currentPageOffsetFraction
    val other = IntroPage.entries.getOrNull(page.ordinal + if (passed < 0) -1 else 1)
    if (other?.hasPhoto != true || passed <= -1 || passed >= 1) return@graphicsLayer
    translationX = passed * pager.layoutInfo.pageSize
    if (passed < 0) alpha = 1 + passed
}

/** What Android will ask, why, and what the app never does. */
@Composable
private fun AllowPage(access: LibraryAccess, hasNotifications: Boolean, isWide: Boolean, space: Dp) {
    val colors = LocalColors.current
    // Android asks about notifications since version 13.
    val asksForNotifications = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    Box(
        Modifier.fillMaxSize().background(colors.page)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .padding(bottom = if (isWide) 0.dp else space),
        contentAlignment = if (isWide) Alignment.TopStart else Alignment.TopCenter,
    ) {
        Column(
            // In a wide window the buttons are in the other half.
            Modifier.fillMaxWidth(if (isWide) 0.5f else 1f).widthIn(max = 600.dp).fillMaxHeight().verticalScroll(rememberScrollState())
                .padding(start = SideSpace, end = SideSpace, top = if (isWide) 20.dp else 48.dp, bottom = 12.dp),
        ) {
            Text(
                stringResource(R.string.intro_allow), Modifier.padding(horizontal = 8.dp).semantics { heading() },
                size = 27.sp, weight = FontWeight.Bold,
            )
            Text(
                stringResource(if (asksForNotifications) R.string.intro_allow_two else R.string.intro_allow_one),
                Modifier.padding(start = 8.dp, end = 8.dp, top = 7.dp), size = 16.5.sp, color = colors.muted,
            )
            GroupTitle(stringResource(R.string.intro_permissions))
            Group {
                Reason(
                    R.drawable.ic_images, stringResource(R.string.intro_permission_library),
                    stringResource(R.string.intro_permission_library_detail),
                    when (access) {
                        LibraryAccess.ALL -> R.string.intro_allowed
                        LibraryAccess.SELECTED -> R.string.intro_allowed_some
                        LibraryAccess.NONE -> R.string.intro_optional
                    }.let { stringResource(it) },
                )
                if (asksForNotifications) {
                    Divider()
                    Reason(
                        R.drawable.ic_bell, stringResource(R.string.intro_permission_notifications),
                        stringResource(R.string.intro_permission_notifications_detail),
                        stringResource(if (hasNotifications) R.string.intro_allowed else R.string.intro_optional),
                    )
                }
            }
            GroupTitle(stringResource(R.string.intro_promises))
            Group {
                Reason(
                    R.drawable.ic_device_mobile, stringResource(R.string.welcome_private),
                    stringResource(R.string.welcome_private_detail),
                )
                Divider()
                Reason(
                    R.drawable.ic_copy, stringResource(R.string.welcome_original),
                    stringResource(R.string.welcome_original_detail),
                )
            }
        }
    }
}

@Composable
private fun Reason(@DrawableRes icon: Int, title: String, detail: String, note: String? = null) {
    val colors = LocalColors.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = 70.dp).semantics(mergeDescendants = true) {}
            .padding(horizontal = RowSpace, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(RowIconGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, size = RowIconSize, color = colors.tint)
        Column(Modifier.weight(1f)) {
            Text(title, weight = FontWeight.SemiBold)
            Text(detail, size = 14.5.sp, color = colors.muted)
        }
        if (note != null) Text(note, size = 14.sp, color = colors.muted)
    }
}
