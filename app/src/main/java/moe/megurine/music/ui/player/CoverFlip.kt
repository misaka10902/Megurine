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

private const val FlipDurationMs = 400
private const val FlipOvershoot = 1.04f
private const val BlurEdgeFraction = 0.08f
private const val CoverFadeMs = 400

internal data class CoverFlipFrame(
    val showBack: Boolean,
    val rotationY: Float,
    val blurFraction: Float,

    val spinWeight: Float,
)

internal sealed interface CoverFace {
    class Bitmap(val image: ImageBitmap) : CoverFace
    data object Placeholder : CoverFace
}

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

            progress.animateTo(
                1f,
                spring(dampingRatio = 1f, stiffness = 100f, visibilityThreshold = 0.001f),
            )
        }
        val incoming = back
        if (incoming != null) {
            front = incoming
            frontKey = backKey

            CoverSpinClock.resetForTrack(frontKey)
        }
        back = null
        backKey = null
    }
}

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

        LaunchedEffect(url) {
            if (spin) CoverSpinClock.resetForTrack(url)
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

            flip.transitionTo(CoverFace.Placeholder, PlaceholderCoverKey, latestDirection)
            return@LaunchedEffect
        }
        val target = CoverLoader.cached(url, maxSize) ?: CoverLoader.load(url, maxSize)
        if (target == null) return@LaunchedEffect
        flip.transitionTo(CoverFace.Bitmap(target), url, latestDirection)
    }

    val face = flip.visibleValue
    if (face == null) {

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

                rotationZ = if (spin) CoverSpinClock.angle * current.spinWeight else 0f
                cameraDistance = coverFlipCameraDistance(size.width, size.height)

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

                        corner = 0.dp,
                        contentDescription = contentDescription,
                        maxSize = maxSize,
                    )
                }
            }
        }
    }
}
