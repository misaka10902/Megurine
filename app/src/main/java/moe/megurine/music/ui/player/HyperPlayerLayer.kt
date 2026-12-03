package moe.megurine.music.ui.player
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

import androidx.activity.compose.BackHandler
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.RoundedCorner
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import kotlin.math.min
import moe.megurine.music.music.MusicLibrary
import moe.megurine.music.ui.components.floatingBarGlass
import moe.megurine.music.ui.components.floatingBarShadow
import moe.megurine.music.ui.effects.miuix.LocalAdvancedMaterialEnabled
import top.yukonga.miuix.kmp.blur.Backdrop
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
        
        
        
        val barArtworkCornerPx = if (settings.coverCircular) {
            barCornerPx
        } else {
            with(density) { CoverRoundedCorner.toPx() }
        }

        val glassVisible by remember { derivedStateOf { sheet.progress < PlayerSheetSpec.HandoffEnd } }
        val shadowVisible by remember { derivedStateOf { sheet.progress < 0.01f } }
        val artworkAreaReady by remember(settings.immersiveCover, settings.lyricSwitchOnTap) {
            derivedStateOf {
                // 方向判断必须在 derivedStateOf 内部直接读 State。提成外层普通 val 时，
                // lambda 会把它捕获成首次组合的冻结值，方向再也不随 targetOpen 切换，就变成
                // 「有飞入就错位 / 不错位就没飞入」的二选一。用 isCollapsing 而非 targetOpen，
                // 是因为慢速下拉时 targetOpen 要等松手才翻转，期间仍是展开态会让飞行层继续画。
                // 沉浸封面收起歌词页时停画飞行封面，两种情况：
                //  - 滑动切换：小图锚定到标题行（pageArtworkAnchored）；
                //  - 点击切换：封面不缩放不锚定，用 immersiveTapLyrics 标记当前在歌词页。
                // 两者都不该在收起时另画一张飞入封面盖在歌词上，改由页面封面随内容淡出、
                // 后半段播放条封面渐显（与非沉浸歌词页下滑关闭一致）。
                val immersiveLyricsCollapsing = settings.immersiveCover && sheet.isCollapsing &&
                    ((!settings.lyricSwitchOnTap && sheet.pageArtworkAnchored) ||
                        (settings.lyricSwitchOnTap && sheet.immersiveTapLyrics))
                !immersiveLyricsCollapsing &&
                    sheet.isTransitionActive &&
                    sheet.progress > 0.0005f &&
                    sheet.pageProgress < 0.5f &&
                    sheet.barArtworkBounds.width > 0f &&
                    sheet.pageArtworkBounds.width > 0f
            }
        }
        val artwork = if (artworkAreaReady) PlayerArtwork.peek(state.track.coverUrl)?.first else null

        val screenCornerPx = rememberDeviceCornerPx()
        val deviceCornerPx = if (rememberUsesScreenCorners()) screenCornerPx else 0f

        fun cornerPx(): Float {
            val p = sheet.progress.coerceIn(0f, 1f)
            if (p >= ScreenCornerCutoff) return 0f
            return lerpF(barCornerPx, deviceCornerPx, p)
        }

        CompositionLocalProvider(
            LocalSheetTransform provides transform,
            LocalSharedArtwork provides (artwork != null),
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
                                    // 默认 smoothing=1 时 shader 会在胶囊展成矩形途中从圆形角
                                    // 切到连续角（squircle），与下面 Compose 的 circular 裁剪
                                    // 轮廓对不上，外圈就会在切换那一帧跳一下。固定 0 让玻璃
                                    // 轮廓全程等于圆形角：胶囊态本来就退化成圆角，不受影响。
                                    smoothing = 0f,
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
                                
                                
                                
                                translationY = sheet.containerRect(p).top - bar.top
                            },
                        coverAlpha = { if (artwork != null) 0f else 1f },
                        interactive = false,
                        onOpenQueue = onOpenQueue,
                    )
                }

                if (artwork != null) {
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
internal fun rememberUsesScreenCorners(): Boolean {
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
    bitmap: ImageBitmap,
    barCorner: Float,
) {
    val bar = sheet.barArtworkBounds
    if (bar.width <= 0f || bar.height <= 0f) return
    // 在组合期读一次，锚定状态变化时能正常重组；下面的 graphicsLayer 里每帧只重绘。
    val anchored = sheet.pageArtworkAnchored
    val density = LocalDensity.current
    val width = with(density) { bar.width.toDp() }
    val height = with(density) { bar.height.toDp() }

    Box(Modifier.fillMaxSize()) {
        Image(
            bitmap = bitmap,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .offset { IntOffset(bar.left.roundToInt(), bar.top.roundToInt()) }
                .size(width, height)
                .graphicsLayer {
                    val progress = sheet.progress.coerceIn(0f, 1f)
                    val target = sheet.pageArtworkBounds
                    // 歌词页的小图就是标题行的一员：不做任何飞入/下落曲线，
                    // 位置、尺寸、圆角全部钉在布局位置上，只叠加与标题行同一条 contentDriftY。
                    val centerX = if (anchored) {
                        target.center.x
                    } else {
                        lerpF(bar.center.x, target.center.x, easeOutCubic(progress))
                    }
                    val vertical = lerpF(easeInCubic(progress), progress, 0.4f)
                    val centerY = if (anchored) {
                        target.center.y + sheet.contentDriftY(progress)
                    } else {
                        lerpF(bar.center.y, target.center.y, vertical)
                    }
                    val scale = if (target.width > 0f) {
                        if (anchored) target.width / bar.width else lerpF(1f, target.width / bar.width, progress)
                    } else {
                        1f
                    }
                    val targetCorner = sheet.pageArtworkCorner.takeIf { it > 0f } ?: barCorner
                    val corner = if (anchored) targetCorner else lerpF(barCorner, targetCorner, progress)
                    scaleX = scale
                    scaleY = scale
                    translationX = centerX - bar.center.x
                    translationY = centerY - bar.center.y
                    clip = true
                    shape = RoundedCornerShape((corner / scale.coerceAtLeast(0.0001f)).coerceAtLeast(0f))
                },
        )
    }
}
