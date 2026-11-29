package moe.megurine.music.ui.player

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import kotlinx.coroutines.flow.collect
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import moe.megurine.music.music.CoverSize
import moe.megurine.music.music.LyricLine
import moe.megurine.music.music.NetCover
import moe.megurine.music.ui.utils.saveCoverOnLongPress
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.glass.AfterSalesPolicy
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PagerNavigationSpringSpec

private const val CoverFadeSpecMs = 320
private const val CoverPage = 0
private const val LyricPage = 1
private const val PagerSnapThreshold = 0.15f

@Composable
internal fun PlayerStage(
    state: HyperPlayerState,
    track: PlayerTrack,
    circular: Boolean,
    pageCorner: Dp,
    coverFraction: Float,
    coverScale: Float,
    showLyrics: Boolean,
    onShowLyricsChange: (Boolean) -> Unit,
    lines: List<LyricLine>,
    currentIndex: Int,
    lyricsLoading: Boolean = false,
    showTranslation: Boolean,
    lyricCentered: Boolean,
    lyricSwitchOnTap: Boolean,
    allowLyricSwitch: Boolean = true,
    lyricInset: Dp?,
    modifier: Modifier = Modifier,
    alignment: Alignment = Alignment.Center,
    contentInset: Dp = 0.dp,
    coverOffsetY: Dp = 0.dp,
    fixedCoverSize: Dp? = null,
    lyricBottomReserve: Dp = 0.dp,
    onPageProgress: (Float) -> Unit = {},
) {

    Crossfade(
        targetState = lyricSwitchOnTap,
        // 收起时整个舞台随容器顶边下移，必须放在 clipToBounds 外层，
        // 否则内部 translationY 会被 Pager/Crossfade 的裁剪边界吃掉，表现为歌词被剪切。
        // graphicsLayer 不影响 onGloballyPositioned/positionInRoot，飞行封面坐标不受影响。
        modifier = modifier.graphicsLayer {
            translationY = state.sheet.contentDriftY(
                state.sheet.progress.coerceIn(0f, 1f),
            )
        },
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "lyricSwitchImplementation",
    ) { tapMode ->
        if (tapMode) {
            TapSwitchStage(
                state = state,
                track = track,
                circular = circular,
                pageCorner = pageCorner,
                coverFraction = coverFraction,
                coverScale = coverScale,
                showLyrics = showLyrics,
                onShowLyricsChange = onShowLyricsChange,
                lines = lines,
                currentIndex = currentIndex,
                lyricsLoading = lyricsLoading,
                showTranslation = showTranslation,
                lyricCentered = lyricCentered,
                allowLyricSwitch = allowLyricSwitch,
                lyricInset = lyricInset,
                modifier = Modifier.fillMaxSize(),
                alignment = alignment,
                contentInset = contentInset,
                coverOffsetY = coverOffsetY,
                fixedCoverSize = fixedCoverSize,
                lyricBottomReserve = lyricBottomReserve,
                onPageProgress = onPageProgress,
            )
        } else {
            SwipeSwitchStage(
                state = state,
                track = track,
                circular = circular,
                pageCorner = pageCorner,
                coverFraction = coverFraction,
                coverScale = coverScale,
                showLyrics = showLyrics,
                onShowLyricsChange = onShowLyricsChange,
                lines = lines,
                currentIndex = currentIndex,
                lyricsLoading = lyricsLoading,
                showTranslation = showTranslation,
                lyricCentered = lyricCentered,
                allowLyricSwitch = allowLyricSwitch,
                lyricInset = lyricInset,
                modifier = Modifier.fillMaxSize(),
                alignment = alignment,
                contentInset = contentInset,
                coverOffsetY = coverOffsetY,
                fixedCoverSize = fixedCoverSize,
                lyricBottomReserve = lyricBottomReserve,
                onPageProgress = onPageProgress,
            )
        }
    }
}

@Composable
private fun SwipeSwitchStage(
    state: HyperPlayerState,
    track: PlayerTrack,
    circular: Boolean,
    pageCorner: Dp,
    coverFraction: Float,
    coverScale: Float,
    showLyrics: Boolean,
    onShowLyricsChange: (Boolean) -> Unit,
    lines: List<LyricLine>,
    currentIndex: Int,
    lyricsLoading: Boolean = false,
    showTranslation: Boolean,
    lyricCentered: Boolean,
    allowLyricSwitch: Boolean,
    lyricInset: Dp?,
    modifier: Modifier,
    alignment: Alignment,
    contentInset: Dp,
    coverOffsetY: Dp,
    fixedCoverSize: Dp? = null,
    lyricBottomReserve: Dp = 0.dp,
    onPageProgress: (Float) -> Unit,
) {
    val pagerState = rememberPagerState(
        initialPage = if (showLyrics) LyricPage else CoverPage,
        pageCount = { if (allowLyricSwitch) 2 else 1 },
    )
    val flingBehavior = PagerDefaults.flingBehavior(
        state = pagerState,
        snapAnimationSpec = PagerNavigationSpringSpec,
        snapPositionalThreshold = PagerSnapThreshold,
    )

    LaunchedEffect(pagerState.settledPage) {
        val lyrics = pagerState.settledPage == LyricPage
        if (lyrics != showLyrics) onShowLyricsChange(lyrics)
    }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage + pagerState.currentPageOffsetFraction }
            .collect { onPageProgress(it) }
    }

    LaunchedEffect(allowLyricSwitch) {
        if (!allowLyricSwitch && pagerState.currentPage != CoverPage) {
            pagerState.scrollToPage(CoverPage)
        }
    }

    HorizontalPager(
        state = pagerState,
        modifier = modifier.clipToBounds(),
        flingBehavior = flingBehavior,
        beyondViewportPageCount = 1,
        userScrollEnabled = track.hasSong && allowLyricSwitch,
        key = { it },
    ) { page ->
        if (page == CoverPage) {
            PlayerCoverLayer(
                state = state,
                track = track,
                circular = circular,
                pageCorner = pageCorner,
                coverFraction = coverFraction,
                coverScale = coverScale,
                contentInset = contentInset,
                alignment = alignment,
                offsetY = coverOffsetY,
                fixedSize = fixedCoverSize,
                onTap = null,
            )
        } else {
            PlayerLyricLayer(
                state = state,
                lines = lines,
                currentIndex = currentIndex,
                lyricsLoading = lyricsLoading,
                showTranslation = showTranslation,
                lyricCentered = lyricCentered,
                lyricInset = lyricInset,
                bottomReserve = lyricBottomReserve,
                onDismiss = null,
            )
        }
    }
}

@Composable
private fun TapSwitchStage(
    state: HyperPlayerState,
    track: PlayerTrack,
    circular: Boolean,
    pageCorner: Dp,
    coverFraction: Float,
    coverScale: Float,
    showLyrics: Boolean,
    onShowLyricsChange: (Boolean) -> Unit,
    lines: List<LyricLine>,
    currentIndex: Int,
    lyricsLoading: Boolean = false,
    showTranslation: Boolean,
    lyricCentered: Boolean,
    allowLyricSwitch: Boolean,
    lyricInset: Dp?,
    modifier: Modifier,
    alignment: Alignment,
    contentInset: Dp,
    coverOffsetY: Dp,
    fixedCoverSize: Dp? = null,
    lyricBottomReserve: Dp = 0.dp,
    onPageProgress: (Float) -> Unit,
) {
    LaunchedEffect(showLyrics) { onPageProgress(if (showLyrics) 1f else 0f) }
    Crossfade(
        targetState = showLyrics,
        animationSpec = tween(durationMillis = CoverFadeSpecMs, easing = FastOutSlowInEasing),
        modifier = modifier.clipToBounds(),
        label = "playerStageFade",
    ) { lyrics ->
        if (lyrics) {
            PlayerLyricLayer(
                state = state,
                lines = lines,
                currentIndex = currentIndex,
                lyricsLoading = lyricsLoading,
                showTranslation = showTranslation,
                lyricCentered = lyricCentered,
                lyricInset = lyricInset,
                bottomReserve = lyricBottomReserve,
                onDismiss = { onShowLyricsChange(false) },
            )
        } else {
            PlayerCoverLayer(
                state = state,
                track = track,
                circular = circular,
                pageCorner = pageCorner,
                coverFraction = coverFraction,
                coverScale = coverScale,
                contentInset = contentInset,
                alignment = alignment,
                offsetY = coverOffsetY,
                fixedSize = fixedCoverSize,
                onTap = if (allowLyricSwitch) ({ onShowLyricsChange(true) }) else null,
            )
        }
    }
}

@Composable
internal fun PlayerCoverLayer(
    state: HyperPlayerState,
    track: PlayerTrack,
    circular: Boolean,
    pageCorner: Dp,
    coverFraction: Float,
    coverScale: Float,
    contentInset: Dp,
    alignment: Alignment,
    offsetY: Dp = 0.dp,
    fixedSize: Dp? = null,
    onTap: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
        contentAlignment = alignment,
    ) {
        val contentWidth = (maxWidth - contentInset * 2).coerceAtLeast(0.dp)

        val desiredOffset = offsetY.coerceAtLeast(0.dp)
        val maxSizeForOffset = (maxHeight - desiredOffset * 2).coerceAtLeast(0.dp)
        val coverSize = fixedSize ?: (minOf(contentWidth, maxHeight) * coverFraction)
            .coerceAtMost(maxSizeForOffset)
            .coerceAtLeast(0.dp)
        val appliedOffset = desiredOffset.coerceAtMost(((maxHeight - coverSize) / 2).coerceAtLeast(0.dp))
        val sheet = state.sheet
        val transform = LocalSheetTransform.current
        val sharedArtwork = LocalSharedArtwork.current
        val density = LocalDensity.current
        val layoutRect = remember { mutableStateOf(Rect.Zero) }

        fun report(scale: Float) {
            val rect = layoutRect.value
            if (rect.width <= 0f || rect.height <= 0f) return
            val applied = scale.coerceIn(0.05f, 1f)
            val halfWidth = rect.width * applied / 2f
            val halfHeight = rect.height * applied / 2f
            val visible = Rect(
                rect.center.x - halfWidth,
                rect.center.y - halfHeight,
                rect.center.x + halfWidth,
                rect.center.y + halfHeight,
            )
            val previous = sheet.pageArtworkBounds
            if (abs(previous.left - visible.left) > 0.15f ||
                abs(previous.top - visible.top) > 0.15f ||
                abs(previous.width - visible.width) > 0.15f ||
                abs(previous.height - visible.height) > 0.15f
            ) {
                sheet.pageArtworkBounds = visible
            }
            val base = if (circular) rect.width / 2f else with(density) { pageCorner.toPx() }
            if (abs(sheet.pageArtworkCorner - base * applied) > 0.15f) {
                sheet.pageArtworkCorner = base * applied
            }
        }

        SideEffect { report(coverScale) }
        Box(
            modifier = Modifier
                .offset(y = appliedOffset)
                .size(coverSize)
                // graphicsLayer 放在投影之前：alpha / 位移同时作用于投影，
                // 封面隐藏（飞行交接）时不会留下一块静止的阴影。
                .graphicsLayer {
                    alpha = if (sharedArtwork) 0f else 1f
                    val p = sheet.progress.coerceIn(0f, 1f)
                    // 舞台根层给歌词加了 translationY=contentDriftY(p)，但封面必须抵消：
                    // 飞行封面终点取的是不受 graphicsLayer 影响的 layout 坐标(pageArtworkBounds)，
                    // 封面层若跟着舞台下移，就会与飞行终点错位、交接时顿挫、看起来没包在容器里。
                    // 抵消后封面层留在飞行坐标系，歌词仍随舞台下移，两者互不影响。
                    translationY = -sheet.contentDriftY(p)
                    if (!track.hasSong) {
                        // 空封面靠飞行层里的占位块交接，页面这层仍按 Melox 内容层曲线渐隐。
                        alpha *= easeInCubic((p - 0.1f) / 0.5f)
                    }
                }
                .then(
                    if (track.hasSong) {
                        // Melox 同款封面投影（只给真实专辑加，空状态是半透明占位块）。
                        Modifier.playerArtworkShadow(
                            cornerRadius = if (circular) coverSize / 2 else pageCorner,
                            circular = circular,
                        )
                    } else {
                        Modifier
                    }
                )
                .coverFrame(circular, pageCorner)
                .onGloballyPositioned { coords ->
                    val origin = coords.positionInRoot()
                    val scale = transform.scale.takeIf { it > 0.0001f } ?: 1f
                    layoutRect.value = Rect(
                        (origin.x - transform.origin.x) / scale,
                        (origin.y - transform.origin.y) / scale,
                        (origin.x - transform.origin.x) / scale + coords.size.width / scale,
                        (origin.y - transform.origin.y) / scale + coords.size.height / scale,
                    )
                    report(coverScale)
                }
                .then(
                    if (track.hasSong) {
                        Modifier
                    } else {
                        Modifier.background(
                            MiuixTheme.colorScheme.surfaceContainer.copy(alpha = 0.6f)
                        )
                    }
                ),
            contentAlignment = Alignment.Center,
        ) {
            CoverArt(
                track = track,
                pageCorner = pageCorner,
                coverScale = coverScale,
                onTap = onTap,
            )
        }
    }
}

@Composable
internal fun PlayerLyricLayer(
    state: HyperPlayerState,
    lines: List<LyricLine>,
    currentIndex: Int,
    lyricsLoading: Boolean = false,
    showTranslation: Boolean,
    lyricCentered: Boolean,
    lyricInset: Dp?,
    bottomReserve: Dp = 0.dp,
    onDismiss: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {

    val hasLyrics = lines.isNotEmpty()
    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                // 下移由外层 PlayerStage 舞台统一处理（放在 clipToBounds 之外才不被裁）。
                // 对齐 Melox playerSheetContentAlpha：p=0.6 起淡、p=0.1 消失，
                // 容器 clipPath 从展开就开始收缩，必须在被裁到前先淡出。
                val p = state.sheet.progress.coerceIn(0f, 1f)
                alpha = easeInCubic((p - 0.1f) / 0.5f)
            },
    ) {
        if (hasLyrics) {

            key(lines) {
                HyperLyricsView(
                    lines = lines,
                    currentIndex = currentIndex,
                    showTranslation = showTranslation,
                    centered = lyricCentered,
                    onSeek = { state.seekTo(it) },
                    modifier = Modifier.fillMaxSize(),
                    horizontalInset = lyricInset,
                    bottomReserve = bottomReserve,
                    onDismiss = onDismiss,
                )
            }
        } else {
            NoLyricsHint(onBack = onDismiss, loading = lyricsLoading)
        }
    }
}

@Composable
private fun CoverArt(
    track: PlayerTrack,
    pageCorner: Dp,
    coverScale: Float,
    onTap: (() -> Unit)?,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                scaleX = coverScale
                scaleY = coverScale
            }
            .saveCoverOnLongPress(
                url = track.coverUrl,
                name = track.title,
                onTap = onTap,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (track.hasSong) {
            Crossfade(
                targetState = track.coverUrl ?: "",
                animationSpec = tween(durationMillis = 400, easing = FastOutSlowInEasing),
                label = "albumCrossfade",
            ) { url ->
                NetCover(
                    url = url,
                    modifier = Modifier.fillMaxSize(),
                    corner = pageCorner,
                    contentDescription = track.title,
                    maxSize = CoverSize.LARGE.decode,
                )
            }
        }
    }
}

@Composable
private fun NoLyricsHint(onBack: (() -> Unit)? = null, loading: Boolean = false) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (onBack != null) {
                    Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onBack,
                    )
                } else {
                    Modifier
                }
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Image(
            imageVector = MiuixIcons.Glass.AfterSalesPolicy,
            contentDescription = null,
            modifier = Modifier.size(48.dp),
            colorFilter = ColorFilter.tint(PlayerPagePalette.secondary.copy(alpha = 0.7f)),
        )
        Spacer(Modifier.height(14.dp))
        Text(
            text = if (loading) "加载歌词中..." else "没有歌词",
            color = PlayerPagePalette.secondary,
            fontSize = 15.sp,
        )
    }
}
