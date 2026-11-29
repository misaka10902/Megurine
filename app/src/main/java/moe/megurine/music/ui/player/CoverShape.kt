package moe.megurine.music.ui.player

import android.graphics.BlurMaskFilter
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.nativePaint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.squircle.addSquircleRect
import top.yukonga.miuix.kmp.squircle.isSquircleEnabled
import top.yukonga.miuix.kmp.squircle.squircleClip

internal val CoverRoundedCorner = 6.dp

internal val PlayPageCoverCorner = 12.dp

internal const val CoverSizeFraction = 0.92f

internal val CoverCircleCorner = 999.dp

@Composable
internal fun Modifier.coverFrame(circular: Boolean, corner: Dp = CoverRoundedCorner): Modifier =
    if (circular) {
        this.clip(CircleShape)
    } else {
        this.squircleClip(corner)
    }

/**
 * 播放页封面投影，参数对齐 Melox `playbackArtworkShadow`：
 * 影子 0.98 倍尺寸、左上各偏移 1%、16dp 高斯模糊、Overlay 混合、alpha 0.36。
 * 必须放在裁剪（coverFrame）之前，否则模糊会被自身圆角裁掉。
 */
@Composable
internal fun Modifier.playerArtworkShadow(
    cornerRadius: Dp,
    circular: Boolean,
    alpha: Float = 1f,
): Modifier {
    val resolved = alpha.coerceIn(0f, 1f)
    if (resolved <= 0f) return this
    val density = LocalDensity.current
    val blurPx = with(density) { ArtworkShadowBlur.toPx() }
    val radiusPx = with(density) { cornerRadius.toPx() }
    val squircleEnabled = isSquircleEnabled()
    return drawWithCache {
        val bounds = artworkShadowBounds(size.width, size.height)
        val path = Path().apply {
            if (circular) {
                addOval(Rect(0f, 0f, bounds.width, bounds.height))
            } else {
                addSquircleRect(
                    width = bounds.width,
                    height = bounds.height,
                    cornerRadius = radiusPx,
                    squircleEnabled = squircleEnabled,
                )
            }
        }
        val paint = Paint().apply {
            color = Color.Black.copy(alpha = ArtworkShadowAlpha * resolved)
            blendMode = BlendMode.Overlay
            nativePaint.maskFilter =
                BlurMaskFilter(blurPx, BlurMaskFilter.Blur.NORMAL)
        }
        onDrawBehind {
            drawIntoCanvas { canvas ->
                canvas.save()
                canvas.translate(bounds.left, bounds.top)
                canvas.drawPath(path, paint)
                canvas.restore()
            }
        }
    }
}

internal val ArtworkShadowBlur = 16.dp

private const val ArtworkShadowAlpha = 0.36f
private const val ArtworkShadowSizeFraction = 0.98f
private const val ArtworkShadowOffsetFraction = 0.01f

private fun artworkShadowBounds(width: Float, height: Float): Rect {
    val w = width.coerceAtLeast(0f)
    val h = height.coerceAtLeast(0f)
    val left = w * ArtworkShadowOffsetFraction
    val top = h * ArtworkShadowOffsetFraction
    return Rect(left, top, left + w * ArtworkShadowSizeFraction, top + h * ArtworkShadowSizeFraction)
}
