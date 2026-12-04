package moe.megurine.music.ui.player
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
import moe.megurine.music.music.MusicLibrary
import moe.megurine.music.music.PlaybackController
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import top.yukonga.miuix.kmp.basic.Text
import kotlin.math.abs
import kotlin.math.roundToInt

private val LyricsInnerPadding = 8.dp

/**
 * 歌词列表在视口上下额外保留的高度（Melox 同值 100dp）。
 *
 * 远处跳转靠「瞬移 + 逐行位移」完成：瞬移那一刻，原来屏幕上的行已经落到可见范围之外。
 * LazyColumn 默认只组合可见范围（加上预取），会立刻把这些行从树上摘掉 —— 观感就是
 * 一部分歌词凭空消失，而不是跟着其余行滑出去。
 *
 * 注意：**光加 contentPadding 是没用的**。padding 只改变内容起点，可见范围仍然只有视口那么大，
 * 视口外的行照样被回收。真正有效的是下面 [lyricRetentionLayout] 里那层 layout：
 * 把 LazyColumn 的测量高度撑大 `保留区 × 2`、再整体上移 `保留区`，组合窗口才会跟着扩大。
 */
private val LyricsKeepAliveZone = 100.dp

/**
 * 撑大 LazyColumn 测量高度、再整体上移，让组合窗口上下各多出 `保留区`。
 *
 * 照抄 Melox `LyricsView` 的 `.layout { }`：它是「远距跳转后旧行仍然存在」的唯一原因。
 */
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
    val baseFontSize = settings.lyricFontSize
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = currentIndex.coerceIn(0, lines.lastIndex.coerceAtLeast(0)),
    )
    // 逐行位移补偿：换行时每行按序弹簧归零，就是歌词的灵动滚动。
    val motion = remember(lines) { LyricRowMotion() }

    var isUserBrowsing by remember(lines) { mutableStateOf(false) }
    var positioned by remember(lines) { mutableStateOf(false) }
    var followResumeKey by remember(lines) { mutableStateOf(0) }
    // 上一次落位的歌词行：远处跳转时用它判断「往新行还是旧行的方向滑入」。
    var lastFocusIndex by remember(lines) { mutableIntStateOf(currentIndex) }
    // 本次跳转需要保留的滚动位移（px）：决定 LazyColumn 要把组合窗口撑多大。
    // 只为 0 时就只有基础保留区，远距跳转前先把它抬到「位移量」再瞬移。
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

    LaunchedEffect(isManualScrolling, isUserBrowsing, playback.isPlaying) {
        if (!playback.isPlaying || isManualScrolling || !isUserBrowsing) return@LaunchedEffect
        delay(FOLLOW_RESUME_DELAY_MS)
        if (!isManualScrolling && isUserBrowsing) {
            isUserBrowsing = false
            followResumeKey++
        }
    }

    // —— 以下整段为 Melox `LyricsView.kt` 居中事件的逐段移植（ids 与状态名一一对应），
    // 只把 `visualFocusRenderIndex` 换成 `currentIndex`、`firstLineBottom()` 换成行中心。
    LaunchedEffect(currentIndex, lines, followResumeKey) {
        if (currentIndex !in lines.indices || viewportHeightPx == 0) return@LaunchedEffect
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.isNotEmpty() }.first { it }
        if (isManualScrolling) {
            snapshotFlow { isManualScrolling }.first { !it }
        }
        if (browsingState.value) {
            // 用户正在浏览：把公共位移交给原生滚动吃掉，不要和手势打架。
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
        try {
            scrollInCode.value = true
            // 先接管原生滚动，再读几何、再等保留区重测，顺序与 Melox 一致。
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
                // 保留量必须按「这次真实位移 + 弹簧剩余动能」抬，不能只按估算的一屏：
                // 近距换行同样会位移大半屏，只留基础 100dp 的话级联途中行就被回收了。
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
            // 等撑高与两段留白同时到位，再瞬移。带超时兜底：万一测量条件没达成，
            // 也不能把整条跟随链卡死在这里。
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
            // 重测之后的布局才是瞬移的坐标系。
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
            // 不能在这里插一帧：`scrollToItem` 是同步重测完成的，一旦等到下一帧再写位移，
            // 中间那一帧就是「行已瞬移就位、逐行位移却还是 0」——画面闪一下才滑。
            // 瞬移与 place 必须在同一帧里完成。
            // 首次瞬移用的行高是估算值，按真实几何再对一次中心（Melox 同样做二次校正）。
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

    val blurEnabled = playback.isPlaying && settings.advancedMaterial && !isUserBrowsing

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { viewportHeightPx = it.height }
            .then(browsingModifier),
    ) {
        // Melox：上下留白 = 半个视口 + 保留区，且必须**在测量期读取**。
        // 撑高与两段留白如果在不同帧生效，瞬移就会落进「高度已变、留白还没变」的中间态，
        // 旧行当场被回收 —— 屏幕上就是一部分歌词凭空消失。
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
            // 视口层：裁剪 + 边缘渐变 + 整块透明度都必须按**视口**尺寸来算。
            // LazyColumn 自身被撑得比视口高（上下各多出保留区），如果把这些挂在它身上，
            // 渐变会跑到屏幕外、内容也会溢出到播放页别的位置 —— 看起来就是歌词边界没了。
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
                    // 撑大测量高度 + 上移：保留量在测量期读取，与上面留白同帧生效。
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
            // 换行补偿位移：绘制阶段读取，只重绘不重组。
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
