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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import moe.megurine.music.ui.utils.safeWindowPaddingValues

@Composable
internal fun TabletPlayerLayout(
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
    var titleHeightPx by remember { mutableIntStateOf(0) }
    val stageGap = 10.dp
    val transportScale = 0.95f
    val progressLead = LyricsActionsHeight + PlayerSpacing.ProgressToTime
    val coverOffset = (
        stageGap + progressLead + PlayerProgressTouchHeight / 2 + ProgressShift
        ) / 2
    val paneGap = 32.dp

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .padding(
                start = PlayerSideMargin + safeStart,
                end = PlayerSideMargin + safeEnd,
                top = statusTop,
                bottom = navBottom,
            ),
    ) {
        val contentWidth = maxWidth
        val radioShift = animateDpAsState(
            targetValue = if (radioMode) (contentWidth + paneGap) / 4f else 0.dp,
            animationSpec = tween(RadioSwitchMs, easing = FastOutSlowInEasing),
            label = "radioShift",
        )

        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .graphicsLayer { translationX = radioShift.value.toPx() },
                contentAlignment = Alignment.Center,
            ) {
                val infoWidth = maxWidth * 0.8f
                val coverSide = minOf(
                    (infoWidth - PlayerSpacing.ProgressSideInset * 2).coerceAtLeast(0.dp),
                    (maxHeight - 240.dp).coerceAtLeast(120.dp),
                )

                Column(
                    modifier = Modifier
                        .width(infoWidth)
                        .fillMaxHeight(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val titleAlpha by playerChromeAlpha(model.chromeVisible)
                    Box(
                        modifier = Modifier
                            .graphicsLayer { alpha = titleAlpha }
                            .onSizeChanged { titleHeightPx = it.height },
                    ) {
                        PlayerTitle(
                            track = track,
                            revealHeader = model.reveal.header,
                            centered = settings.titleCentered,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 14.dp),
                            sheet = state.sheet,
                            direction = trackChangeDirection,
                        )
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        PlayerCoverLayer(
                            state = state,
                            track = track,
                            spec = CoverLayerSpec(
                                circular = model.circular,
                                pageCorner = model.pageCorner,
                                coverFraction = 1f,
                                coverScale = model.coverScale,
                                contentInset = 0.dp,
                                alignment = Alignment.Center,
                                offsetY = coverOffset,
                                flipEnabled = model.coverFlipEnabled,
                                flipDirection = model.coverFlipDirection,
                                shadow = true,
                            ),
                            onTap = null,
                            modifier = Modifier.size(coverSide),
                        )
                    }

                    Spacer(Modifier.height(stageGap))

                    PlayerTransport(
                        state = state,
                        track = track,
                        actions = actions,
                        modifier = Modifier.fillMaxWidth(),
                        scale = transportScale,
                        chromeVisible = model.chromeVisible,
                        radioMode = radioMode,
                        fetchingOnline = model.fetchingOnline,
                        lyricSlide = 1f,
                        lyricsActionsPersistent = true,
                        sheet = state.sheet,
                    )
                }
            }

            Spacer(Modifier.width(paneGap))

            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            ) {
                val paneHeight = maxHeight
                val titleHeight = with(density) { titleHeightPx.toDp() }
                val functionRowHeight = 44.dp * transportScale
                val lyricTopInset = titleHeight
                val lyricBottomInset = functionRowHeight
                val lyricCenterOffset = (lyricTopInset - lyricBottomInset) / 2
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
                                topInset = lyricTopInset,
                                bottomInset = lyricBottomInset,
                                centerOffset = lyricCenterOffset,
                            ),
                        ),
                        onDismiss = null,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}
