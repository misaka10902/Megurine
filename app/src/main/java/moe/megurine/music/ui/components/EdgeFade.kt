package moe.megurine.music.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 内容左右两边界的模糊渐隐：用 DstIn 把已绘制内容自身淡出，不叠加任何色块，
 * 因此边缘与背景之间不会出现分界线。强度为 0 时完全不改动内容。
 */
internal fun Modifier.edgeFadeMask(
    strength: () -> Float,
    width: Dp = 12.dp,
    maxFraction: Float = 0.18f,
): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithCache {
        val fadeWidth = width.toPx()
        val edgeFraction = (fadeWidth / size.width.coerceAtLeast(1f)).coerceIn(0f, maxFraction)
        onDrawWithContent {
            drawContent()
            val s = strength().coerceIn(0f, 1f)
            if (s > 0.001f) {
                val clear = Color.Black.copy(alpha = 1f - s)
                drawRect(
                    brush = Brush.horizontalGradient(
                        0f to clear,
                        edgeFraction to Color.Black,
                        1f - edgeFraction to Color.Black,
                        1f to clear,
                    ),
                    blendMode = BlendMode.DstIn,
                )
            }
        }
    }
