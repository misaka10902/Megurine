package moe.megurine.music.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.BlendColorEntry
import top.yukonga.miuix.kmp.blur.BlurDefaults
import top.yukonga.miuix.kmp.blur.ProgressiveBlur
import top.yukonga.miuix.kmp.blur.progressiveTextureBlur
import top.yukonga.miuix.kmp.theme.MiuixTheme


private const val HeaderScrimBlurRadius = 80f

@Composable
fun GlassHeaderScrim(
    backdrop: Backdrop,
    advanced: Boolean,
    strength: Float,
    modifier: Modifier = Modifier,
    gradient: ProgressiveBlur = ProgressiveBlur.Top.copy(curve = 0.5f),
) {
    val scheme = MiuixTheme.colorScheme
    if (advanced) {
        val blendColors = remember(scheme.surface) {
            listOf(BlendColorEntry(scheme.surface.copy(alpha = 0.3f)))
        }
        val colors = BlurDefaults.blurColors(blendColors = blendColors)
        val active = strength > 0.01f
        // 与 GlassTopBarBand 同理：enabled 反复切换会让 miuix 释放并重建采样图层，
        // 第二次进场时按旧坐标算出的 padding 会把壁纸切出亮色块。激活后保持启用，
        // 显隐只由外层 alpha 控制。
        val everActivated = remember { mutableStateOf(false) }
        if (active) everActivated.value = true
        Box(
            modifier = modifier
                .graphicsLayer { alpha = strength }
                .progressiveTextureBlur(
                    backdrop = backdrop,
                    shape = RectangleShape,
                    gradient = gradient,
                    blurRadius = HeaderScrimBlurRadius,
                    colors = colors,
                    enabled = active || everActivated.value,
                ),
        )
    } else {
        Box(
            modifier = modifier
                .graphicsLayer { alpha = strength }
                .drawWithContent {
                    drawContent()
                    drawRect(
                        brush = Brush.verticalGradient(
                            0f to scheme.surface.copy(alpha = 0.94f),
                            0.5f to scheme.surface.copy(alpha = 0.55f),
                            1f to Color.Transparent,
                        ),
                    )
                },
        )
    }
}
