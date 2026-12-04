package moe.megurine.music.ui.player

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin
import moe.megurine.music.music.CoverLoader
import moe.megurine.music.music.CoverSize
import moe.megurine.music.music.NetCover

/**
 * 封面翻转（对齐 Melox 的 ArtworkFlip）：
 * 一个 progress 同时驱动「旋转角」「换面时机」「模糊强度」，90° 处投影宽度为 0，
 * 所以换面不需要任何交叉淡入。末端固定过冲 7.2° 后由临界阻尼弹簧单调回正，只有一个峰。
 */

private const val FlipDurationMs = 400
private const val FlipOvershoot = 1.04f
private const val BlurEdgeFraction = 0.08f
private const val CoverFadeMs = 400

internal data class CoverFlipFrame(
    val showBack: Boolean,
    val rotationY: Float,
    val blurFraction: Float,
    /**
     * 「封面自身旋转角」在翻转过程中的权重：1 → 0。
     *
     * 换歌时上一首封面正停在某个角度 A，翻出去的这一面必须从 A 接着走（否则会看到封面
     * 一瞬间回正、跳一下）；所以翻转前半圈让角度随进度收到 0，到 90° 时投影宽度为 0、
     * 肉眼完全看不见，正好在这一刻归零，后半圈进来的是纯水平翻转的新封面。
     */
    val spinWeight: Float,
)

/**
 * 翻转的一「面」。封面为空（歌曲没有内嵌图 / 云端还没取到）时用 [Placeholder]，
 * 这样「有图 → 没图」「没图 → 有图」也能翻过去，而不是整块直接闪替。
 */
internal sealed interface CoverFace {
    class Bitmap(val image: ImageBitmap) : CoverFace
    data object Placeholder : CoverFace
}

/** 占位面的 key：不能和真实封面 url 撞，也不能用 null（null 表示「首帧还没解码出来」）。 */
private const val PlaceholderCoverKey = ""

internal fun coverFlipCameraDistance(width: Float, height: Float): Float =
    maxOf(width, height, 1f) * 3f / 72f

internal fun coverFlipFrame(progress: Float, direction: Int): CoverFlipFrame {
    val raw = progress
    val p = raw.coerceIn(0f, 1f)
    val showBack = p >= 0.5f
    val sign = if (direction < 0) -1f else 1f
    return CoverFlipFrame(
        showBack = showBack,
        rotationY = sign * (180f * raw - if (showBack) 180f else 0f),
        blurFraction = if (raw <= 0f || raw >= 1f) 0f else sin(PI * p).toFloat(),
        // 翻转停下时（progress 按 0 传入）恒为 1，跟随时钟正常旋转。
        spinWeight = (1f - 2f * p).coerceAtLeast(0f),
    )
}

internal class CoverFlipState(
    initialValue: CoverFace?,
    initialKey: String?,
) {
    var front by mutableStateOf(initialValue)
        private set
    var back by mutableStateOf<CoverFace?>(null)
        private set

    private var frontKey: String? = initialKey
    private var backKey: String? = null
    private var direction = 1

    val progress = Animatable(1f)

    val isRunning: Boolean get() = back != null

    // 跨过半圈才换面：只在 0.5 这个边界重组，不跟着每一帧走。
    private val visibleIsBack by derivedStateOf { isRunning && progress.value >= 0.5f }

    val visibleValue: CoverFace? get() = if (visibleIsBack) back ?: front else front

    val frame: CoverFlipFrame
        get() = coverFlipFrame(if (isRunning) progress.value else 0f, direction)

    suspend fun snapTo(value: CoverFace?, key: String?) {
        front = value
        frontKey = key
        back = null
        backKey = null
        progress.snapTo(1f)
    }

    suspend fun transitionTo(value: CoverFace, key: String, requestedDirection: Int) {
        if (front == null) {
            snapTo(value, key)
            return
        }
        if (isRunning) {
            if (key == backKey) {
                // 同一首歌换到更高清的图：只替换入场面，不重开一轮。
                back = value
                finish()
                return
            }
            if (progress.value < 0.5f) {
                if (key == frontKey) {
                    front = value
                    settleToFront()
                    return
                }
                back = value
                backKey = key
                finish()
                return
            }
            finish()
        }
        if (key == frontKey) {
            front = value
            return
        }
        // 先归零再安装 back，否则新面会继承上一轮的终点角度。
        progress.snapTo(0f)
        back = value
        backKey = key
        direction = if (requestedDirection < 0) -1 else 1
        finish()
    }

    private suspend fun settleToFront() {
        val remaining = (FlipDurationMs * progress.value).toInt().coerceAtLeast(1)
        progress.animateTo(0f, tween(remaining, easing = FastOutSlowInEasing))
        back = null
        backKey = null
    }

    private suspend fun finish() {
        val start = progress.value
        if (start < 1f) {
            val remaining = (FlipDurationMs * (1f - start)).toInt().coerceAtLeast(60)
            progress.animateTo(FlipOvershoot, tween(remaining, easing = FastOutSlowInEasing))
            progress.animateTo(
                1f,
                spring(dampingRatio = 1f, stiffness = 100f, visibilityThreshold = 0.001f),
            )
        } else {
            // 中断落在回正段：直接收尾，不重复过冲。
            progress.animateTo(
                1f,
                spring(dampingRatio = 1f, stiffness = 100f, visibilityThreshold = 0.001f),
            )
        }
        val incoming = back
        if (incoming != null) {
            front = incoming
            frontKey = backKey
            // 交接完成 + 这一面翻到 0° 之后，旋转角正式归零：
            // 新歌的封面从正位开始转，不继承上一首停在多少度。
            CoverSpinClock.angle = 0f
        }
        back = null
        backKey = null
    }
}

/**
 * 播放页 / 播放栏通用的封面容器：开关关闭时保持原来的交叉淡入，开启时走翻转。
 * [direction] < 0 表示「上一首」，翻转方向取反。
 *
 * [spin] 为圆形封面的旋转开关：旋转只在这里施加（不交给调用方），因为翻转中的角度
 * 要按 [CoverFlipFrame.spinWeight] 收到 0，否则旋转角会和 rotationY 叠在一起，
 * 翻转看起来是「斜着翻」而不是水平的。
 */
@Composable
internal fun FlippingCover(
    url: String?,
    enabled: Boolean,
    spin: Boolean,
    direction: Int,
    circular: Boolean,
    corner: Dp,
    contentDescription: String?,
    maxSize: Int = CoverSize.LARGE.decode,
    modifier: Modifier = Modifier,
    // 播放条圆角矩形 ↔ 圆形的形变裁剪：调用方给一个动画圆角，翻转中的两个面都跟随它裁切，
    // 避免「circular 布尔值让内层一瞬间切到 CircleShape」导致的形状硬跳。
    shape: Shape? = null,
) {
    if (enabled) {
        FlipCover(
            url = url,
            direction = direction,
            spin = spin,
            circular = circular,
            corner = corner,
            contentDescription = contentDescription,
            maxSize = maxSize,
            shape = shape,
            modifier = modifier,
        )
    } else {
        // 交叉淡入没有「翻转交接」这一刻，换歌时直接把角度归零，新封面同样从正位开始转。
        LaunchedEffect(url) {
            if (spin) CoverSpinClock.angle = 0f
        }
        FadingCover(
            url = url,
            corner = corner,
            contentDescription = contentDescription,
            maxSize = maxSize,
            modifier = if (spin) {
                modifier.graphicsLayer { rotationZ = CoverSpinClock.angle }
            } else {
                modifier
            },
        )
    }
}

@Composable
private fun FadingCover(
    url: String?,
    corner: Dp,
    contentDescription: String?,
    maxSize: Int,
    modifier: Modifier,
) {
    // 关闭时保持原有观感：400ms 交叉淡入 + NetCover 自己的首帧淡入。
    Crossfade(
        targetState = url ?: "",
        animationSpec = tween(durationMillis = CoverFadeMs, easing = FastOutSlowInEasing),
        label = "coverCrossfade",
    ) { target ->
        NetCover(
            url = target.ifBlank { null },
            modifier = modifier,
            corner = corner,
            contentDescription = contentDescription,
            maxSize = maxSize,
        )
    }
}

@Composable
private fun FlipCover(
    url: String?,
    direction: Int,
    spin: Boolean,
    circular: Boolean,
    corner: Dp,
    contentDescription: String?,
    maxSize: Int,
    shape: Shape?,
    modifier: Modifier,
) {
    // 「没有封面」也是一种可翻转的面：用空串当 key，null 留给「首帧还没解码出来」。
    val key = url ?: PlaceholderCoverKey
    val cached = remember(key, maxSize) {
        url?.let { CoverLoader.cached(it, maxSize) }?.let { CoverFace.Bitmap(it) }
    }
    val flip = remember {
        CoverFlipState(cached, if (cached != null) key else null)
    }
    val latestDirection by rememberUpdatedState(direction)

    LaunchedEffect(key) {
        if (url == null) {
            // 没图也要走翻转：直接以占位面为目标，上一张图会转过去换成一整块占位。
            flip.transitionTo(CoverFace.Placeholder, PlaceholderCoverKey, latestDirection)
            return@LaunchedEffect
        }
        val target = CoverLoader.cached(url, maxSize) ?: CoverLoader.load(url, maxSize)
        if (target == null) return@LaunchedEffect
        flip.transitionTo(CoverFace.Bitmap(target), url, latestDirection)
    }

    val face = flip.visibleValue
    if (face == null) {
        // 首帧还没解码出来：交给 NetCover 显示占位与淡入，加载完成后本层接管。
        NetCover(
            url = url,
            modifier = modifier,
            corner = corner,
            contentDescription = contentDescription,
            maxSize = maxSize,
        )
    } else {
        Box(
            modifier = modifier.graphicsLayer {
                val current = flip.frame
                rotationY = current.rotationY
                // 圆形封面旋转：翻转前半圈按 spinWeight 收到 0，90° 处正好归零，
                // 后半圈（新封面）就是纯水平翻转；落定后 weight = 1，跟随时钟正常旋转。
                rotationZ = if (spin) CoverSpinClock.angle * current.spinWeight else 0f
                cameraDistance = coverFlipCameraDistance(size.width, size.height)
                // 透视会越出 bounds，阴影（若以后加）也在外侧。
                clip = false
            },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (shape != null) {
                            Modifier.clip(shape)
                        } else {
                            // 裁剪必须在外层：先模糊、再被圆角裁掉，否则圆角外会糊出一圈灰边。
                            Modifier.coverFrame(circular, corner)
                        },
                    )
                    .graphicsLayer {
                        val current = flip.frame
                        val radius = minOf(size.width, size.height) *
                            BlurEdgeFraction * current.blurFraction
                        renderEffect = if (radius > 0.1f) {
                            BlurEffect(radius, radius, TileMode.Clamp)
                        } else {
                            null
                        }
                    },
            ) {
                when (face) {
                    is CoverFace.Bitmap -> Image(
                        bitmap = face.image,
                        contentDescription = contentDescription,
                        contentScale = ContentScale.Crop,
                        filterQuality = FilterQuality.High,
                        modifier = Modifier.fillMaxSize(),
                    )

                    CoverFace.Placeholder -> NetCover(
                        url = null,
                        modifier = Modifier.fillMaxSize(),
                        // 圆角由外层的 shape / coverFrame 负责，这里不要再叠一层。
                        corner = 0.dp,
                        contentDescription = contentDescription,
                        maxSize = maxSize,
                    )
                }
            }
        }
    }
}
