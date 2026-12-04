package moe.megurine.music.ui.player
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.megurine.music.music.CoverSize
import moe.megurine.music.ui.utils.rememberSetting
import moe.megurine.music.music.PlaybackController
import moe.megurine.music.ui.components.floatingBarGlass
import moe.megurine.music.ui.effects.miuix.LocalAdvancedMaterialEnabled
import moe.megurine.music.ui.utils.BottomFloatingHeight
import moe.megurine.music.ui.utils.BottomFloatingWidthFraction
import moe.megurine.music.ui.GlassCapsule
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.OverseasMusic
import top.yukonga.miuix.kmp.icon.symbol.Playlist
import top.yukonga.miuix.kmp.symbol.SymbolWeights
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import moe.megurine.music.ui.components.floatingBarShadow

val MiniPlayerHeight = BottomFloatingHeight
const val MiniPlayerWidthFraction = BottomFloatingWidthFraction
val MiniPlayerToNavBarSpacing = 8.dp
val BottomBarAreaHeight = MiniPlayerHeight + 21.dp

private const val SwipeCommitFraction = 0.20f

/** 播放条内容的左留白（圆角矩形封面时）。圆形时改由上下留白推导，见 [MiniPlayerBarContent]。 */
private val MiniPlayerStartInset = 14.dp
private val SwipeRebound = spring<Float>(
    dampingRatio = 0.72f,
    stiffness = 520f,
    visibilityThreshold = 0.5f,
)

@Composable
fun HyperMiniPlayer(
    state: HyperPlayerState,
    backdrop: Backdrop,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenQueue: () -> Unit = {},
    widthFraction: Float = MiniPlayerWidthFraction,
    // 与导航条 / 操作条共用的固定宽度：给了它就不再按比例拉伸，底部三条对齐。
    width: Dp? = null,
    barHeight: Dp = MiniPlayerHeight,
) {
    val sheet = state.sheet
    val advancedMaterial = LocalAdvancedMaterialEnabled.current
    val density = LocalDensity.current.density
    val dragState = rememberDraggableState { delta -> sheet.dragBy(delta) }

    Box(
        modifier = modifier
            .then(
                if (width != null) {
                    Modifier.width(width)
                } else {
                    Modifier.fillMaxWidth(widthFraction)
                },
            )
            .graphicsLayer { alpha = if (sheet.isMounted) 0f else 1f }
            .floatingBarShadow(),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(barHeight)
                .floatingBarGlass(
                    backdrop = backdrop,
                    shape = GlassCapsule(),
                    enabled = advancedMaterial,
                )
                .clip(GlassCapsule())
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onExpand,
                )
                .draggable(
                    state = dragState,
                    orientation = Orientation.Vertical,
                    enabled = !state.isExpanded,
                    onDragStarted = { sheet.dragStart() },
                    onDragStopped = { velocity -> sheet.dragEnd(velocity, density) },
                )
                .onGloballyPositioned { coords ->
                    
                    
                    
                    if (!sheet.isDragging && (!sheet.isTransitionActive || !sheet.targetOpen)) {
                        sheet.barBounds = coords.boundsInRoot()
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            MiniPlayerBarContent(
                state = state,
                barHeight = barHeight,
                interactive = true,
                onOpenQueue = onOpenQueue,
            )
        }
    }
}

@Composable
internal fun MiniPlayerBarContent(
    state: HyperPlayerState,
    barHeight: Dp,
    modifier: Modifier = Modifier,
    coverAlpha: () -> Float = { 1f },
    interactive: Boolean = true,
    onOpenQueue: () -> Unit = {},
) {
    val sheet = state.sheet
    val track = state.track
    val scope = rememberCoroutineScope()
    val coverCircular = rememberSetting { it.coverCircular }
    val coverRotate = rememberSetting { it.coverRotate }
    val immersiveCover = rememberSetting { it.immersiveCover }
    val coverFlipEnabled = rememberSetting { it.coverFlipAnimation }
    val playBarLyricsEnabled = rememberSetting { it.playBarLyrics }
    val barLyricsTranslationEnabled = rememberSetting { it.playBarLyricsTranslation }
    val barLyric by PlaybackController.playBarLyric.collectAsState()
    val barLyricTranslation by PlaybackController.playBarLyricTranslation.collectAsState()

    val showBarLyric = playBarLyricsEnabled && track.hasSong && barLyric.isNotBlank()
    // 第二行：开启翻译且有译文时显示当前行的译文，没有译文继续显示歌手名。
    val barSubtitle = if (
        showBarLyric && barLyricsTranslationEnabled && barLyricTranslation.isNotBlank()
    ) {
        barLyricTranslation
    } else {
        track.artist
    }

    // 与导航条同高 52dp：封面 40dp（上下各留 6dp），文字同步放大一档。
    val miniSize = barHeight - 12.dp
    
    
    val coverShapeCorner by animateDpAsState(
        targetValue = if (coverCircular) miniSize / 2 else CoverRoundedCorner,
        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
        label = "miniCoverShape",
    )
    // 圆形时封面往左收，收到「左边距 = 上边距」为止：条的上下留白是 (barHeight - miniSize)/2，
    // 封面正好在这份留白里贴左上等距，圆形才不会看着偏右。圆角矩形的封面宽于高，
    // 保持原来的 14dp 才与文字、其它首页元素同一竖线。
    // 这里改的是整行的 start padding，所以「封面 + 歌曲信息」同速左移，右侧控件由 weight 撑住不动；
    // 与封面圆角用同一条 280ms 曲线，形状与位移同时开始、同时结束。
    val leadingInset by animateDpAsState(
        targetValue = if (coverCircular) {
            ((barHeight - miniSize) / 2).coerceAtLeast(0.dp)
        } else {
            MiniPlayerStartInset
        },
        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
        label = "miniCoverInset",
    )

    val offsetX = remember { Animatable(0f) }

    var corridorWpx by remember { mutableFloatStateOf(0f) }
    var textWpx by remember { mutableFloatStateOf(0f) }
    val density = LocalDensity.current
    val textAlpha = remember { Animatable(1f) }
    var dragTotal by remember { mutableFloatStateOf(0f) }
    fun scrollLo(): Float = -(textWpx - corridorWpx).coerceAtLeast(0f)
    fun slideExitPx(sizeWidth: Float): Float =
        (if (corridorWpx > 0f) corridorWpx else sizeWidth) + with(density) { 40.dp.toPx() }

    Row(
        modifier = modifier
            .fillMaxSize()
            .then(
                if (interactive) {
                    Modifier.pointerInput(Unit) {
                        detectHorizontalDragGestures(
                            onDragStart = {
                                dragTotal = 0f
                                scope.launch {
                                    offsetX.stop()
                                    textAlpha.stop()
                                }
                            },
                            onDragCancel = {
                                dragTotal = 0f
                                scope.launch {
                                    offsetX.animateTo(0f, spring(dampingRatio = 0.75f, stiffness = 520f))
                                    textAlpha.animateTo(1f, tween(160))
                                }
                            },
                            onDragEnd = {
                                val commitPx = size.width * SwipeCommitFraction
                                val canChange = state.track.hasSong && !PlaybackController.isRadio()
                                scope.launch {
                                    when {
                                        canChange && dragTotal < -commitPx -> {
                                            val exit = slideExitPx(size.width.toFloat())
                                            val a = launch {
                                                offsetX.animateTo(-exit, tween(240, easing = FastOutSlowInEasing))
                                            }
                                            val b = launch { textAlpha.animateTo(0f, tween(180)) }
                                            a.join(); b.join()
                                            state.next()
                                            offsetX.snapTo(exit)
                                            textAlpha.snapTo(1f)
                                            offsetX.animateTo(0f, tween(340, easing = FastOutSlowInEasing))
                                        }

                                        canChange && dragTotal > commitPx -> {
                                            val exit = slideExitPx(size.width.toFloat())
                                            val a = launch {
                                                offsetX.animateTo(exit, tween(240, easing = FastOutSlowInEasing))
                                            }
                                            val b = launch { textAlpha.animateTo(0f, tween(180)) }
                                            a.join(); b.join()
                                            state.previous()
                                            offsetX.snapTo(-exit)
                                            textAlpha.snapTo(1f)
                                            offsetX.animateTo(0f, tween(340, easing = FastOutSlowInEasing))
                                        }

                                        else -> {
                                            offsetX.animateTo(0f, SwipeRebound)
                                            textAlpha.animateTo(1f, tween(160))
                                        }
                                    }
                                    dragTotal = 0f
                                }
                            },
                        ) { change, dragAmount ->
                            change.consume()
                            dragTotal += dragAmount
                            scope.launch {
                                val raw = offsetX.value + dragAmount
                                val next = when {
                                    raw < scrollLo() -> scrollLo() + (raw - scrollLo()) * 0.3f
                                    raw > 0f -> raw * 0.3f
                                    else -> raw
                                }
                                offsetX.snapTo(next)
                            }
                        }
                    }
                } else {
                    Modifier
                }
            )
            // 左留白随封面形状动画：圆形收到与上下留白相等，圆角矩形回到 14dp。
            .padding(start = leadingInset, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(miniSize)
                .graphicsLayer { alpha = coverAlpha() }
                .clip(RoundedCornerShape(coverShapeCorner))
                // 翻转时卡片会缩窄/转过去，底下那层实色垫片就会露出来变成一块黑/白色块，
                // 所以开启翻转且当前有歌时不垫底（图片本身不透明，不垫也不影响观感）。
                .then(
                    if (coverFlipEnabled && track.hasSong) Modifier else Modifier.coverPlaceholder(),
                )
                .onGloballyPositioned { coords ->
                    
                    
                    
                    
                    
                    if (interactive && !sheet.isDragging &&
                        (!sheet.isTransitionActive || !sheet.targetOpen)
                    ) {
                        sheet.barArtworkBounds = coords.boundsInRoot()
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            if (track.hasSong) {
                FlippingCover(
                    url = track.coverUrl,
                    enabled = coverFlipEnabled,
                    // 圆形封面旋转：播放条这里也要转，开合时才与飞行封面/播放页接得上。
                    // 角度由 FlippingCover 内部施加（翻转时要收敛到 0）。
                    spin = coverRotate && coverCircular && !immersiveCover,
                    direction = state.playback.trackChangeDirection,
                    circular = coverCircular,
                    corner = coverShapeCorner,
                    contentDescription = track.title,
                    maxSize = CoverSize.LARGE.decode,
                    // 与外层 Box 同一个动画圆角：圆角矩形 ↔ 圆形之间连续形变，
                    // 内层不再被 circular 布尔值瞬间切成 CircleShape。
                    shape = RoundedCornerShape(coverShapeCorner),
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    imageVector = MiuixIcons.Symbol.OverseasMusic.toImageVector(SymbolWeights.Demibold),
                    contentDescription = null,
                    modifier = Modifier.size(miniSize * 0.56f),
                    tint = MiuixTheme.colorScheme.onSurfaceSecondary.copy(alpha = 0.6f),
                )
            }
        }
        // 封面与歌曲信息之间的间距：12 → 10，整块文字向左收 2dp（更贴近封面）。
        Spacer(Modifier.width(10.dp))
        Box(
            modifier = Modifier
                .weight(1f)
                .clipToBounds()
                .graphicsLayer { alpha = textAlpha.value }
                .onGloballyPositioned { coords -> corridorWpx = coords.size.width.toFloat() }
                .padding(horizontal = 2.dp),
        ) {
            val corridorDp = with(density) { corridorWpx.toDp() }
            Column(
                modifier = Modifier
                    .wrapContentWidth(align = Alignment.Start, unbounded = true)
                    .onGloballyPositioned { coords -> textWpx = coords.size.width.toFloat() }
                    .graphicsLayer { translationX = offsetX.value },
            ) {

                AnimatedContent(
                    targetState = if (showBarLyric) barLyric else track.title,
                    transitionSpec = {
                        (
                            slideInVertically(
                                animationSpec = tween(280, easing = FastOutSlowInEasing),
                            ) { h -> h } + fadeIn(tween(170))
                            ).togetherWith(
                            slideOutVertically(
                                animationSpec = tween(280, easing = FastOutSlowInEasing),
                            ) { h -> -h } + fadeOut(tween(140)),
                        )
                    },
                    label = "miniBarTitle",
                ) { text ->
                    Text(
                        text = text,
                        color = MiuixTheme.colorScheme.onSurface,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = if (corridorWpx > 0f) Modifier.widthIn(max = corridorDp) else Modifier,
                    )
                }
                AnimatedContent(
                    targetState = barSubtitle,
                    transitionSpec = {
                        (
                            slideInVertically(
                                animationSpec = tween(280, easing = FastOutSlowInEasing),
                            ) { h -> h } + fadeIn(tween(170))
                            ).togetherWith(
                            slideOutVertically(
                                animationSpec = tween(280, easing = FastOutSlowInEasing),
                            ) { h -> -h } + fadeOut(tween(140)),
                        )
                    },
                    label = "miniBarSubtitle",
                ) { text ->
                    Text(
                        text = text,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        style = MiuixTheme.textStyles.footnote1,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = if (corridorWpx > 0f) Modifier.widthIn(max = corridorDp) else Modifier,
                    )
                }
            }
        }
        Spacer(Modifier.width(12.dp))
        PlayPauseButton(
            playing = state.isPlaying,
            tint = MiuixTheme.colorScheme.onSurface,
            boxSize = 36.dp,
            iconSize = 22.dp,
            onClick = { state.togglePlayPause() },
        )
        MiniPlayerControl(
            imageVector = MiuixIcons.Symbol.Playlist.toImageVector(SymbolWeights.Demibold),
            description = "播放列表",
            // 播放键是实心三角（视觉面积大），列表图标是细线（视觉偏轻），
            // 同尺寸下会显得比播放键小一圈，所以按 Melox 的做法放大到 26dp 才视觉等大。
            iconSize = 26.dp,
            onClick = { onOpenQueue() },
        )
    }
}

@Composable
private fun MiniPlayerControl(
    res: Int? = null,
    imageVector: androidx.compose.ui.graphics.vector.ImageVector? = null,
    description: String,
    iconSize: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = Pair(res, description),
            transitionSpec = {
                (fadeIn(tween(120)) + scaleIn(tween(180, delayMillis = 60), initialScale = 0.6f))
                    .togetherWith(fadeOut(tween(110)) + scaleOut(tween(140), targetScale = 0.6f))
            },
            label = "miniPlayerControl",
        ) { (targetRes, _) ->
            if (targetRes != null) {
                Image(
                    painter = painterResource(targetRes),
                    contentDescription = description,
                    modifier = Modifier.size(iconSize),
                    colorFilter = ColorFilter.tint(MiuixTheme.colorScheme.onSurface),
                )
            } else {
                Image(
                    imageVector = requireNotNull(imageVector),
                    contentDescription = description,
                    modifier = Modifier.size(iconSize),
                    colorFilter = ColorFilter.tint(MiuixTheme.colorScheme.onSurface),
                )
            }
        }
    }
}

@Composable
private fun Modifier.coverPlaceholder(): Modifier = this
    .background(MiuixTheme.colorScheme.secondaryContainer)
