package moe.megurine.music.ui.player
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import moe.megurine.music.ui.utils.safeWindowPaddingValues

@Composable
internal fun TabletImmersivePlayerLayout(
    model: PlayerLayoutModel,
    actions: PlayerUiActions,
    modifier: Modifier = Modifier,
) {
    val state = model.state
    val track = model.track
    val settings = model.settings
    val radioMode = model.radioMode
    val trackChangeDirection = model.trackChangeDirection
    val layoutDirection = LocalLayoutDirection.current
    val safePadding = safeWindowPaddingValues()
    val safeStart = safePadding.calculateStartPadding(layoutDirection)
    val safeEnd = safePadding.calculateEndPadding(layoutDirection)
    val statusTop = safePadding.calculateTopPadding().coerceAtLeast(26.dp)
    val navBottom = safePadding.calculateBottomPadding().coerceAtLeast(16.dp)
    val density = LocalDensity.current
    val transportScale = 0.95f
    val titleAlpha by playerChromeAlpha(model.chromeVisible)
    var transportHeightPx by remember { mutableFloatStateOf(0f) }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val screenWidth = maxWidth
        val screenHeightPx = constraints.maxHeight.toFloat()
        val startPad = PlayerSideMargin + safeStart
        val endPad = PlayerSideMargin + safeEnd
        val columnGap = 32.dp
        val paneWidth = ((screenWidth - startPad - endPad - columnGap) / 2f).coerceAtLeast(0.dp)
        val controlWidth = paneWidth * 0.8f
        val contentWidth = (screenWidth - startPad - endPad).coerceAtLeast(0.dp)
        val radioShift = animateDpAsState(
            targetValue = if (radioMode) {
                ((contentWidth - controlWidth) / 2f).coerceAtLeast(0.dp)
            } else {
                0.dp
            },
            animationSpec = tween(RadioSwitchMs, easing = FastOutSlowInEasing),
            label = "radioShift",
        )
        val controlAxisX = with(density) { (startPad + controlWidth / 2f).toPx() }
        val coverMaxWidthPx = minOf(
            with(density) { (startPad + paneWidth).toPx() },
            (controlAxisX * 2f).coerceAtLeast(0f),
        )
        val titleGap = 14.dp
        val titleTopPx = screenHeightPx -
            with(density) { (navBottom + 8.dp).toPx() } -
            transportHeightPx
        val availableCoverPx = if (transportHeightPx > 0f) {
            titleTopPx - with(density) { (titleGap + ImmersiveCoverAnchorLift).toPx() }
        } else {
            screenHeightPx
        }
        val coverSidePx = minOf(coverMaxWidthPx, availableCoverPx, screenHeightPx)
            .coerceAtLeast(0f)
        val coverSide = with(density) { coverSidePx.toDp() }
        val coverLeft = with(density) {
            (controlAxisX - coverSidePx / 2f).coerceAtLeast(0f).toDp()
        }

        Box(
            modifier = Modifier
                .offset(x = coverLeft)
                .requiredSize(coverSide)
                .graphicsLayer {
                    compositingStrategy = CompositingStrategy.Offscreen
                    translationX = radioShift.value.toPx()
                }
                .drawWithContent {
                    drawContent()
                    drawRect(
                        brush = immersiveLeftFeatherBrush(
                            edge = ImmersiveTabletLeftFeather,
                            startX = 0f,
                            endX = size.width,
                        ),
                        blendMode = BlendMode.DstIn,
                    )
                    drawRect(
                        brush = immersiveRightFeatherBrush(
                            edge = ImmersiveTabletRightFeather,
                            startX = 0f,
                            endX = size.width,
                        ),
                        blendMode = BlendMode.DstIn,
                    )
                    drawRect(
                        brush = immersiveBottomFeatherBrush(
                            edge = ImmersiveTabletBottomFeather,
                            startY = 0f,
                            endY = size.height,
                        ),
                        blendMode = BlendMode.DstIn,
                    )
                },
        ) {
            PlayerCoverLayer(
                state = state,
                track = track,
                spec = CoverLayerSpec(
                    circular = false,
                    pageCorner = 0.dp,
                    coverFraction = 1f,
                    coverScale = 1f,
                    contentInset = 0.dp,
                    alignment = Alignment.Center,
                    flipEnabled = model.coverFlipEnabled,
                    flipDirection = model.coverFlipDirection,
                    shadow = false,
                ),
                modifier = Modifier.fillMaxSize(),
            )
        }

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    start = startPad,
                    end = endPad,
                    top = statusTop,
                    bottom = navBottom,
                ),
        ) {
            Spacer(Modifier.weight(1f))
            Spacer(Modifier.width(columnGap))
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            ) {
                val paneHeight = maxHeight
                androidx.compose.animation.AnimatedVisibility(
                    visible = !radioMode,
                    enter = fadeIn(tween(RadioSwitchMs, easing = FastOutSlowInEasing)) +
                        slideInHorizontally(
                            tween(RadioSwitchMs, easing = FastOutSlowInEasing),
                        ) { it / 12 },
                    exit = fadeOut(tween(RadioSwitchExitMs, easing = FastOutSlowInEasing)),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    PlayerLyricLayer(
                        state = state,
                        spec = LyricLayerSpec(
                            lines = model.lyrics,
                            currentIndex = model.lyricIndex,
                            loading = model.lyricsLoading,
                            showTranslation = settings.showLyricsTranslation,
                            centered = settings.lyricCentered,
                            lyricInset = 0.dp,
                            viewport = LyricViewportSpec(
                                frameHeight = paneHeight,
                                topInset = 0.dp,
                                bottomInset = 0.dp,
                                centerOffset = 0.dp,
                            ),
                        ),
                        onDismiss = null,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .graphicsLayer { translationX = radioShift.value.toPx() }
                .padding(start = startPad, bottom = navBottom + 8.dp)
                .width(controlWidth),
        ) {
            PlayerTransport(
                state = state,
                track = track,
                actions = actions,
                scale = transportScale,
                reveal = model.reveal.controls,
                chromeVisible = model.chromeVisible,
                topSpacer = 0.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .onSizeChanged { transportHeightPx = it.height.toFloat() },
                radioMode = model.radioMode,
                fetchingOnline = model.fetchingOnline,
                lyricsActionsPersistent = true,
                sheet = state.sheet,
                title = {
                    Column(
                        modifier = Modifier
                            .offset(y = ProgressShift)
                            .graphicsLayer { alpha = titleAlpha },
                    ) {
                        PlayerTitle(
                            track = track,
                            revealHeader = model.reveal.header,
                            centered = settings.titleCentered,
                            sheet = null,
                            direction = trackChangeDirection,
                            onLongPress = rememberTrackCopyAction(track, model.radioMode && model.chromeVisible),
                        )
                        Spacer(Modifier.height(14.dp))
                    }
                },
            )
        }
    }
}
