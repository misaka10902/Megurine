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
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.platform.LocalContext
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
        // 逐字时钟按帧间隔单调推进（与 Melox 的 LyricPlaybackClock 同思路）：
        // 播放器每 400ms 的采样只用于发现「seek/切歌」这种大跳变，
        // 其余时间不做比例拉扯，否则采样噪声会让整个行一直前后微抖。
        var clock = PlaybackController.state.value.positionMs.toFloat()
        var lastFrame = 0L
        while (true) {
            withFrameMillis { frame ->
                val snapshot = PlaybackController.state.value
                if (!snapshot.isPlaying) {
                    clock = snapshot.positionMs.toFloat()
                    lastFrame = frame
                    wordClock.floatValue = clock
                    return@withFrameMillis
                }
                val speed = MusicLibrary.settings.value.playbackSpeed
                    .takeIf { it.isFinite() && it > 0f } ?: 1f
                val sampled = snapshot.positionMs + (SystemClock.elapsedRealtime() -
                    snapshot.positionUpdateElapsedRealtimeMs).coerceIn(0L, 1_200L) * speed
                val first = lastFrame == 0L
                clock = if (first) {
                    sampled
                } else {
                    val advanced = clock + (frame - lastFrame).coerceIn(0L, 80L) * speed
                    val gap = sampled - advanced
                    if (abs(gap) > WORD_CLOCK_RESYNC_MS) {
                        sampled
                    } else {
                        // 极小比例纠偏：既跟得上长时漂移，又不会每帧来回晃。
                        advanced + gap * 0.01f
                    }
                }
                lastFrame = frame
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

    // 后台播放很久再回前台：位置已经跳出去很远，而 LazyColumn 还停在离开时的
    // 滚动位置与留白上（视口里只剩 padding），看起来就是一片空白。
    // 回到前台强制无动画重新落位一次，不等动画、也不做逐行过渡。
    val lifecycleOwner = LocalContext.current as? androidx.lifecycle.LifecycleOwner
    var resumeTick by remember { mutableIntStateOf(0) }
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) resumeTick++
        }
        lifecycleOwner?.lifecycle?.addObserver(observer)
        onDispose { lifecycleOwner?.lifecycle?.removeObserver(observer) }
    }
    var appliedResumeTick by remember { mutableIntStateOf(0) }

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

    LaunchedEffect(currentIndex, lines, followResumeKey, resumeTick) {
        if (currentIndex !in lines.indices || viewportHeightPx == 0) return@LaunchedEffect
        val instantReanchor = resumeTick != appliedResumeTick
        appliedResumeTick = resumeTick
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.isNotEmpty() }.first { it }
        if (isManualScrolling) {
            snapshotFlow { isManualScrolling }.first { !it }
        }
        if (browsingState.value && !instantReanchor) {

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

        if (instantReanchor) {
            // 回前台：丢掉旧留白与旧位移，直接落到当前行，后面统一走 scrollToItem 的落位路径。
            retainedTravelPx = 0f
            isUserBrowsing = false
            if (positioned && revealAlpha.value < 1f) revealAlpha.snapTo(1f)
        } else if (listState.layoutInfo.visibleItemsInfo.none { it.index == currentIndex }) {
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
            animateCentering = positioned && !instantReanchor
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
                    // 这层只负责测量与占位：真正绘制全部由下面的 Canvas 一次完成，
                    // 叠两层同文本会在上抬时出现重影。
                    Text(
                        text = line.text,
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer { this.alpha = 0f },
                        color = PlayerPagePalette.primary,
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
// 逐字歌词：照 Melox —— 整行只栅格化一次，再按字切片绘制。
// 全程只有这一层绘制源（不再叠一层未唱的 Text），所以字上抬时不会出现重影。
// 进度用「时间 → 行内像素距离」连续映射，字的揭示 / 上抬 / 缩放脉冲都由它驱动，
// 不再按字数累加，也就不会一次跳好几个字。
// ----------------------------------------------------------------------------

private const val LyricFloatMaxOffsetPx = 4f

/** 未唱部分的相对透明度（相对当前行 alpha），沿用原来的观感。 */
private const val LyricInactiveAlpha = 0.55f

private data class WordSpan(
    val startTimeMs: Long,
    val endTimeMs: Long,
    val startX: Float,
    val endX: Float,
) {
    fun xAt(positionMs: Float): Float {
        if (endTimeMs <= startTimeMs) return if (positionMs >= startTimeMs) endX else startX
        val p = ((positionMs - startTimeMs) / (endTimeMs - startTimeMs).toFloat()).coerceIn(0f, 1f)
        return startX + (endX - startX) * p
    }
}

private data class WordGlyph(
    val left: Float,
    val right: Float,
    val top: Float,
    val bottom: Float,
    val startTimeMs: Long,
    val endTimeMs: Long,
    val wordStartMs: Long,
    val wordEndMs: Long,
    val charIndex: Int,
    val charCount: Int,
    val scaleEnabled: Boolean,
    val pulseAmplitude: Float,
)

private class WordLine(
    val left: Float,
    val right: Float,
    val top: Float,
    val bottom: Float,
    val spans: List<WordSpan>,
    val glyphs: List<WordGlyph>,
) {
    fun distanceAt(positionMs: Float): Float {
        if (spans.isEmpty()) return left
        if (positionMs <= spans.first().startTimeMs) return spans.first().startX
        if (positionMs >= spans.last().endTimeMs) return spans.last().endX
        var low = 0
        var high = spans.lastIndex
        while (low <= high) {
            val middle = (low + high) ushr 1
            val span = spans[middle]
            when {
                positionMs < span.startTimeMs -> high = middle - 1
                positionMs >= span.endTimeMs -> low = middle + 1
                else -> return span.xAt(positionMs)
            }
        }
        return spans[low.coerceIn(0, spans.lastIndex)].startX
    }
}

private class WordRaster(val image: ImageBitmap, val padding: Int) {

    fun slice(left: Float, top: Float, right: Float, bottom: Float): LyricRasterSlice? {
        val start = (left + padding).roundToInt().coerceIn(0, image.width)
        val end = (right + padding).roundToInt().coerceIn(start, image.width)
        val sliceTop = (top + padding).roundToInt().coerceIn(0, image.height)
        val sliceBottom = (bottom + padding).roundToInt().coerceIn(sliceTop, image.height)
        if (end <= start || sliceBottom <= sliceTop) return null
        return LyricRasterSlice(IntOffset(start, sliceTop), IntSize(end - start, sliceBottom - sliceTop))
    }

    /** 浮点平移绘制：整像素取整会让上抬变成一格一格的阶梯（看起来就是抖）。 */
    fun draw(scope: DrawScope, x: Float, y: Float, slice: LyricRasterSlice, alpha: Float) {
        with(scope) {
            // drawImage 会把 slice 直接贴到当前平移原点，原点就是目标位置；
            // 再叠加 slice.offset 会把自己的坐标多平移一遍（逐字时字距翻倍、整行时整行右移）。
            translate(x, y) {
                drawImage(
                    image = image,
                    srcOffset = slice.offset,
                    srcSize = slice.size,
                    dstSize = slice.size,
                    alpha = alpha,
                    filterQuality = FilterQuality.Low,
                )
            }
        }
    }
}

private data class LyricRasterSlice(val offset: IntOffset, val size: IntSize)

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

/** 把一行逐字歌词整理成「时间 → 行内像素距离」的连续映射。 */
private fun prepareWordLines(layout: TextLayoutResult, words: List<LyricWord>): List<WordLine> {
    if (words.isEmpty() || layout.lineCount == 0) return emptyList()
    val lineCount = layout.lineCount
    val textLength = layout.getLineEnd(lineCount - 1, visibleEnd = true).coerceAtLeast(0)
    if (textLength <= 0) return emptyList()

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

    val scaleByWord = BooleanArray(words.size)
    words.forEachIndexed { index, word ->
        val duration = word.endTimeMs - word.startTimeMs
        scaleByWord[index] = duration >= 1_000L && lyricWordIsAnimated(
            word.text,
            duration,
            word.text.length.coerceAtLeast(1),
        )
    }

    val lineTops = FloatArray(lineCount) { layout.getLineTop(it) }
    val lineBottoms = FloatArray(lineCount) { layout.getLineBottom(it) }
    val glyphsByLine = Array(lineCount) { ArrayList<WordGlyph>() }
    val spansByLine = Array(lineCount) { ArrayList<WordSpan>() }

    for (index in 0 until textLength) {
        val line = layout.getLineForOffset(index)
        val visibleEnd = layout.getLineEnd(line, visibleEnd = true)
        val left = layout.getHorizontalPosition(index, true)
        // 软换行处 index + 1 已经属于下一行，取到的坐标会退回到下一行行首，
        // 若直接当右边界会把该行最后一个字算成零宽、整字在逐字路径里被丢弃（吞字）。
        val lineRight = layout.getLineRight(line)
        val nextOnSameLine = index + 1 <= visibleEnd && layout.getLineForOffset(index + 1) == line
        val right = if (nextOnSameLine) {
            layout.getHorizontalPosition(index + 1, true).takeIf { it > left } ?: lineRight
        } else {
            lineRight
        }
        if (right <= left) continue

        val wordIndex = wordOfChar[index]
        val word = words.getOrNull(wordIndex)
        val charInWord = if (word != null) indexInWord[index] else 0
        val charCount = if (word != null) {
            (word.text.length + if (word.hasTrailingSpace) 1 else 0).coerceAtLeast(1)
        } else {
            1
        }
        val startTime: Long
        val endTime: Long
        if (word != null) {
            val duration = (word.endTimeMs - word.startTimeMs).coerceAtLeast(0L)
            startTime = word.startTimeMs + duration * charInWord / charCount
            endTime = word.startTimeMs + duration * (charInWord + 1) / charCount
        } else {
            startTime = 0L
            endTime = 0L
        }
        val wordDuration = if (word != null) {
            (word.endTimeMs - word.startTimeMs).coerceAtLeast(0L)
        } else {
            0L
        }
        val scaleEnabled = wordIndex >= 0 && scaleByWord[wordIndex]
        glyphsByLine[line] += WordGlyph(
            left = left,
            right = right,
            top = lineTops[line],
            bottom = lineBottoms[line],
            startTimeMs = startTime,
            endTimeMs = endTime,
            wordStartMs = word?.startTimeMs ?: 0L,
            wordEndMs = word?.endTimeMs ?: 0L,
            charIndex = charInWord,
            charCount = charCount,
            scaleEnabled = scaleEnabled,
            pulseAmplitude = if (scaleEnabled) 0.06f + 0.06f * lyricPulseIntensity(wordDuration) else 0f,
        )
        spansByLine[line] += WordSpan(startTime, endTime, left, right)
    }

    return (0 until lineCount).mapNotNull { line ->
        val glyphs = glyphsByLine[line]
        val spans = spansByLine[line]
        if (glyphs.isEmpty() || spans.isEmpty()) return@mapNotNull null
        WordLine(
            left = glyphs.minOf { it.left },
            right = glyphs.maxOf { it.right },
            top = lineTops[line],
            bottom = lineBottoms[line],
            spans = spans,
            glyphs = glyphs,
        )
    }
}

/** 与 Melox 的 lyricWordEffects 一致：只有中文或每字超过 200ms 才启用缩放脉冲。 */
private fun lyricWordIsAnimated(text: String, durationMs: Long, charCount: Int): Boolean {
    if (durationMs < 1_000L) return false
    val visible = text.filterNot { it.isWhitespace() || it.code.isPunctuationCode() }
    if (visible.isEmpty()) return false
    val cjk = visible.all {
        it.code in 0x3400..0x4DBF || it.code in 0x4E00..0x9FFF ||
            it.code in 0xF900..0xFAFF || it.code in 0x20000..0x323AF
    }
    return cjk || durationMs.toDouble() / charCount.coerceAtLeast(1) > 200.0
}

private fun Int.isPunctuationCode(): Boolean = when (Character.getType(this)) {
    Character.CONNECTOR_PUNCTUATION.toInt(), Character.DASH_PUNCTUATION.toInt(),
    Character.START_PUNCTUATION.toInt(), Character.END_PUNCTUATION.toInt(),
    Character.INITIAL_QUOTE_PUNCTUATION.toInt(), Character.FINAL_QUOTE_PUNCTUATION.toInt(),
    Character.OTHER_PUNCTUATION.toInt() -> true
    else -> false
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
    val lines = remember(layout, words) { prepareWordLines(layout, words) }
    val heightDp = with(density) { layout.size.height.toDp() }
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(heightDp),
    ) {
        drawWordReveal(
            layout = layout,
            lines = lines,
            raster = raster,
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
    lines: List<WordLine>,
    raster: WordRaster?,
    positionMs: Float,
    color: Color,
    rowAlpha: Float,
    alignFraction: Float,
    fontSizePx: Float,
) {
    if (lines.isEmpty() || size.width <= 0f) return
    val effectScale = (fontSizePx / 72f).coerceAtLeast(0f)
    val fadeWidthPx = fontSizePx.coerceIn(1f, 36f)
    val activeAlpha = rowAlpha
    val inactiveAlpha = rowAlpha * LyricInactiveAlpha
    val canvasWidth = size.width

    for (line in lines) {
        val lineWidth = (line.right - line.left).coerceAtLeast(1f)
        val alignOffset = ((canvasWidth - lineWidth) / 2f - line.left) * alignFraction
        val distance = line.distanceAt(positionMs)
        val fade = lyricFadeBounds(line.left, line.right, distance, fadeWidthPx)

        withTransform({ translate(left = alignOffset) }) {
            val raisedY = -LyricFloatMaxOffsetPx * effectScale
            if (raster == null) {
                // 栅格化失败（超大尺寸）时退回按行裁剪，至少保持行内连续。
                val right = fade.endX.coerceIn(line.left, line.right)
                if (right > line.left) {
                    clipRect(0f, 0f, right, layout.size.height.toFloat()) {
                        drawText(
                            textLayoutResult = layout,
                            color = color.copy(alpha = activeAlpha),
                            topLeft = Offset.Zero,
                            shadow = Shadow.None,
                        )
                    }
                }
                return@withTransform
            }
            if (fade.endX <= line.left) {
                // 整行还没开始：原位、未唱透明度，不需要渐变蒙版。
                raster.slice(line.left, line.top, line.right, line.bottom)?.let { slice ->
                    raster.draw(this, line.left, line.top, slice, inactiveAlpha)
                }
                return@withTransform
            }
            if (fade.startX >= line.right) {
                // 整行已经唱完：一次画完整行，统一上抬。
                raster.slice(line.left, line.top, line.right, line.bottom)?.let { slice ->
                    raster.draw(this, line.left, line.top + raisedY, slice, activeAlpha)
                }
                return@withTransform
            }
            val layerTop = line.top + raisedY - raster.padding
            val layerBottom = line.bottom + raster.padding
            drawIntoCanvas { canvas ->
                canvas.saveLayer(Rect(0f, layerTop, canvasWidth, layerBottom), Paint())
                for (glyph in line.glyphs) {
                    val reveal = lyricGlyphRevealProgress(glyph.left, glyph.right, fade)
                    val lift = lyricRevealFloatOffset(reveal) * effectScale
                    val glyphScale = if (glyph.scaleEnabled && glyph.pulseAmplitude > 0f &&
                        reveal > 0f && reveal < 1f
                    ) {
                        1f + glyph.pulseAmplitude * glyphPulse(positionMs, glyph)
                    } else {
                        1f
                    }
                    val slice = raster.slice(glyph.left, glyph.top, glyph.right, glyph.bottom) ?: continue
                    withTransform(
                        {
                            if (glyphScale != 1f) {
                                scale(
                                    glyphScale,
                                    glyphScale,
                                    Offset(
                                        glyph.left + (glyph.right - glyph.left) / 2f,
                                        glyph.top + lift + (glyph.bottom - glyph.top) / 2f,
                                    ),
                                )
                            }
                        },
                    ) {
                        raster.draw(this, glyph.left, glyph.top + lift, slice, 1f)
                    }
                }
                // 水平渐变蒙版：左（已唱）到右（未唱）连续过渡，边界不再是硬切。
                drawRect(
                    brush = inlineFadeBrush(fade, activeAlpha, inactiveAlpha, canvasWidth),
                    topLeft = Offset(0f, layerTop),
                    size = Size(canvasWidth, layerBottom - layerTop),
                    blendMode = BlendMode.DstIn,
                )
                canvas.restore()
            }
        }
    }
}

private fun inlineFadeBrush(
    fade: LyricFadeBounds,
    activeAlpha: Float,
    inactiveAlpha: Float,
    canvasWidth: Float,
): Brush {
    val width = canvasWidth.coerceAtLeast(1f)
    val startStop = (fade.startX / width).coerceIn(0f, 1f)
    val endStop = (fade.endX / width).coerceIn(startStop, 1f)
    val active = Color.White.copy(alpha = activeAlpha.coerceIn(0f, 1f))
    val inactive = Color.White.copy(alpha = inactiveAlpha.coerceIn(0f, 1f))
    return Brush.horizontalGradient(
        0f to active,
        startStop to active,
        endStop to inactive,
        1f to inactive,
        startX = 0f,
        endX = width,
    )
}

/** 一个字的缩放脉冲值（0→1→0），与 Melox 的 PreparedLyricGlyphPulse 一致。 */
private fun glyphPulse(positionMs: Float, glyph: WordGlyph): Float {
    val duration = characterPulseDuration(glyph.wordEndMs - glyph.wordStartMs, glyph.charCount)
    if (duration <= 0f) return if (positionMs >= glyph.wordStartMs) 1f else 0f
    val start = characterPulseStart(
        glyph.wordStartMs,
        glyph.wordEndMs,
        glyph.charIndex,
        glyph.charCount,
        duration,
    )
    val progress = ((positionMs - start) / duration).coerceIn(0f, 1f)
    return sin(progress * Math.PI).toFloat().let { it * it }
}

private data class LyricFadeBounds(val startX: Float, val endX: Float)

/** 与 Melox 的 lyricFadeBounds 一致：不透明边界落在当前位置，尾部按 fadeWidth 展开。 */
private fun lyricFadeBounds(minX: Float, maxX: Float, pixelPosition: Float, fadeWidthPx: Float): LyricFadeBounds {
    val width = maxX - minX
    if (width <= 0f) return LyricFadeBounds(minX, minX)
    val fadeWidth = fadeWidthPx.coerceIn(0f, width)
    val progress = ((pixelPosition - minX) / width).coerceIn(0f, 1f)
    val end = (width + fadeWidth) * progress
    return LyricFadeBounds(
        minX + (end - fadeWidth).coerceIn(0f, width),
        minX + end.coerceIn(0f, width),
    )
}

/** 一个字的揭示进度：不透明边界越过字的右端才算完全揭示。 */
private fun lyricGlyphRevealProgress(left: Float, right: Float, fade: LyricFadeBounds): Float {
    val width = (right - left).coerceAtLeast(0f)
    val fadeWidth = (fade.endX - fade.startX).coerceAtLeast(0f)
    if (width + fadeWidth <= 0f) return if (fade.startX >= right) 1f else 0f
    return ((fade.endX - left) / (width + fadeWidth)).coerceIn(0f, 1f)
}

private fun lyricRevealFloatOffset(progress: Float): Float =
    -LyricFloatMaxOffsetPx * (1f - cos(progress.coerceIn(0f, 1f) * Math.PI).toFloat()) / 2f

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

