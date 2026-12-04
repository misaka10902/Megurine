package moe.megurine.music.ui.player
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

import androidx.activity.compose.BackHandler
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.RoundedCorner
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.max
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

    // 圆形封面旋：整层只挂一个时钟，播放条 / 飞行封面 / 页面封面共用同一角度。
    // 必须挂在「收起时提前 return」之前：播放条折叠着的时候也要转，
    // 否则时钟停摆，播放条上的封面会永远停在某个旧角度，展开时再突然接上。
    val spin = coverSpinEnabled(settings)
    // 只订阅「播放/暂停」这一位，避免播放位置刷新把整层重组带起来。
    val playing by remember { derivedStateOf { state.isPlaying } }
    CoverSpinDriver(
        enabled = spin,
        playing = playing,
        // f 处于 0～1 之间（开合途中、拖拽中）冻结角度，落定后才继续转：
        // 飞入过程看到的是静止封面，不会出现「转着转着落定」的错位。
        frozen = {
            val p = sheet.progress
            p > 0.002f && p < 0.998f
        },
    )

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
                // 普通模式与沉浸封面统一：从「滑动歌词页」收起时停画飞行封面，恢复到旧逻辑
                // （页面封面随内容淡出，后半段播放条封面自己渐显），不再额外飞一张封面过去。
                // 普通/沉浸的滑动歌词页都会把页面封面锚定成标题行小图（pageArtworkAnchored）；
                // 点击切换模式只在沉浸封面下用 immersiveTapLyrics 停画，普通模式点击切歌词
                // 收起时仍照常飞行，行为不变。
                val lyricsPageCollapsing = sheet.isCollapsing &&
                    (sheet.pageArtworkAnchored ||
                        (settings.immersiveCover && settings.lyricSwitchOnTap && sheet.immersiveTapLyrics) ||
                        (!settings.immersiveCover && sheet.pageOnLyricsPage))
                // 不再用 pageProgress < 0.5 掐断飞行：横滑切页时飞行目标会跟着页面
                // 封面的实时几何连续移动，中途打断也能接上；只有「从歌词页收起」
                // 才由上面的 lyricsPageCollapsing 停画。
                !lyricsPageCollapsing &&
                    sheet.isTransitionActive &&
                    sheet.progress > 0.0005f &&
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
                        // 下沿羽化只属于沉浸封面；普通模式的封面保持硬边（与页面封面一致）。
                        feather = settings.immersiveCover,
                        // 圆形封面旋：飞行层用同一份角度，交接给页面封面时不跳。
                        spin = spin,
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
    feather: Boolean,
    spin: Boolean,
) {
    val bar = sheet.barArtworkBounds
    if (bar.width <= 0f || bar.height <= 0f) return
    // 过渡期间页面封面本身还在随横滑移动，飞行层必须跟着实时目标插值；
    // 只有展开落定后才把小图当标题行成员钉住，否则中途打断飞入再切歌词页会瞬移错位。
    val anchored = sheet.pageArtworkAnchored && !sheet.isTransitionActive

    // 飞行几何（位置 + 尺寸 + 圆角）：与页面封面逐项同一条曲线，本次未改插值。
    fun frame(): FlightFrame? {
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
        val width = bar.width * scale
        val height = bar.height * scale
        if (width <= 0f || height <= 0f) return null
        return FlightFrame(
            left = centerX - width / 2f,
            top = centerY - height / 2f,
            width = width,
            height = height,
            corner = corner,
        )
    }

    // 整个封面在绘制阶段按「最终显示尺寸」画出来，位置也用浮点直接落。
    // 之前是「按播放条尺寸测量 + graphicsLayer 缩放放大」：一是图片被插值放大（像素折损），
    // 二是位置经布局/图层变换两段计算，和绘制阶段的羽化不在同一帧，收尾那几帧会偏左、
    // 落定瞬间再跳回原位。现在几何与羽化在同一次 draw 里算，同一帧同一个矩形。
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                // 羽化要用 DstIn 清掉图层内像素，必须先落进独立图层（普通模式不需要）。
                if (feather) compositingStrategy = CompositingStrategy.Offscreen
            }
            .drawBehind {
                val f = frame() ?: return@drawBehind
                val radius = f.corner.coerceIn(0f, min(f.width, f.height) / 2f)
                val path = Path().apply {
                    addRoundRect(
                        RoundRect(
                            left = f.left,
                            top = f.top,
                            right = f.left + f.width,
                            bottom = f.top + f.height,
                            topLeftCornerRadius = CornerRadius(radius),
                            topRightCornerRadius = CornerRadius(radius),
                            bottomRightCornerRadius = CornerRadius(radius),
                            bottomLeftCornerRadius = CornerRadius(radius),
                        )
                    )
                }
                // 与页面封面同一套 ContentScale.Crop 映射：等比放大到盖住可见矩形、居中。
                val crop = max(f.width / bitmap.width, f.height / bitmap.height)
                val drawWidth = bitmap.width * crop
                val drawHeight = bitmap.height * crop
                // 圆形封面旋：飞到一半时显示的就是这一张，角度必须与播放条/页面封面一致。
                // 旋转只转图片内容、不转裁剪轮廓（先 clip 再 rotate）：圆形轮廓内是内接圆，
                // 任意角度都被旋转后的方块盖满，不会漏底；圆角矩形时不进入这段逻辑。
                val angle = if (spin) CoverSpinClock.angle else 0f
                clipPath(path) {
                    rotate(degrees = angle, pivot = Offset(f.left + f.width / 2f, f.top + f.height / 2f)) {
                        drawImage(
                            image = bitmap,
                            srcOffset = IntOffset.Zero,
                            srcSize = IntSize(bitmap.width, bitmap.height),
                            dstOffset = IntOffset(
                                (f.left + f.width / 2f - drawWidth / 2f).roundToInt(),
                                (f.top + f.height / 2f - drawHeight / 2f).roundToInt(),
                            ),
                            dstSize = IntSize(drawWidth.roundToInt(), drawHeight.roundToInt()),
                            filterQuality = FilterQuality.High,
                        )
                    }
                }
                // 与页面封面同一套下沿羽化。开合途中肉眼看到的就是这一张：它不羽化，
                // 封面下沿整段动画都是硬切边，而真正的羽化层被压在它下面、要等弹簧走到
                // Settled 停画飞行层才露出来 —— 那就是「羽化到 f=1 才出现、还带延迟」。
                // 仅沉浸封面使用；普通模式没有任何羽化。
                // 系数随展开进度渐入：开头几帧它还贴着播放条，羽化会把条上的小封面啃掉一角。
                if (feather) {
                    val p = sheet.progress.coerceIn(0f, 1f)
                    val amount = ImmersiveCoverFeather * smoothstep(((p - 0.08f) / 0.24f).coerceIn(0f, 1f))
                    if (amount > 0.001f) {
                        drawRect(
                            // 这一笔画在整屏图层上，渐变范围必须显式钉在封面矩形的纵向区间；
                            // 用默认范围（整屏高度）时羽化段落在封面下方，封面内 alpha 恒为 1，
                            // 表现为「羽化被干掉」。
                            brush = immersiveFeatherBrush(
                                amount,
                                startY = f.top,
                                endY = f.top + f.height,
                            ),
                            topLeft = Offset(f.left, f.top),
                            size = Size(f.width, f.height),
                            blendMode = BlendMode.DstIn,
                        )
                    }
                }
            },
    )
}

/** 飞行封面的当前几何（像素，播放层坐标系）。 */
private data class FlightFrame(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
    val corner: Float,
)
