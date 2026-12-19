package moe.megurine.music.ui.components

import android.graphics.RuntimeShader
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.LayerOutsets
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs

data class DispersionShadow(
    val radius: Dp,
    val offsetX: Dp = 0.dp,
    val offsetY: Dp = 0.dp,
    val color: Color = Color.Black,
    val dispersion: Float = 0.8f,
)

object DispersionShadows {
    val Bar = DispersionShadow(radius = (64f / 3f).dp, offsetY = (2f / 3f).dp, dispersion = 0.8f)
    val Button = DispersionShadow(radius = 5.45.dp, offsetY = 5.45.dp, dispersion = 0.8f)
    val Pill = DispersionShadow(radius = (24f / 3f).dp, dispersion = 0.5f)
}

private const val SHADER = """
uniform float2 in_shadowOffset;
uniform float2 in_shadowShape;
uniform float4 in_shadowColor;
uniform float4 in_shadowBounds;
uniform float in_cornerRadius;
float sdRoundRect(float2 p, float2 halfSize, float r) {
    float2 q = abs(p) - halfSize + r;
    return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
}
half4 main(float2 coord) {
    float2 center = (in_shadowBounds.xy + in_shadowBounds.zw) * 0.5;
    float2 halfSize = (in_shadowBounds.zw - in_shadowBounds.xy) * 0.5;
    float d = sdRoundRect(coord - in_shadowOffset - center, halfSize, in_cornerRadius);
    float reach = max(in_shadowShape.x, 0.5);
    float t = clamp(1.0 - d / reach, 0.0, 1.0);
    float falloff = pow(t, 1.0 / max(in_shadowShape.y, 0.05));
    float a = falloff * in_shadowColor.a;
    return half4(half3(in_shadowColor.rgb * a), half(a));
}
"""

@Composable
internal fun Modifier.dispersionShadow(
    shape: Shape,
    shadow: DispersionShadow,
    alpha: () -> Float = { 1f },
): Modifier {
    val density = LocalDensity.current
    return drawWithCache {
        val reachPx = with(density) { shadow.radius.toPx() }
        val offsetXPx = with(density) { shadow.offsetX.toPx() }
        val offsetYPx = with(density) { shadow.offsetY.toPx() }
        val outline = shape.createOutline(size, androidx.compose.ui.unit.LayoutDirection.Ltr, density)
        val cornerRadiusPx = when (outline) {
            is Outline.Rounded -> outline.roundRect.topLeftCornerRadius.x
            is Outline.Generic -> 0f
            is Outline.Rectangle -> 0f
        }
        val shader = RuntimeShader(SHADER).apply {
            setFloatUniform("in_shadowOffset", offsetXPx, offsetYPx)
            setFloatUniform("in_shadowShape", reachPx, shadow.dispersion)
            setFloatUniform("in_shadowBounds", 0f, 0f, size.width, size.height)
            setFloatUniform("in_cornerRadius", cornerRadiusPx)
        }
        val brush = ShaderBrush(shader)
        val pad = reachPx + maxOf(abs(offsetXPx), abs(offsetYPx)) + 2f
        val drawSize = Size(size.width + pad * 2, size.height + pad * 2)
        onDrawWithContent {
            val a = (alpha() * shadow.color.alpha).coerceIn(0f, 1f)
            if (a > 0f) {
                shader.setFloatUniform(
                    "in_shadowColor",
                    shadow.color.red,
                    shadow.color.green,
                    shadow.color.blue,
                    a,
                )
                drawRect(brush = brush, topLeft = Offset(-pad, -pad), size = drawSize)
            }
            drawContent()
        }
    }
}

internal fun Density.dispersionShadowOutsets(shadow: DispersionShadow): LayerOutsets {
    val reach = with(this) { shadow.radius.toPx() + maxOf(abs(shadow.offsetX.toPx()), abs(shadow.offsetY.toPx())) }
    return LayerOutsets(all = with(this) { reach.toDp() } + 2.dp)
}
