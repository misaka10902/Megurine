package moe.megurine.music.ui.player
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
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
import androidx.compose.foundation.gestures.scrollBy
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.os.SystemClock
import moe.megurine.music.music.LyricLine
import moe.megurine.music.music.MusicLibrary
import moe.megurine.music.music.PlaybackController
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.abs

private val LyricsInnerPadding = 8.dp

/** 歌词区（含渐变）距离标题行下边界 / 进度条各留 8dp。 */
private val LyricsEdgeInset = 8.dp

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
    val reservePx = with(LocalDensity.current) { bottomReserve.toPx() }
    val playback by PlaybackController.state.collectAsState()
    val baseFontSize = settings.lyricFontSize

    // 逐帧歌词时钟：控制器每 400ms 才推一次 position，直接拿快照当换行时刻会把换行量化到
    // 400ms 网格上（真实间隔 620ms 的两行会表现成 400 或 800 一跳），后面的弹簧再好也看不出
    // 节奏。这里用「快照 + elapsedRealtime 外推」，每帧和快照取 max：seek / 缓冲回退时自动贴合。
    var anchorMs by remember { mutableLongStateOf(playback.positionMs) }
    var anchorAt by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(playback.positionMs, playback.isPlaying) {
        anchorMs = playback.positionMs
        anchorAt = SystemClock.elapsedRealtime()
    }
    val activeIndex = remember(lines) { mutableIntStateOf(currentIndex) }
    LaunchedEffect(lines, playback.isPlaying) {
        activeIndex.intValue = currentIndex.coerceIn(0, lines.lastIndex.coerceAtLeast(0))
        if (lines.isEmpty() || !playback.isPlaying) return@LaunchedEffect
        var prevFrame = 0L
        var smooth = anchorMs.toDouble()
        while (true) {
            val frame = withFrameNanos { it }
            val advanceMs = if (prevFrame == 0L) 0.0 else (frame - prevFrame) / 1_000_000.0
            prevFrame = frame
            val sampled = (anchorMs + (SystemClock.elapsedRealtime() - anchorAt).coerceAtLeast(0L))
                .toDouble()
            smooth = if (advanceMs > 250.0) {
                sampled
            } else {
                maxOf(sampled, smooth + advanceMs)
            }
            val index = lyricIndexAt(lines, smooth)
            if (index != activeIndex.intValue) activeIndex.intValue = index
        }
    }
    val active = activeIndex.intValue
    val motion = remember(lines) { LyricRowMotion() }
    // Melox 的 lastVisualFocusRenderIndex：目标行不在可见列表时，用它判断补偿方向。
    var lastVisualFocusIndex by remember(lines) { mutableIntStateOf(-1) }

    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = currentIndex.coerceIn(0, lines.lastIndex.coerceAtLeast(0)),
    )

    var isUserBrowsing by remember(lines) { mutableStateOf(false) }
    var positioned by remember(lines) { mutableStateOf(false) }
    var followResumeKey by remember(lines) { mutableStateOf(0) }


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

    LaunchedEffect(active, lines, followResumeKey) {
        if (active < 0 || lines.isEmpty()) return@LaunchedEffect
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.isNotEmpty() }.first { it }
        if (isManualScrolling) {
            snapshotFlow { isManualScrolling }.first { !it }
        }
        if (browsingState.value) {

            positioned = true
            return@LaunchedEffect
        }

        // Melox 的居中偏移是「加到视口中心上」的；我们整块歌词略偏上，等价于负偏移。
        val centerOffsetPx = -reservePx / 2f
        var stiffness = LYRIC_CENTERING_BASE_STIFFNESS
        var animate = false
        scrollInCode.value = true
        try {
            var info = listState.layoutInfo
            var targetItem = info.visibleItemsInfo.firstOrNull { it.index == active }
            if (positioned && targetItem == null) {
                // layoutInfo 是上一次测量留下的快照，换行那一帧可能还没把目标行算进去。
                // 不等这一帧就会把「换行」误判成「首次定位」，走 animate=false 那条路整列硬跳。
                withFrameNanos { }
                info = listState.layoutInfo
                targetItem = info.visibleItemsInfo.firstOrNull { it.index == active }
            }
            animate = positioned && targetItem != null
            val gapMs = lines.getOrNull(active + 1)?.timeMs?.minus(lines[active].timeMs)
            stiffness = lyricCenteringSpringStiffness(gapMs)
            // 目标行不在可见列表里（大跨度跳转）时，用可见项的平均高度估一个。
            val itemSize = targetItem?.size
                ?: info.visibleItemsInfo.firstOrNull()?.size
                ?: 0
            val previousTranslation = motion.offset(active)
            val translationStart = if (animate) {
                lyricProgrammaticTranslationStart(
                    currentTranslationY = previousTranslation,
                    measuredScrollDelta = targetItem?.let {
                        lyricCenterScrollDelta(
                            itemOffset = it.offset,
                            itemSize = it.size,
                            viewportStartOffset = info.viewportStartOffset,
                            viewportEndOffset = info.viewportEndOffset,
                            centerOffsetPx = centerOffsetPx,
                        )
                    },
                    targetRenderIndex = active,
                    previousRenderIndex = lastVisualFocusIndex.takeIf { it >= 0 } ?: active,
                    offscreenTravelPx = lyricOffscreenTranslationDistance(
                        viewportStartOffset = info.viewportStartOffset,
                        viewportEndOffset = info.viewportEndOffset,
                        itemSize = itemSize,
                    ),
                )
            } else {
                0f
            }
            // 瞬移前每一行的「视觉位置」= 布局偏移 + 当前 translationY。Melox 就是拿它去对消。
            val previousVisualOffsets = info.visibleItemsInfo.associate { item ->
                item.index to item.offset + motion.offset(item.index)
            }
            val previousTargetOffset = targetItem?.offset
            listState.scrollToItem(
                index = active.coerceIn(0, lines.lastIndex),
                scrollOffset = lyricTargetScrollOffset(
                    itemSize = itemSize,
                    viewportStartOffset = info.viewportStartOffset,
                    viewportEndOffset = info.viewportEndOffset,
                    centerOffsetPx = centerOffsetPx,
                ),
            )
            val placedOffsets = listState.layoutInfo.visibleItemsInfo
                .associate { it.index to it.offset }
            motion.place(
                previousVisualOffsets = previousVisualOffsets,
                placedOffsets = placedOffsets,
                fallbackTranslation = lyricActualPlacementTranslation(
                    previousTranslationPx = previousTranslation,
                    previousTargetOffsetPx = previousTargetOffset,
                    placedTargetOffsetPx = placedOffsets[active],
                    offscreenTranslationPx = translationStart,
                ),
                fallbackVelocity = motion.velocity(active),
                animate = animate,
            )
            lastVisualFocusIndex = active
            positioned = true
        } finally {
            scrollInCode.value = false
        }
        if (!animate) return@LaunchedEffect

        val centeredInfo = listState.layoutInfo
        val visibleOrder = lyricVisibleRowOrder(
            rows = centeredInfo.visibleItemsInfo.map {
                LyricVisualRow(it.index, it.offset + motion.offset(it.index), it.size)
            },
            viewportStart = centeredInfo.viewportStartOffset.toFloat(),
            viewportEnd = centeredInfo.viewportEndOffset.toFloat(),
        )

        coroutineScope {
            // 逐行弹簧归零：cascade 只在「已经定位过之后」开启，首次落位不播波浪。
            launch { motion.settle(stiffness, visibleOrder, cascade = true) }
            // 行高变化（翻译展开、字体切换）不会换行，但会让整列偏掉，这里跟着原生滚动补齐。
            snapshotFlow {
                val layout = listState.layoutInfo
                val target = layout.visibleItemsInfo
                    .firstOrNull { it.index == active }
                    ?: return@snapshotFlow null
                lyricCenterScrollDelta(
                    itemOffset = target.offset,
                    itemSize = target.size,
                    viewportStartOffset = layout.viewportStartOffset,
                    viewportEndOffset = layout.viewportEndOffset,
                    centerOffsetPx = centerOffsetPx,
                )
            }.collect { delta ->
                if (delta != null && abs(delta) > 0.5f && !isManualScrolling) {
                    scrollInCode.value = true
                    try {
                        listState.scroll { scrollBy(delta) }
                    } finally {
                        scrollInCode.value = false
                    }
                }
            }
        }
    }

    val blurEnabled = playback.isPlaying && settings.advancedMaterial && !isUserBrowsing

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            // 歌词区（含上下渐变）距离标题行下边界 / 进度条各留 8dp。
            .padding(vertical = LyricsEdgeInset)
            .then(browsingModifier),
    ) {
        val center = (maxHeight - bottomReserve).coerceAtLeast(0.dp) / 2
        // 居中目标 = 视口中心 - reserve/2 = center（与 lyricCenterScrollDelta 的 centerOffsetPx 对齐）。
        // 上下留白必须够把首行/末行滚到 center，否则那一端的歌词会永远差半屏。
        val half = center
        val halfBottom = (maxHeight - center).coerceAtLeast(0.dp)

        if (lines.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "暂无歌词",
                    color = MiuixTheme.colorScheme.onSurfaceSecondary.copy(alpha = 0.7f),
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
            val sideInset = horizontalInset
                ?: if (centered) LyricsInnerPadding else maxWidth * (1f - CoverSizeFraction) / 2f
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        compositingStrategy = CompositingStrategy.Offscreen

                        alpha = revealAlpha.value
                    }
                    .drawWithContent {
                        drawContent()
                        drawRect(brush = edgeFade, blendMode = BlendMode.DstIn)
                    },
                contentPadding = PaddingValues(
                    start = sideInset,
                    end = sideInset,
                    top = half.coerceAtLeast(0.dp),
                    bottom = halfBottom.coerceAtLeast(0.dp),
                ),
                horizontalAlignment = if (centered) {
                    Alignment.CenterHorizontally
                } else {
                    Alignment.Start
                },
            ) {
                items(lines.size, key = { i -> "${lines[i].timeMs}_$i" }) { i ->
                    LyricRow(
                        line = lines[i],
                        distance = abs(i - active),
                        isCurrent = i == active,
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
    // 翻译文字单独做透明度渐变；原文行的上下移动由下方 AnimatedVisibility 的高度动画保留。
    val translationAlpha by animateFloatAsState(
        targetValue = if (hasTranslation) 1f else 0f,
        animationSpec = tween(
            durationMillis = if (hasTranslation) 220 else 160,
            easing = if (hasTranslation) FastOutSlowInEasing else LinearOutSlowInEasing,
        ),
        label = "lyricTranslationAlpha",
    )

    val targetAlpha = if (isCurrent) 1f else when (distance) {
        1 -> 0.58f
        2 -> 0.44f
        else -> 0.30f
    }
    val alpha by animateFloatAsState(
        targetValue = targetAlpha,
        animationSpec = tween(durationMillis = 180, easing = LinearOutSlowInEasing),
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
    val mainLineHeight = (baseFontSize * 1.38f).sp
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
            // 行距 = 这一行换行时歌词整体的滚动行程（列表瞬时位移多少，行就补多少），
            // 想收小「上移/下落」的幅度，只能从这里收。
            .padding(vertical = 9.dp)
            // 0dp 也会建一层 RenderEffect 图层，这里直接跳过，省掉每行一份离屏层。
            .then(if (blurEnabled && blurDp > 0.05.dp) Modifier.blur(blurDp) else Modifier),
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
            enter = expandVertically(
                animationSpec = tween(260, easing = FastOutSlowInEasing),
                expandFrom = Alignment.Top,
            ),
            exit = shrinkVertically(
                animationSpec = tween(220, easing = FastOutSlowInEasing),
                shrinkTowards = Alignment.Top,
            ),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Spacer(Modifier.height(4.dp))
                val rowAlpha = alpha
                Text(
                    text = secondary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .animatedTextAlignment(secondaryLayout, alignFraction)
                        .graphicsLayer { this.alpha = translationAlpha * rowAlpha },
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
