package moe.megurine.music.ui.player
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas as GraphicsCanvas
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.megurine.music.music.LyricLine
import moe.megurine.music.music.LyricWord
import moe.megurine.music.music.MusicLibrary
import moe.megurine.music.music.PlaybackController
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import top.yukonga.miuix.kmp.basic.Text
import kotlin.math.abs
import kotlin.math.roundToInt

private val LyricsInnerPadding = 8.dp

private val LyricsKeepAliveZone = 100.dp

private fun Modifier.lyricRetentionLayout(reservePx: () -> Int): Modifier = layout { measurable, constraints ->
    val keepAlive = reservePx().coerceAtLeast(0)
    val placeable = measurable.measure(
        constraints.copy(maxHeight = constraints.maxHeight + keepAlive * 2),
    )
    layout(constraints.maxWidth, constraints.maxHeight) {
        placeable.place(0, -keepAlive)
    }
}

private const val FOLLOW_RESUME_DELAY_MS = 5_000L

/** 逐字时钟与播放器采样偏差超过该值时直接重锚（seek / 切歌 / 长时间卡顿）。 */
private const val WORD_CLOCK_RESYNC_MS = 260f

private const val LYRIC_RETURN_SCROLL_MS = 640
private const val LYRIC_RETURN_SCROLL_TIMEOUT_MS = 1_200L

@Composable
fun HyperLyricsView(
    lines: List<LyricLine>,
    currentIndex: Int,
    showTranslation: Boolean,
    centered: Boolean,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
    horizontalInset: Dp? = null,
    bottomReserve: Dp = 0.dp,
    onDismiss: (() -> Unit)? = null,
) {
    val settings by MusicLibrary.settings.collectAsState()
    val playback by PlaybackController.state.collectAsState()
    // 播放位置每 400ms 变一次，直接读 playback 会让整个歌词列表跟着重组；
    // 只订阅变化很少的派生值（Melox 也是把位置单独放进 clock，不参与行组合）。
    val isPlaying by remember { derivedStateOf { playback.isPlaying } }
    val songId by remember { derivedStateOf { playback.song?.id } }
    val pausedPositionMs by remember { derivedStateOf { playback.positionMs } }
    val baseFontSize = settings.lyricFontSize

    // 逐字歌词（TTML / enhanced LRC）只对当前行做进度着色，其余行保持静态。
    val hasWordLyrics = remember(lines) { lines.any { it.words.isNotEmpty() } }
    val wordClock = remember(lines) { mutableFloatStateOf(0f) }
    LaunchedEffect(hasWordLyrics, isPlaying) {
        if (!hasWordLyrics || isPlaying) return@LaunchedEffect
        wordClock.floatValue = pausedPositionMs.toFloat()
    }
    LaunchedEffect(hasWordLyrics, isPlaying, songId) {
        if (!hasWordLyrics || !isPlaying) return@LaunchedEffect
        // 逐字进度按真实帧间隔连续推进（与 Melox 的 LyricPlaybackClock 同思路），
        // 播放器每 400ms 的采样只用来平滑纠正漂移，避免着色边界跟着采样一跳一跳。
        var clock = PlaybackController.state.value.positionMs.toFloat()
        var lastFrame = 0L
        while (true) {
            withFrameMillis { frame ->
                val snapshot = PlaybackController.state.value
                val first = lastFrame == 0L
                val dt = if (first) 0L else (frame - lastFrame).coerceIn(0L, 80L)
                lastFrame = frame
                clock = if (!snapshot.isPlaying) {
                    snapshot.positionMs.toFloat()
                } else {
                    val sampled = snapshot.positionMs + (SystemClock.elapsedRealtime() -
                        snapshot.positionUpdateElapsedRealtimeMs).coerceIn(0L, 800L)
                    if (first) {
                        sampled.toFloat()
                    } else {
                        val advanced = clock + dt
                        val gap = sampled - advanced
                        if (abs(gap) > WORD_CLOCK_RESYNC_MS) {
                            sampled.toFloat()
                        } else {
                            advanced + gap * 0.2f
                        }
                    }
                }
                wordClock.floatValue = clock
            }
        }
    }
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = currentIndex.coerceIn(0, lines.lastIndex.coerceAtLeast(0)),
    )

    val motion = remember(lines) { LyricRowMotion() }

    var isUserBrowsing by remember(lines) { mutableStateOf(false) }
    var positioned by remember(lines) { mutableStateOf(false) }
    var followResumeKey by remember(lines) { mutableStateOf(0) }

    var lastFocusIndex by remember(lines) { mutableIntStateOf(currentIndex) }

    var retainedTravelPx by remember(lines) { mutableFloatStateOf(0f) }
    var viewportHeightPx by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val keepAliveZonePx = with(density) { LyricsKeepAliveZone.roundToPx() }

    val revealAlpha = remember(lines) { Animatable(0f) }
    LaunchedEffect(positioned) {
        if (positioned) revealAlpha.animateTo(1f, tween(200, easing = FastOutSlowInEasing))
    }
    val browsingState = rememberUpdatedState(isUserBrowsing)
    val scrollInCode = remember { mutableStateOf(false) }
    val isManualScrolling by remember {
        derivedStateOf { listState.isScrollInProgress && !scrollInCode.value }
    }

    val browsingModifier = Modifier.pointerInput(lines) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)
            var movement = Offset.Zero
            var browsingStarted = false
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Final)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (change.changedToUpIgnoreConsumed()) break
                movement += change.position - change.previousPosition
                if (!browsingStarted) {

                    if (abs(movement.x) > viewConfiguration.touchSlop &&
                        abs(movement.x) >= abs(movement.y)
                    ) break
                    if (abs(movement.y) > viewConfiguration.touchSlop &&
                        abs(movement.y) > abs(movement.x)
                    ) {
                        browsingStarted = true
                        isUserBrowsing = true
                    }
                }
            }
        }
    }

    LaunchedEffect(isManualScrolling, isUserBrowsing, isPlaying) {
        if (!isPlaying || isManualScrolling || !isUserBrowsing) return@LaunchedEffect
        delay(FOLLOW_RESUME_DELAY_MS)
        if (!isManualScrolling && isUserBrowsing) {
            isUserBrowsing = false
            followResumeKey++
        }
    }

    LaunchedEffect(currentIndex, lines, followResumeKey) {
        if (currentIndex !in lines.indices || viewportHeightPx == 0) return@LaunchedEffect
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.isNotEmpty() }.first { it }
        if (isManualScrolling) {
            snapshotFlow { isManualScrolling }.first { !it }
        }
        if (browsingState.value) {

            val consumed = listState.dispatchRawDelta(-motion.offset(lastFocusIndex))
            motion.absorbScroll(consumed)
            retainedTravelPx = maxOf(
                retainedTravelPx,
                motion.retainedTravel(LYRIC_CENTERING_BASE_STIFFNESS),
            )
            positioned = true
            return@LaunchedEffect
        }

        var animateCentering = false
        var centeringSpringStiffness = LYRIC_CENTERING_BASE_STIFFNESS
        var visibleRowOrder = emptyList<Int>()
        var placementCommitted = false

        if (listState.layoutInfo.visibleItemsInfo.none { it.index == currentIndex }) {
            scrollInCode.value = true
            try {
                withTimeoutOrNull(LYRIC_RETURN_SCROLL_TIMEOUT_MS) {
                    listState.animateScrollToItem(currentIndex.coerceAtMost(lines.lastIndex))
                    val info = listState.layoutInfo
                    val item = info.visibleItemsInfo.firstOrNull { it.index == currentIndex }
                    if (item != null) {
                        val d = item.offset + item.size / 2f -
                            (info.viewportStartOffset + info.viewportEndOffset) / 2f
                        if (abs(d) > 0.5f) {
                            listState.animateScrollBy(
                                d,
                                tween(LYRIC_RETURN_SCROLL_MS, easing = FastOutSlowInEasing),
                            )
                        }
                    }
                }
            } finally {
                scrollInCode.value = false
            }
        }
        try {
            scrollInCode.value = true

            val layoutInfo = listState.layoutInfo
            val targetItem = layoutInfo.visibleItemsInfo.firstOrNull { it.index == currentIndex }
            animateCentering = positioned
            val gapMs = lines.getOrNull(currentIndex + 1)?.timeMs?.minus(lines[currentIndex].timeMs)
            centeringSpringStiffness = lyricCenteringSpringStiffness(gapMs)
            val estimatedItemSize = layoutInfo.visibleItemsInfo
                .map { it.size }
                .average()
                .takeIf { !it.isNaN() }
                ?.roundToInt()
                ?: with(density) { 64.dp.roundToPx() }
            val itemSize = targetItem?.size ?: estimatedItemSize
            val anchor = itemSize / 2f
            val measuredScrollDelta = targetItem?.let { visibleTarget ->
                lyricCenterScrollDelta(
                    itemOffset = visibleTarget.offset,
                    anchorFromItemTopPx = anchor,
                    viewportStartOffset = layoutInfo.viewportStartOffset,
                    viewportEndOffset = layoutInfo.viewportEndOffset,
                )
            }
            val offscreenCenteringTravelPx = lyricOffscreenTranslationDistance(
                viewportStartOffset = 0,
                viewportEndOffset = viewportHeightPx + keepAliveZonePx * 2,
                itemSize = itemSize,
            )
            val previousTranslation = motion.offset(currentIndex)
            val requestedTranslation = if (animateCentering) {
                val translationStart = lyricProgrammaticTranslationStart(
                    currentTranslationY = previousTranslation,
                    measuredScrollDelta = measuredScrollDelta,
                    targetRenderIndex = currentIndex,
                    previousRenderIndex = lastFocusIndex,
                    offscreenTravelPx = offscreenCenteringTravelPx,
                )

                retainedTravelPx = maxOf(
                    retainedTravelPx,
                    motion.retainedTravel(centeringSpringStiffness) +
                        abs(translationStart - previousTranslation),
                    lyricRetainedTravelPx(
                        translationStartPx = translationStart,
                        velocityPxPerSecond = motion.velocity(currentIndex),
                        stiffness = centeringSpringStiffness,
                    ),
                )
                translationStart
            } else {
                retainedTravelPx = 0f
                0f
            }
            val reservePx = keepAliveZonePx + retainedTravelPx.roundToInt()

            withTimeoutOrNull(1_000L) {
                snapshotFlow { listState.layoutInfo }.first { measured ->
                    lyricRetentionIsMeasured(
                        viewportHeightPx = viewportHeightPx,
                        reservePx = reservePx,
                        measuredHeightPx = measured.viewportSize.height,
                        beforePaddingPx = measured.beforeContentPadding,
                        afterPaddingPx = measured.afterContentPadding,
                    )
                }
            }

            val readyLayout = listState.layoutInfo
            val readyTarget = readyLayout.visibleItemsInfo.firstOrNull { it.index == currentIndex }
            val previousVisualOffsets = readyLayout.visibleItemsInfo.associate { item ->
                item.index to item.offset + motion.offset(item.index)
            }
            val viewportStart = readyLayout.viewportStartOffset + reservePx
            visibleRowOrder = lyricVisibleRowOrder(
                rows = readyLayout.visibleItemsInfo.map { item ->
                    LyricVisualRow(
                        index = item.index,
                        top = previousVisualOffsets.getValue(item.index),
                        height = item.size,
                    )
                },
                viewportStart = viewportStart.toFloat(),
                viewportEnd = viewportStart + viewportHeightPx.toFloat(),
            )
            val placementTranslation = motion.offset(currentIndex)
            val placementVelocity = motion.velocity(currentIndex)

            listState.scrollToItem(
                index = currentIndex,
                scrollOffset = lyricTargetScrollOffset(
                    anchorFromItemTopPx = anchor,
                    viewportStartOffset = readyLayout.viewportStartOffset,
                    viewportEndOffset = readyLayout.viewportEndOffset,
                ),
            )

            listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == currentIndex }?.let { centeredItem ->
                val centeredLayoutInfo = listState.layoutInfo
                val correction = lyricCenterScrollDelta(
                    itemOffset = centeredItem.offset,
                    anchorFromItemTopPx = centeredItem.size / 2f,
                    viewportStartOffset = centeredLayoutInfo.viewportStartOffset,
                    viewportEndOffset = centeredLayoutInfo.viewportEndOffset,
                )
                if (abs(correction) > 0.5f) {
                    listState.scrollToItem(
                        index = currentIndex,
                        scrollOffset = lyricTargetScrollOffset(
                            anchorFromItemTopPx = centeredItem.size / 2f,
                            viewportStartOffset = centeredLayoutInfo.viewportStartOffset,
                            viewportEndOffset = centeredLayoutInfo.viewportEndOffset,
                        ),
                    )
                }
            }
            val placedOffsets = listState.layoutInfo.visibleItemsInfo
                .associate { item -> item.index to item.offset }
            motion.place(
                previousVisualOffsets = previousVisualOffsets,
                placedOffsets = placedOffsets,
                fallbackTranslation = lyricActualPlacementTranslation(
                    previousTranslationPx = placementTranslation,
                    previousTargetOffsetPx = readyTarget?.offset,
                    placedTargetOffsetPx = placedOffsets[currentIndex],
                    offscreenTranslationPx = requestedTranslation,
                ),
                fallbackVelocity = placementVelocity,
                animate = animateCentering,
            )
            placementCommitted = true
        } finally {
            scrollInCode.value = false
        }
        if (!placementCommitted) return@LaunchedEffect
        positioned = true
        lastFocusIndex = currentIndex
        if (animateCentering) {
            motion.settle(centeringSpringStiffness, visibleRowOrder, cascade = true)
            retainedTravelPx = 0f
        }
    }

    val blurEnabled = isPlaying && settings.advancedMaterial && !isUserBrowsing

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { viewportHeightPx = it.height }
            .then(browsingModifier),
    ) {

        val listContentPadding = remember(density, horizontalInset, centered, maxWidth) {
            val sideInset = horizontalInset
                ?: if (centered) LyricsInnerPadding else maxWidth * (1f - CoverSizeFraction) / 2f
            object : PaddingValues {
                override fun calculateLeftPadding(layoutDirection: LayoutDirection) = sideInset
                override fun calculateRightPadding(layoutDirection: LayoutDirection) = sideInset
                override fun calculateTopPadding() = verticalPadding()
                override fun calculateBottomPadding() = verticalPadding()

                private fun verticalPadding() = with(density) {
                    (viewportHeightPx / 2 + keepAliveZonePx + retainedTravelPx.roundToInt()).toDp()
                }
            }
        }

        if (lines.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "暂无歌词",
                    color = PlayerPagePalette.primary.copy(alpha = 0.6f),
                    fontSize = 17.sp,
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            val edgeFade = Brush.verticalGradient(
                0f to Color.Transparent,
                0.14f to Color.Black,
                0.86f to Color.Black,
                1f to Color.Transparent,
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clipToBounds()
                    .graphicsLayer {
                        compositingStrategy = CompositingStrategy.Offscreen
                        alpha = revealAlpha.value
                    }
                    .drawWithContent {
                        drawContent()
                        drawRect(brush = edgeFade, blendMode = BlendMode.DstIn)
                    },
            ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()

                    .lyricRetentionLayout { keepAliveZonePx + retainedTravelPx.roundToInt() },
                contentPadding = listContentPadding,
                horizontalAlignment = if (centered) {
                    Alignment.CenterHorizontally
                } else {
                    Alignment.Start
                },
            ) {
                items(lines.size, key = { i -> "${lines[i].timeMs}_$i" }) { i ->
                    LyricRow(
                        line = lines[i],
                        distance = abs(i - currentIndex),
                        isCurrent = i == currentIndex,
                        showTranslation = showTranslation,
                        centered = centered,
                        baseFontSize = baseFontSize,
                        blurEnabled = blurEnabled,
                        shift = { motion.offset(i) },
                        wordByWord = hasWordLyrics,
                        wordPosition = { wordClock.floatValue },
                        onSeek = { time ->
                            isUserBrowsing = false
                            onSeek(time)
                        },
                        onDismiss = onDismiss,
                    )
                }
            }
            }
        }
    }
}

@Composable
private fun LyricRow(
    line: LyricLine,
    distance: Int,
    isCurrent: Boolean,
    showTranslation: Boolean,
    centered: Boolean,
    baseFontSize: Float,
    blurEnabled: Boolean,
    shift: () -> Float,
    wordByWord: Boolean,
    wordPosition: () -> Float,
    onSeek: (Long) -> Unit,
    onDismiss: (() -> Unit)?,
) {
    val weightSettings by MusicLibrary.settings.collectAsState()
    val secondary = if (weightSettings.showLyricRoman && line.roman.isNotBlank()) {
        line.roman
    } else {
        line.translation
    }
    val hasTranslation = showTranslation && secondary.isNotBlank()

    val targetAlpha = if (isCurrent) 1f else when (distance) {
        1 -> 0.58f
        2 -> 0.44f
        else -> 0.30f
    }
    val alpha by animateFloatAsState(
        targetValue = targetAlpha,
        animationSpec = tween(durationMillis = 240, easing = LinearOutSlowInEasing),
        label = "lyricRowAlpha",
    )
    val blurDp by animateDpAsState(
        targetValue = if (!blurEnabled || isCurrent) {
            0.dp
        } else {
            (distance * 1.6f).coerceAtMost(5.5f).dp
        },
        animationSpec = tween(durationMillis = 300, easing = LinearOutSlowInEasing),
        label = "lyricRowBlur",
    )

    val fontSize = baseFontSize.sp
    val translationSize = (baseFontSize * 0.81f).sp
    val mainLineHeight = (baseFontSize * 1.43f).sp
    val translationLineHeight = (baseFontSize * 1.14f).sp
    val baseWeight = weightSettings.lyricFontWeight
    val fontWeight = FontWeight(baseWeight)
    val translationWeight = FontWeight((baseWeight - 100).coerceAtLeast(300))

    val alignFraction = animateFloatAsState(
        targetValue = if (centered) 1f else 0f,
        animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
        label = "lyricAlignFraction",
    )
    var mainLayout by remember(line.text) { mutableStateOf<TextLayoutResult?>(null) }
    var secondaryLayout by remember(secondary) { mutableStateOf<TextLayoutResult?>(null) }

    Column(
        modifier = Modifier
            .fillMaxWidth()

            .graphicsLayer { translationY = shift() }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                if (isCurrent) onDismiss?.invoke() else onSeek(line.timeMs)
            }
            .padding(vertical = 12.dp)
            .then(if (blurEnabled) Modifier.blur(blurDp) else Modifier),
    ) {
        if (line.text.isNotBlank()) {
            if (wordByWord && isCurrent && line.words.isNotEmpty() && mainLayout != null) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = line.text,
                        modifier = Modifier
                            .fillMaxWidth()
                            .animatedTextAlignment(mainLayout, alignFraction),
                        color = PlayerPagePalette.primary.copy(alpha = alpha * 0.55f),
                        fontSize = fontSize,
                        fontWeight = fontWeight,
                        textAlign = TextAlign.Start,
                        lineHeight = mainLineHeight,
                        onTextLayout = { mainLayout = it },
                    )
                    WordRevealCanvas(
                        layout = mainLayout,
                        words = line.words,
                        position = wordPosition,
                        color = PlayerPagePalette.primary,
                        rowAlpha = alpha,
                        alignFraction = alignFraction,
                        fontSizePx = with(LocalDensity.current) { fontSize.toPx() },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            } else {
                Text(
                    text = line.text,
                    modifier = Modifier
                        .fillMaxWidth()
                        .animatedTextAlignment(mainLayout, alignFraction),
                    color = PlayerPagePalette.primary.copy(alpha = alpha),
                    fontSize = fontSize,
                    fontWeight = fontWeight,
                    textAlign = TextAlign.Start,
                    lineHeight = mainLineHeight,
                    onTextLayout = { mainLayout = it },
                )
            }
        } else {
            Spacer(Modifier.height(10.dp))
        }
        AnimatedVisibility(
            visible = hasTranslation && line.text.isNotBlank(),
            enter = fadeIn(tween(220, easing = FastOutSlowInEasing)) +
                expandVertically(
                    animationSpec = tween(260, easing = FastOutSlowInEasing),
                    expandFrom = Alignment.Top,
                ),
            exit = fadeOut(tween(160, easing = LinearOutSlowInEasing)) +
                shrinkVertically(
                    animationSpec = tween(220, easing = FastOutSlowInEasing),
                    shrinkTowards = Alignment.Top,
                ),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = secondary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .animatedTextAlignment(secondaryLayout, alignFraction),
                    color = PlayerPagePalette.primary.copy(alpha = alpha * 0.78f),
                    fontSize = translationSize,
                    fontWeight = translationWeight,
                    textAlign = TextAlign.Start,
                    lineHeight = translationLineHeight,
                    onTextLayout = { secondaryLayout = it },
                )
            }
        }
    }
}

// ----------------------------------------------------------------------------
// 逐字歌词：与 Melox 一致 —— 整行预先栅格化一次，再按字切片绘制，
// 每个字有独立的「上抬 + 缩放脉冲」，最后用水平渐变蒙版扫过，避免硬裁剪的一卡一卡。
// ----------------------------------------------------------------------------

private class WordRaster(val image: ImageBitmap, val padding: Int)

private fun prepareWordRaster(
    layout: TextLayoutResult,
    color: Color,
    density: Density,
    layoutDirection: LayoutDirection,
): WordRaster? {
    val lineHeight = (0 until layout.lineCount).maxOfOrNull {
        layout.getLineBottom(it) - layout.getLineTop(it)
    } ?: layout.size.height.toFloat()
    val padding = ceil(lineHeight * 0.12f + 2f).toInt()
    val width = layout.size.width + padding * 2
    val height = layout.size.height + padding * 2
    if (width <= 0 || height <= 0 || width > 4096 || height > 4096) return null
    val image = ImageBitmap(width, height)
    CanvasDrawScope().draw(density, layoutDirection, GraphicsCanvas(image), Size(width.toFloat(), height.toFloat())) {
        drawText(layout, color = color, topLeft = Offset(padding.toFloat(), padding.toFloat()), shadow = Shadow.None)
    }
    return WordRaster(image, padding)
}

@Composable
private fun WordRevealCanvas(
    layout: TextLayoutResult?,
    words: List<LyricWord>,
    position: () -> Float,
    color: Color,
    rowAlpha: Float,
    alignFraction: androidx.compose.runtime.State<Float>,
    fontSizePx: Float,
    modifier: Modifier = Modifier,
) {
    if (layout == null || layout.lineCount == 0) return
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val raster = remember(layout, color, density, layoutDirection) {
        prepareWordRaster(layout, color, density, layoutDirection)
    }
    val heightDp = with(density) { layout.size.height.toDp() }
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(heightDp),
    ) {
        drawWordReveal(
            layout = layout,
            raster = raster,
            words = words,
            positionMs = position(),
            color = color,
            rowAlpha = rowAlpha,
            alignFraction = alignFraction.value,
            fontSizePx = fontSizePx,
        )
    }
}

private fun DrawScope.drawWordReveal(
    layout: TextLayoutResult,
    raster: WordRaster?,
    words: List<LyricWord>,
    positionMs: Float,
    color: Color,
    rowAlpha: Float,
    alignFraction: Float,
    fontSizePx: Float,
) {
    val textLength = layout.getLineEnd(layout.lineCount - 1, visibleEnd = true).coerceAtLeast(0)
    if (textLength <= 0 || words.isEmpty() || size.width <= 0f) return

    val effectScale = (fontSizePx / 72f).coerceAtLeast(0f)
    val fadeWidthPx = fontSizePx.coerceIn(1f, 36f)

    // 已唱进度换算成「浮点字数」，与播放时钟同步推进。
    var revealed = 0f
    for (word in words) {
        val chars = (word.text.length + if (word.hasTrailingSpace) 1 else 0).toFloat()
        if (chars <= 0f) continue
        when {
            positionMs >= word.endTimeMs -> revealed += chars
            positionMs > word.startTimeMs -> {
                val duration = (word.endTimeMs - word.startTimeMs).toFloat()
                revealed += if (duration <= 0f) chars else chars * ((positionMs - word.startTimeMs) / duration)
                break
            }
            else -> break
        }
    }
    if (revealed <= 0f) return

    val wordOfChar = IntArray(textLength) { -1 }
    val indexInWord = IntArray(textLength)
    var cursor = 0
    words.forEachIndexed { index, word ->
        val count = word.text.length + if (word.hasTrailingSpace) 1 else 0
        for (offset in 0 until count) {
            val at = cursor + offset
            if (at in 0 until textLength) {
                wordOfChar[at] = index
                indexInWord[at] = offset
            }
        }
        cursor += count
    }

    val lastChar = minOf(textLength - 1, ceil(revealed).toInt())
    var line = -1
    val lineTop = FloatArray(layout.lineCount)
    val lineBottom = FloatArray(layout.lineCount)
    val lineLeft = FloatArray(layout.lineCount) { Float.MAX_VALUE }
    val lineRight = FloatArray(layout.lineCount) { -Float.MAX_VALUE }
    val lineRevealed = FloatArray(layout.lineCount)
    val lineChars = IntArray(layout.lineCount)
    for (index in 0..lastChar) {
        val charLine = layout.getLineForOffset(index)
        if (charLine != line) {
            line = charLine
            lineTop[charLine] = layout.getLineTop(charLine)
            lineBottom[charLine] = layout.getLineBottom(charLine)
        }
        val visibleEnd = layout.getLineEnd(charLine, visibleEnd = true)
        val left = layout.getHorizontalPosition(index, true)
        val right = if (index + 1 <= visibleEnd && index + 1 <= lastChar) {
            layout.getHorizontalPosition(index + 1, true)
        } else {
            layout.getLineRight(charLine)
        }
        if (left < lineLeft[charLine]) lineLeft[charLine] = left
        if (right > lineRight[charLine]) lineRight[charLine] = right
        lineRevealed[charLine] += (revealed - index).coerceIn(0f, 1f)
        lineChars[charLine]++
    }

    val textWidth = layout.size.width.toFloat().coerceAtLeast(1f)
    val pad = 16f
    drawIntoCanvas { canvas ->
        canvas.saveLayer(
            Rect(0f, -pad, textWidth, layout.size.height.toFloat() + pad),
            Paint(),
        )
        if (raster == null) {
            // 极端尺寸（栅格化失败）时退回按行裁剪，至少保持连续。
            clipRect(0f, 0f, lineRight[line].coerceAtLeast(0f), layout.size.height.toFloat()) {
                drawText(
                    textLayoutResult = layout,
                    color = color.copy(alpha = color.alpha * rowAlpha),
                    topLeft = Offset.Zero,
                    shadow = Shadow.None,
                )
            }
        } else {
            for (index in 0..lastChar) {
                val charLine = layout.getLineForOffset(index)
                val wordIndex = wordOfChar[index]
                val startTime: Long
                val endTime: Long
                val charInWord: Int
                val wordChars: Int
                if (wordIndex >= 0) {
                    val word = words[wordIndex]
                    startTime = word.startTimeMs
                    endTime = word.endTimeMs
                    charInWord = indexInWord[index]
                    wordChars = word.text.length + if (word.hasTrailingSpace) 1 else 0
                } else {
                    startTime = 0L
                    endTime = 0L
                    charInWord = 0
                    wordChars = 1
                }
                val sung = revealed >= index + 1
                val lift = if (sung || startTime <= 0L) {
                    -LyricFloatMaxOffsetPx * effectScale
                } else {
                    lyricCharacterFloatOffset(positionMs, startTime, endTime, charInWord, wordChars) * effectScale
                }
                val pulseProgress = if (wordIndex >= 0) {
                    characterProgress(positionMs.toLong(), startTime, endTime, charInWord, wordChars)
                } else {
                    0f
                }
                val scaleValue = 1f + (wordMotion(pulseProgress, endTime - startTime).scale - 1f)

                val lineWidth = (lineRight[charLine] - lineLeft[charLine]).coerceAtLeast(0f)
                val alignOffset = ((textWidth - lineWidth) / 2f - lineLeft[charLine]) * alignFraction
                val visibleEnd = layout.getLineEnd(charLine, visibleEnd = true)
                val left = layout.getHorizontalPosition(index, true)
                val right = if (index + 1 <= visibleEnd && index + 1 <= lastChar) {
                    layout.getHorizontalPosition(index + 1, true)
                } else {
                    layout.getLineRight(charLine)
                }
                val top = lineTop[charLine]
                val bottom = lineBottom[charLine]

                val srcLeft = floor(left).toInt() + raster.padding
                val srcRight = ceil(right).toInt() + raster.padding
                val srcTop = floor(top).toInt() + raster.padding
                val srcBottom = ceil(bottom).toInt() + raster.padding
                if (srcRight <= srcLeft || srcBottom <= srcTop) continue
                val safeLeft = srcLeft.coerceIn(0, raster.image.width)
                val safeRight = srcRight.coerceIn(safeLeft, raster.image.width)
                val safeTop = srcTop.coerceIn(0, raster.image.height)
                val safeBottom = srcBottom.coerceIn(safeTop, raster.image.height)
                if (safeRight <= safeLeft || safeBottom <= safeTop) continue

                val dstX = (safeLeft - raster.padding) + alignOffset
                val dstY = (safeTop - raster.padding) + lift
                val pivot = Offset(dstX + (safeRight - safeLeft) / 2f, dstY + (safeBottom - safeTop) / 2f)
                withTransform({
                    if (scaleValue != 1f) scale(scaleValue, scaleValue, pivot)
                }) {
                    drawImage(
                        image = raster.image,
                        srcOffset = IntOffset(safeLeft, safeTop),
                        srcSize = IntSize(safeRight - safeLeft, safeBottom - safeTop),
                        dstOffset = IntOffset(dstX.roundToInt(), dstY.roundToInt()),
                        dstSize = IntSize(safeRight - safeLeft, safeBottom - safeTop),
                        alpha = rowAlpha,
                        filterQuality = FilterQuality.Low,
                    )
                }
            }
        }

        // 横向渐变蒙版：把当前行的着色边界做成渐隐带，而不是硬切一刀。
        for (index in 0 until layout.lineCount) {
            if (lineChars[index] <= 0) continue
            val progress = lineRevealed[index] / lineChars[index]
            if (progress >= 1f) continue
            val width = (lineRight[index] - lineLeft[index]).coerceAtLeast(0f)
            if (width <= 0f) continue
            val lineWidth = width
            val alignOffset = ((textWidth - lineWidth) / 2f - lineLeft[index]) * alignFraction
            val distance = lineLeft[index] + width * progress.coerceIn(0f, 1f)
            val fadeWidth = fadeWidthPx.coerceIn(0f, width)
            val end = (width + fadeWidth) * ((distance - lineLeft[index]) / width).coerceIn(0f, 1f)
            val fadeStart = lineLeft[index] + (end - fadeWidth).coerceIn(0f, width) + alignOffset
            val fadeEnd = lineLeft[index] + end.coerceIn(0f, width) + alignOffset
            drawRect(
                brush = Brush.horizontalGradient(
                    0f to Color.White,
                    1f to Color.White.copy(alpha = 0f),
                    startX = fadeStart,
                    endX = if (fadeEnd > fadeStart) fadeEnd else fadeStart + 1f,
                ),
                topLeft = Offset(0f, lineTop[index]),
                size = Size(textWidth, (lineBottom[index] - lineTop[index]).coerceAtLeast(1f)),
                blendMode = BlendMode.DstIn,
            )
        }
        canvas.restore()
    }
}

private const val LyricFloatMaxOffsetPx = 4f

private fun characterProgress(
    positionMs: Long,
    wordStartTimeMs: Long,
    wordEndTimeMs: Long,
    characterIndex: Int,
    characterCount: Int,
): Float {
    val duration = characterPulseDuration(wordEndTimeMs - wordStartTimeMs, characterCount)
    if (duration <= 0f) return if (positionMs >= wordStartTimeMs) 1f else 0f
    val start = characterPulseStart(wordStartTimeMs, wordEndTimeMs, characterIndex, characterCount, duration)
    return ((positionMs - start) / duration).coerceIn(0f, 1f)
}

private fun characterPulseDuration(wordDurationMs: Long, characterCount: Int): Float {
    val windowFraction = if (characterCount <= 10) 0.68f else 4f / (characterCount + 3)
    return wordDurationMs.coerceAtLeast(0L) * windowFraction
}

private fun characterPulseStart(
    wordStartTimeMs: Long,
    wordEndTimeMs: Long,
    characterIndex: Int,
    characterCount: Int,
    duration: Float,
): Float {
    val boundedCharacterCount = characterCount.coerceAtLeast(1)
    val characterRatio = if (boundedCharacterCount > 1) {
        characterIndex.coerceIn(0, boundedCharacterCount - 1).toFloat() /
            (boundedCharacterCount - 1)
    } else {
        0.5f
    }
    val latestStartTimeMs = wordEndTimeMs - duration
    return wordStartTimeMs + (latestStartTimeMs - wordStartTimeMs) * characterRatio
}

/** 逐字上抬：唱到该字时从下往上浮 4px 并停住（与 Melox 的 lyricCharacterFloatOffset 一致）。 */
private fun lyricCharacterFloatOffset(
    positionMs: Float,
    startTimeMs: Long,
    endTimeMs: Long,
    characterIndex: Int,
    characterCount: Int,
): Float {
    val count = characterCount.coerceAtLeast(1)
    val duration = (endTimeMs - startTimeMs).coerceAtLeast(1L).toFloat()
    val window = duration * (2f / (count + 1)).coerceAtMost(1f)
    val ratio = if (count == 1) 0f else characterIndex.coerceIn(0, count - 1).toFloat() / (count - 1)
    val start = startTimeMs + (duration - window) * ratio
    val progress = ((positionMs - start) / window).coerceIn(0f, 1f)
    val eased = (1f - cos(progress * Math.PI).toFloat()) / 2f
    return -LyricFloatMaxOffsetPx * eased
}

private data class WordMotion(val scale: Float)

/** 与 Melox 的 wordMotion 一致：一次「缩放脉冲」，时长越短幅度越小。 */
private fun wordMotion(progress: Float, durationMs: Long): WordMotion {
    val bounded = progress.coerceIn(0f, 1f)
    val intensity = lyricPulseIntensity(durationMs)
    val pulse = sin(bounded * Math.PI).toFloat().let { it * it }
    return WordMotion(scale = 1f + (0.06f + 0.06f * intensity) * pulse)
}

private fun lyricPulseIntensity(durationMs: Long): Float {
    val durationRatio = ((durationMs - 1_000L) / 2_000f).coerceIn(0f, 1f)
    return durationRatio * durationRatio * (3f - 2f * durationRatio)
}

private fun Modifier.animatedTextAlignment(
    layout: TextLayoutResult?,
    progress: androidx.compose.runtime.State<Float>,
): Modifier = drawWithContent {
    if (layout == null || layout.lineCount == 0) {
        drawContent()
    } else {
        repeat(layout.lineCount) { lineIndex ->
            val lineLeft = layout.getLineLeft(lineIndex)
            val lineRight = layout.getLineRight(lineIndex)
            val lineWidth = lineRight - lineLeft
            val offset = ((size.width - lineWidth) / 2f - lineLeft) * progress.value
            withTransform({ translate(left = offset) }) {
                clipRect(
                    left = -size.width,
                    top = layout.getLineTop(lineIndex),
                    right = size.width * 2f,
                    bottom = layout.getLineBottom(lineIndex),
                ) {
                    this@drawWithContent.drawContent()
                }
            }
        }
    }
}

