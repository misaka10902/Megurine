package moe.megurine.music.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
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
import moe.megurine.music.ui.utils.rememberSetting
import moe.megurine.music.ui.utils.saveCoverOnLongPress
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.AfterSalesPolicy
import top.yukonga.miuix.kmp.symbol.SymbolWeights
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PagerNavigationSpringSpec

private const val CoverFadeSpecMs = 320

// 歌词内容切歌过渡：与 Melox `LyricContentTransition` 同一套参数
// （`LYRIC_CONTENT_*`：总时长 400、重叠 100、最小缩放 0.92，
//  入场 = 250ms 相位 + 150ms 延迟，出场 = 250ms 相位 + Linear。
private const val LyricContentDurationMs = 400
private const val LyricContentOverlapMs = 100
private const val LyricContentPhaseMs = (LyricContentDurationMs + LyricContentOverlapMs) / 2
private const val LyricContentEnterDelayMs = LyricContentDurationMs - LyricContentPhaseMs
private const val LyricContentMinScale = 0.92f

/**
 * 外部指定的封面可见矩形：沉浸封面把封面缩到顶部小图后，
 * 飞行层要从小图位置起飞，不能再按布局位置（满屏封面）算。
 */
internal class ArtworkOverride(val bounds: Rect, val corner: Float)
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
    coverFlipEnabled: Boolean = false,
    coverFlipDirection: Int = 1,
) {

    Crossfade(
        targetState = lyricSwitchOnTap,
        
        
        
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
                coverFlipEnabled = coverFlipEnabled,
                coverFlipDirection = coverFlipDirection,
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
                coverFlipEnabled = coverFlipEnabled,
                coverFlipDirection = coverFlipDirection,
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
    coverFlipEnabled: Boolean = false,
    coverFlipDirection: Int = 1,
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
                flipEnabled = coverFlipEnabled,
                flipDirection = coverFlipDirection,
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
    coverFlipEnabled: Boolean = false,
    coverFlipDirection: Int = 1,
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
                flipEnabled = coverFlipEnabled,
                flipDirection = coverFlipDirection,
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
    boundsOverride: (() -> ArtworkOverride?)? = null,
    // 页面漂移的「让出比例」：0 = 由本层抵消漂移（原有行为），1 = 完全交给调用方处理。
    // 沉浸封面的歌词页里封面是标题行的一员，漂移由外层统一给，这里让出抵消，
    // 否则内层的 -contentDriftY 会把外层补的跟随量抵掉，封面就会比标题行掉得快。
    pageDriftWeight: () -> Float = { 0f },
    // 收起播放页时，让页面封面额外叠加「歌词标题」那条淡出曲线。
    // 沉浸滑动歌词页的小封面属于标题行，必须和标题一起消失，不能只靠内容层淡出。
    pageFadeWeight: () -> Float = { 0f },
    flipEnabled: Boolean = false,
    flipDirection: Int = 1,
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
        
        
        
        val flyable = track.hasSong && track.coverUrl != null &&
            PlayerArtwork.peek(track.coverUrl) != null
        val density = LocalDensity.current
        val layoutRect = remember { mutableStateOf(Rect.Zero) }

        fun report(scale: Float) {
            val override = boundsOverride?.invoke()
            if (override != null) {
                if (sheet.pageArtworkBounds != override.bounds) {
                    sheet.pageArtworkBounds = override.bounds
                }
                if (abs(sheet.pageArtworkCorner - override.corner) > 0.15f) {
                    sheet.pageArtworkCorner = override.corner
                }
                return
            }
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
                .graphicsLayer {
                    alpha = if (sharedArtwork) 0f else 1f
                    val p = sheet.progress.coerceIn(0f, 1f)
                    val fadeWeight = pageFadeWeight().coerceIn(0f, 1f)
                    if (fadeWeight > 0f) {
                        alpha *= lerpF(1f, easeInCubic((p - 0.1f) / 0.5f), fadeWeight)
                    }
                    if (flyable) {
                        val yield = pageDriftWeight().coerceIn(0f, 1f)
                        translationY = -sheet.contentDriftY(p) * (1f - yield)
                    } else {
                        alpha *= easeInCubic((p - 0.1f) / 0.5f)
                    }
                }
                // 尺寸 / 漂移的测量必须在缩放图层**之外**：飞行封面用的 pageArtworkBounds
                // 要的是未缩放的边长再乘 coverScale，落在缩放层里面量到的是缩放后的坐标。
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
                // 播放/暂停的回弹是「整张专辑」在缩放（图片 + 圆角形状一起变）。
                // 缩放必须落在裁剪之外，否则内容一放大就顶到固定大小的裁剪框上被切掉。
                .graphicsLayer {
                    scaleX = coverScale
                    scaleY = coverScale
                }
                .then(
                    if (track.hasSong) {
                        Modifier
                    } else {
                        Modifier.background(
                            MiuixTheme.colorScheme.surfaceContainer.copy(alpha = 0.6f)
                        )
                    }
                )
                .coverFrame(circular, pageCorner),
            contentAlignment = Alignment.Center,
        ) {
            CoverArt(
                track = track,
                pageCorner = pageCorner,
                circular = circular,
                flipEnabled = flipEnabled,
                flipDirection = flipDirection,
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
                
                
                
                val p = state.sheet.progress.coerceIn(0f, 1f)
                alpha = easeInCubic((p - 0.1f) / 0.5f)
            },
    ) {
        if (hasLyrics) {
            // 切歌时歌词内容做「淡入淡出 + 缩放」过渡（Melox `LyricContentTransition`）：
            // 旧歌词缩到 0.92 淡出、新歌词从 0.92 淡入，两段共用同一条相位时长，
            // 入场再延迟一段，交接处故意重叠，避免中间出现一帧空白。
            // 用 lines 本身当 targetState：同一首歌的歌词对象没变就不触发过渡。
            AnimatedContent(
                targetState = lines,
                modifier = Modifier.fillMaxSize(),
                transitionSpec = {
                    val enter = tween<Float>(
                        LyricContentPhaseMs,
                        LyricContentEnterDelayMs,
                        easing = LinearOutSlowInEasing,
                    )
                    val exit = tween<Float>(LyricContentPhaseMs, easing = LinearEasing)
                    (fadeIn(enter) + scaleIn(enter, LyricContentMinScale)).togetherWith(
                        fadeOut(exit) + scaleOut(exit, LyricContentMinScale)
                    ).using(null)
                },
                contentAlignment = Alignment.Center,
                label = "playerLyricContent",
            ) { targetLines ->
                HyperLyricsView(
                    lines = targetLines,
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
    circular: Boolean,
    flipEnabled: Boolean,
    flipDirection: Int,
    onTap: (() -> Unit)?,
) {
    // 圆形封面旋：与播放条 / 飞行层同一判定（圆形 + 开关 + 非沉浸封面）。
    val spin = circular && rememberSetting { it.coverRotate } && !rememberSetting { it.immersiveCover }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .saveCoverOnLongPress(
                url = track.coverUrl,
                name = track.title,
                onTap = onTap,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (track.hasSong) {
            FlippingCover(
                url = track.coverUrl,
                enabled = flipEnabled,
                // 与播放条 / 飞行层同一判定、同一角度：旋转角在 FlippingCover 内部施加。
                spin = spin,
                direction = flipDirection,
                circular = circular,
                // 回弹缩放已经挪到外层整个封面节点上（见 PlayerCoverLayer），
                // 这里用原样圆角，形状跟着一起缩，不再做反向补偿。
                corner = pageCorner,
                contentDescription = track.title,
                maxSize = CoverSize.LARGE.decode,
                modifier = Modifier.fillMaxSize(),
            )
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
            imageVector = MiuixIcons.Symbol.AfterSalesPolicy.toImageVector(SymbolWeights.Demibold),
            contentDescription = null,
            modifier = Modifier.size(56.dp),
            colorFilter = ColorFilter.tint(PlayerPagePalette.primary.copy(alpha = 0.42f)),
        )
        Spacer(Modifier.height(14.dp))
        Text(
            text = if (loading) "加载歌词中..." else "没有歌词",
            color = PlayerPagePalette.secondary,
            fontSize = 17.sp,
        )
    }
}
