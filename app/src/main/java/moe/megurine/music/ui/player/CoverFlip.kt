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
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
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
)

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
    )
}

internal class CoverFlipState(
    initialValue: ImageBitmap?,
    initialKey: String?,
) {
    var front by mutableStateOf(initialValue)
        private set
    var back by mutableStateOf<ImageBitmap?>(null)
        private set

    private var frontKey: String? = initialKey
    private var backKey: String? = null
    private var direction = 1

    val progress = Animatable(1f)

    val isRunning: Boolean get() = back != null

    // 跨过半圈才换面：只在 0.5 这个边界重组，不跟着每一帧走。
    private val visibleIsBack by derivedStateOf { isRunning && progress.value >= 0.5f }

    val visibleValue: ImageBitmap? get() = if (visibleIsBack) back ?: front else front

    val frame: CoverFlipFrame
        get() = coverFlipFrame(if (isRunning) progress.value else 0f, direction)

    suspend fun snapTo(value: ImageBitmap?, key: String?) {
        front = value
        frontKey = key
        back = null
        backKey = null
        progress.snapTo(1f)
    }

    suspend fun transitionTo(value: ImageBitmap, key: String, requestedDirection: Int) {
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
        }
        back = null
        backKey = null
    }
}

/**
 * 播放页 / 播放栏通用的封面容器：开关关闭时保持原来的交叉淡入，开启时走翻转。
 * [direction] < 0 表示「上一首」，翻转方向取反。
 */
@Composable
internal fun FlippingCover(
    url: String?,
    enabled: Boolean,
    direction: Int,
    circular: Boolean,
    corner: Dp,
    contentDescription: String?,
    maxSize: Int = CoverSize.LARGE.decode,
    modifier: Modifier = Modifier,
) {
    if (enabled) {
        FlipCover(
            url = url,
            direction = direction,
            circular = circular,
            corner = corner,
            contentDescription = contentDescription,
            maxSize = maxSize,
            modifier = modifier,
        )
    } else {
        FadingCover(
            url = url,
            corner = corner,
            contentDescription = contentDescription,
            maxSize = maxSize,
            modifier = modifier,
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
    circular: Boolean,
    corner: Dp,
    contentDescription: String?,
    maxSize: Int,
    modifier: Modifier,
) {
    val cached = remember(url, maxSize) { url?.let { CoverLoader.cached(it, maxSize) } }
    val flip = remember { CoverFlipState(cached, url) }
    val latestDirection by rememberUpdatedState(direction)

    LaunchedEffect(url) {
        if (url == null) {
            flip.snapTo(null, null)
            return@LaunchedEffect
        }
        val target = CoverLoader.cached(url, maxSize) ?: CoverLoader.load(url, maxSize)
        if (target == null) return@LaunchedEffect
        flip.transitionTo(target, url, latestDirection)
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
                cameraDistance = coverFlipCameraDistance(size.width, size.height)
                // 透视会越出 bounds，阴影（若以后加）也在外侧。
                clip = false
            },
            contentAlignment = Alignment.Center,
        ) {
            Image(
                bitmap = face,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.High,
                modifier = Modifier
                    .fillMaxSize()
                    // 裁剪必须在外层：先模糊、再被圆角裁掉，否则圆角外会糊出一圈灰边。
                    .coverFrame(circular, corner)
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
            )
        }
    }
}
