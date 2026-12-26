package com.thangkieu.purrpet.ui

import android.animation.ValueAnimator
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.thangkieu.purrpet.core.AppState
import com.thangkieu.purrpet.data.Covers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import uk.purrspective.covers.CoverMessages
import uk.purrspective.covers.CoverState
import uk.purrspective.covers.CoverTap
import uk.purrspective.covers.CoversScreen
import uk.purrspective.covers.HomeCoverPicture
import uk.purrspective.covers.LoadedCover
import uk.purrspective.covers.MIN_PHOTO_SHADE
import uk.purrspective.covers.coverBlur
import uk.purrspective.covers.coverTouch
import uk.purrspective.covers.homeCoverHeight
import uk.purrspective.covers.rememberLoadedCover
import uk.purrspective.covers.shadeOf
import uk.purrspective.covers.R as CoversR

/** The colour your cover gives the app, or null for Purr Pet's own. Read once up front, so nothing opens in the wrong one. */
@Composable
fun coverSeed(): Int? {
    val context = LocalContext.current
    val seeds = remember { Covers.of(context).seed }
    val first = remember { runBlocking { seeds.first() } }
    return seeds.collectAsState(first).value
}

/** Your covers, with the one on show read from its file. [loaded] is null when you have none, and Purr Pet's own shows. */
class HomeCover(val state: CoverState, val loaded: LoadedCover?, val height: Dp, val aspect: Float)

@Composable
fun rememberHomeCover(): HomeCover {
    val covers = Covers.of(LocalContext.current)
    val screen = LocalConfiguration.current
    val height = homeCoverHeight(screen.screenHeightDp, hasCard = false).coerceAtLeast(slimBar() + 64.dp)
    val aspect = screen.screenWidthDp / height.value
    val state = remember { covers.state }.collectAsState(initial = null).value
    val loaded = rememberLoadedCover(state?.showing, covers.files, aspect)?.takeIf { it.still != null }
    LaunchedEffect(state, loaded) {
        when {
            state == null -> Unit
            state.showing == null || !state.style.matchColours -> covers.setSeed(null)
            loaded != null && loaded.cover.id == state.showing?.id -> covers.setSeed(loaded.seed)
        }
    }
    return HomeCover(state ?: CoverState(), loaded, height, aspect)
}

/** The app: your pets, or the screen with your covers. */
@Composable
fun PurrPetApp(state: AppState, now: Long, home: HomeCover, coversOpen: Boolean, onCovers: (Boolean) -> Unit) {
    val covers = Covers.of(LocalContext.current)
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(covers) { covers.messages.collect { snackbar.showSnackbar(it) } }
    // Your place on the page is kept while you're on the other screen.
    val places = rememberSaveableStateHolder()
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box {
            if (coversOpen) {
                BackHandler { onCovers(false) }
                CoversScreen(home.state, home.loaded, home.aspect, covers.files, covers.controller, onBack = { onCovers(false) })
            } else {
                places.SaveableStateProvider("home") { HomeScreen(state, now, home, onCovers = { onCovers(true) }) }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).safeDrawingPadding())
        }
    }
    CoverMessages(covers.controller, snackbar)
}

private val BAR = 62.dp

/** What's left of the cover once it's folded: the title's row and the status bar above it. */
@Composable
fun slimBar(): Dp = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + BAR

/**
 * The cover at the top of the app, with the app's name and the gear on it. It folds as you [scroll] down, at half the
 * page's speed, until only the slim bar is left. Tap for the next cover, or hold for the screen with all of them.
 */
@Composable
fun CoverHeader(home: HomeCover, scroll: ScrollState, onCovers: () -> Unit, onSettings: () -> Unit) {
    val controller = Covers.of(LocalContext.current).controller
    val style = home.state.style
    val loaded = home.loaded
    val slim = slimBar()
    val several = home.state.covers.size > 1
    val tapShowsNext = style.tap == CoverTap.NEXT && several
    // The next cover slides in after a tap. One that changes by itself fades.
    val tappedAt = remember { longArrayOf(Long.MIN_VALUE / 2) }
    val showNext = {
        tappedAt[0] = SystemClock.uptimeMillis()
        controller.showNext()
    }
    val room = with(LocalConfiguration.current) { (home.height - slim).value * densityDpi / 160f }.coerceAtLeast(1f)
    // Only read while laying out and drawing, so scrolling doesn't build the header anew.
    val folded = { (scroll.value / room).coerceIn(0f, 1f) }
    val isFolded by remember(room) { derivedStateOf { folded() > .95f } }
    val moves = remember { ValueAnimator.areAnimatorsEnabled() }
    val shade = shadeOf(MaterialTheme.colorScheme.primary)
    val behindTitle by animateFloatAsState(loaded?.shade ?: MIN_PHOTO_SHADE, tween(450), label = "shade")
    val page = MaterialTheme.colorScheme.background

    Box(
        Modifier
            .fillMaxWidth()
            .layout { measurable, constraints ->
                val height = home.height.roundToPx() - (folded() * (home.height - slim).toPx()).toInt()
                val placed = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
                layout(placed.width, height) { placed.place(0, 0) }
            }
            .clipToBounds()
            // The page scrolls from here too.
            .scrollable(scroll, Orientation.Vertical, reverseDirection = true)
            .testTag("cover"),
    ) {
        Box(
            Modifier
                .layout { measurable, constraints ->
                    // The picture keeps its size and moves up half as far as the page.
                    val full = home.height.roundToPx()
                    val placed = measurable.measure(Constraints.fixed(constraints.maxWidth, full))
                    layout(placed.width, constraints.maxHeight) { placed.place(0, (constraints.maxHeight - full) / 2) }
                }
                .coverTouch(
                    tapLabel = stringResource(if (tapShowsNext) CoversR.string.covers_next else CoversR.string.covers_title),
                    // Little of the picture is left once it's this far folded, so a tap is likely a slip.
                    onTap = if (style.tap == CoverTap.NOTHING && loaded != null) null else {
                        { if (folded() < .4f) if (tapShowsNext) showNext() else onCovers() }
                    },
                    holdLabel = stringResource(CoversR.string.covers_title),
                    onHold = onCovers,
                    nextLabel = stringResource(CoversR.string.covers_next),
                    onNext = if (several) showNext else null,
                ),
        ) {
            if (loaded != null) {
                HomeCoverPicture(
                    shown = loaded,
                    play = !isFolded,
                    animate = moves,
                    slide = { SystemClock.uptimeMillis() - tappedAt[0] < 3_000 },
                    modifier = Modifier.fillMaxSize().coverBlur(style.blur),
                )
            } else {
                PurrCover(Modifier.fillMaxSize())
            }
        }
        // It takes no touches, so they reach the picture.
        Box(
            Modifier.matchParentSize().drawBehind {
                if (loaded == null) {
                    // The drawn cover fades into the page, so the title reads once it's folded.
                    drawRect(page.copy(alpha = folded() * .92f))
                    return@drawBehind
                }
                if (style.dim > 0f) drawRect(shade.copy(alpha = style.dim))
                val end = (slim + 40.dp).toPx()
                val top = shade.copy(alpha = behindTitle)
                drawRect(Brush.verticalGradient(0f to top, .6f to top, 1f to shade.copy(alpha = 0f), endY = end))
                // Folded, all of the bar is as dark as the top.
                drawRect(shade.copy(alpha = behindTitle * folded() * .5f))
            },
        )
        val ink = if (loaded != null) Color.White else MaterialTheme.colorScheme.onBackground
        Row(Modifier.fillMaxWidth().statusBarsPadding().height(BAR).padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Purr Pet", style = MaterialTheme.typography.headlineSmall, color = ink, maxLines = 1, modifier = Modifier.semantics { heading() })
                Text("A little friend on your home screen", style = MaterialTheme.typography.bodySmall, color = ink, maxLines = 1)
            }
            IconButton(onClick = onSettings) { Icon(Icons.Filled.Settings, contentDescription = "Settings", tint = ink) }
        }
    }
}
