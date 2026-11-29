package moe.megurine.music.ui.player

import androidx.activity.compose.BackHandler
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.RoundedCorner
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.min
import moe.megurine.music.music.MusicLibrary
import moe.megurine.music.ui.components.floatingBarGlass
import moe.megurine.music.ui.components.floatingBarShadow
import moe.megurine.music.ui.effects.miuix.LocalAdvancedMaterialEnabled
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.material.GlassShape
import kotlin.math.roundToInt

private const val ScreenCornerCutoff = 0.999f

@Composable
fun HyperPlayerLayer(
    state: HyperPlayerState,
    modifier: Modifier = Modifier,

    contentBackdrop: LayerBackdrop? = null,
    glassBackdrop: Backdrop? = null,
    onOpenQueue: () -> Unit = {},
    onMore: () -> Unit = {},
    onOpenSleepTimer: () -> Unit = {},
) {
    BackHandler(enabled = state.isExpanded) {
        state.collapse()
    }

    val sheet = state.sheet
    val settings by MusicLibrary.settings.collectAsState()
    val mounted by remember { derivedStateOf { sheet.isMounted } }
    if (!mounted) return

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val windowWidth = constraints.maxWidth
        val windowHeight = constraints.maxHeight
        val windowWidthPx = windowWidth.toFloat()
        val windowHeightPx = windowHeight.toFloat()

        SideEffect {
            sheet.windowWidth = windowWidthPx
            sheet.windowHeight = windowHeightPx
        }

        val transform = remember { SheetTransform() }
        val advancedMaterial = LocalAdvancedMaterialEnabled.current

        val bar = sheet.barBounds
        val barHeight = if (bar.height > 0f) with(density) { bar.height.toDp() } else MiniPlayerHeight
        val barWidth = if (bar.width > 0f) {
            with(density) { bar.width.toDp() }
        } else {
            with(density) { windowWidthPx.toDp() * MiniPlayerWidthFraction }
        }
        val barCornerPx = if (bar.height > 0f) minOf(bar.height, bar.width) / 2f else 0f
        // 飞行封面的起点圆角取播放条封面的真实圆角，与终点 pageArtworkCorner 同一套形状语义：
        // 圆形设置取封面半径，圆角矩形设置取播放条写死的 6dp。避免圆角矩形模式下
        // 进入/退出播放界面时封面先变圆再变圆角矩形的形状突变（对齐 Melox collapsedCornerRadius）。
        val barArtworkCornerPx = if (settings.coverCircular) {
            barCornerPx
        } else {
            with(density) { CoverRoundedCorner.toPx() }
        }

        val glassVisible by remember { derivedStateOf { sheet.progress < PlayerSheetSpec.HandoffEnd } }
        val shadowVisible by remember { derivedStateOf { sheet.progress < 0.01f } }
        val artworkAreaReady by remember {
            derivedStateOf {
                sheet.isTransitionActive &&
                    sheet.progress > 0.0005f &&
                    sheet.pageProgress < 0.5f &&
                    sheet.barArtworkBounds.width > 0f &&
                    sheet.pageArtworkBounds.width > 0f
            }
        }
        val artwork = if (artworkAreaReady) PlayerArtwork.peek(state.track.coverUrl)?.first else null
        // 空状态没有真实封面，用一个同形状的占位块走同一条飞行曲线；
        // 页面那层此时按 LocalSharedArtwork 隐藏，不会出现两份。
        val flyingPlaceholder = artworkAreaReady && !state.track.hasSong
        val sharedArtworkVisible = artwork != null || flyingPlaceholder

        val screenCornerPx = rememberDeviceCornerPx()
        val deviceCornerPx = if (rememberUsesScreenCorners()) screenCornerPx else 0f

        fun cornerPx(): Float {
            val p = sheet.progress.coerceIn(0f, 1f)
            if (p >= ScreenCornerCutoff) return 0f
            return lerpF(barCornerPx, deviceCornerPx, p)
        }

        CompositionLocalProvider(
            LocalSheetTransform provides transform,
            LocalSharedArtwork provides sharedArtworkVisible,
        ) {
            Box(Modifier.fillMaxSize()) {
                if (glassVisible) {
                    val rect = sheet.containerRect(sheet.progress.coerceIn(0f, 1f))
                    val corner = with(density) { cornerPx().toDp() }
                    Box(
                        modifier = Modifier
                            .offset { IntOffset(rect.left.roundToInt(), rect.top.roundToInt()) }
                            .size(
                                with(density) { rect.width.coerceAtLeast(1f).toDp() },
                                with(density) { rect.height.coerceAtLeast(1f).toDp() },
                            )
                            .then(if (shadowVisible) Modifier.floatingBarShadow() else Modifier)
                            .clip(RoundedCornerShape(corner))
                            .floatingBarGlass(
                                backdrop = glassBackdrop,
                                shape = GlassShape(
                                    CornerSize(corner),
                                    CornerSize(corner),
                                    CornerSize(corner),
                                    CornerSize(corner),
                                ),
                                enabled = advancedMaterial,
                            ),
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawWithContent {
                            val rect = sheet.containerRect(sheet.progress.coerceIn(0f, 1f))
                            val radius = cornerPx()
                            clipPath(
                                Path().apply {
                                    addRoundRect(
                                        RoundRect(
                                            left = rect.left,
                                            top = rect.top,
                                            right = rect.right,
                                            bottom = rect.bottom,
                                            topLeftCornerRadius = CornerRadius(min(radius, rect.width / 2f)),
                                            topRightCornerRadius = CornerRadius(min(radius, rect.width / 2f)),
                                            bottomRightCornerRadius = CornerRadius(min(radius, rect.width / 2f)),
                                            bottomLeftCornerRadius = CornerRadius(min(radius, rect.width / 2f)),
                                        )
                                    )
                                },
                            ) {
                                this@drawWithContent.drawContent()
                            }
                        }
                        .graphicsLayer {
                            alpha = easeInCubic(sheet.progress / PlayerSheetSpec.HandoffEnd)
                        }
                        .then(
                            if (contentBackdrop != null) {
                                Modifier.layerBackdrop(contentBackdrop)
                            } else {
                                Modifier
                            }
                        )
                        .playerSheetDrag(sheet),
                ) {
                    HyperPlayerPageContent(
                        state = state,
                        onOpenQueue = onOpenQueue,
                        onMore = onMore,
                        onOpenSleepTimer = onOpenSleepTimer,
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                if (sheet.progress < PlayerSheetSpec.MiniContentEnd) {
                    MiniPlayerBarContent(
                        state = state,
                        barHeight = barHeight,
                        modifier = Modifier
                            .offset { IntOffset(bar.left.roundToInt(), bar.top.roundToInt()) }
                            .width(barWidth)
                            .height(barHeight)
                            .graphicsLayer {
                                val p = sheet.progress.coerceIn(0f, 1f)
                                alpha = 1f - easeOutCubic(p / PlayerSheetSpec.MiniContentEnd)
                                // 展开时迷你条内容随容器顶边上移（对齐 Melox sharedMiniPlayerContentOffset：
                                // y = contentBounds.top - sourcePlayerBounds.top）。收起静止/初始时偏移为 0，
                                // 不影响静止态，也不碰独立飞行的封面层。
                                translationY = sheet.containerRect(p).top - bar.top
                            },
                        coverAlpha = { if (artwork != null) 0f else 1f },
                        interactive = false,
                        onOpenQueue = onOpenQueue,
                    )
                }

                if (sharedArtworkVisible) {
                    FlyingArtwork(
                        sheet = sheet,
                        bitmap = artwork,
                        barCorner = barArtworkCornerPx,
                    )
                }
            }
        }
    }
}

@Composable
private fun rememberDeviceCornerPx(): Float {
    val view = LocalView.current
    val configuration = LocalConfiguration.current
    return remember(view, configuration.screenWidthDp, configuration.screenHeightDp) {
        (view.rootWindowInsets
            ?.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_LEFT)
            ?.radius ?: 0).toFloat()
    }
}

@Composable
private fun rememberUsesScreenCorners(): Boolean {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    return remember(context, configuration.screenWidthDp, configuration.screenHeightDp) {
        val activity = context.findActivity() ?: return@remember false
        if (activity.isInMultiWindowMode || activity.isInPictureInPictureMode) return@remember false
        val windowManager = activity.windowManager
        val current = windowManager.currentWindowMetrics.bounds
        val maximum = windowManager.maximumWindowMetrics.bounds
        current.width() >= maximum.width() && current.height() >= maximum.height()
    }
}

private fun Context.findActivity(): Activity? {
    var target: Context? = this
    while (target != null) {
        if (target is Activity) return target
        target = (target as? ContextWrapper)?.baseContext
    }
    return null
}

@Composable
private fun FlyingArtwork(
    sheet: PlayerSheetState,
    bitmap: ImageBitmap?,
    barCorner: Float,
) {
    val bar = sheet.barArtworkBounds
    if (bar.width <= 0f || bar.height <= 0f) return
    val density = LocalDensity.current
    val width = with(density) { bar.width.toDp() }
    val height = with(density) { bar.height.toDp() }

    Box(Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .offset { IntOffset(bar.left.roundToInt(), bar.top.roundToInt()) }
                .size(width, height)
                .graphicsLayer {
                    val progress = sheet.progress.coerceIn(0f, 1f)
                    val target = sheet.pageArtworkBounds
                    val centerX = lerpF(bar.center.x, target.center.x, easeOutCubic(progress))
                    val vertical = lerpF(easeInCubic(progress), progress, 0.4f)
                    val centerY = lerpF(bar.center.y, target.center.y, vertical)
                    val scale = if (target.width > 0f) {
                        lerpF(1f, target.width / bar.width, progress)
                    } else {
                        1f
                    }
                    val targetCorner = sheet.pageArtworkCorner.takeIf { it > 0f } ?: barCorner
                    val corner = lerpF(barCorner, targetCorner, progress)
                    scaleX = scale
                    scaleY = scale
                    translationX = centerX - bar.center.x
                    translationY = centerY - bar.center.y
                    clip = true
                    shape = RoundedCornerShape((corner / scale.coerceAtLeast(0.0001f)).coerceAtLeast(0f))
                },
        ) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                // 空状态占位：与 PlayerCoverLayer 里那层底色一致。
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MiuixTheme.colorScheme.surfaceContainer.copy(alpha = 0.6f)),
                )
            }
        }
    }
}
