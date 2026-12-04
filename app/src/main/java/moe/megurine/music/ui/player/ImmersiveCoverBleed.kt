package moe.megurine.music.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 沉浸封面里「封面下沿 → 背景」的模糊渐变（对应 Melox 的 immersive artwork backdrop）。
 *
 * Melox 的做法是把封面按同一套 Crop 映射放大、模糊后铺到背景上：映射一致，模糊层与封面
 * 边缘的像素就是连续的；封面自身再按比例做一圈羽化遮罩，边缘随之化进模糊层，看不到硬切边。
 * 这里只保留真正产出观感的那一段：从封面羽化起点往下一整条模糊带，尾部淡出到背景，
 * 于是专辑下沿是「溶解」进背景的。
 *
 * 几何与不透明度都走回调、在绘制阶段读取：歌词横滑时封面每帧都在动，如果在这里按组合期
 * 的值算，整个播放页会跟着 60fps 重组（歌词、控件全在里面），白白掉帧。
 *
 * @param bitmap 当前封面位图；`null`（无封面）时整层不参与组合。
 * @param bounds 封面在播放页坐标系里的可见矩形，必须与实际绘制的封面同源。
 * @param alpha 整层不透明度，由入场与歌词页过渡驱动。
 */
@Composable
internal fun ImmersiveCoverBleed(
    bitmap: ImageBitmap?,
    bounds: () -> Rect,
    alpha: () -> Float,
    modifier: Modifier = Modifier,
) {
    val image = bitmap ?: return

    // 换歌（bitmap 变）时这一层只做一次轻微过渡，不能从 0 淡起：封面翻转是瞬间换图的，
    // 羽化区若先变成完全透明，露出的就是背景色 —— 那正是「封面下半截被切了一刀」。
    // 起点留在 0.72，只为抹掉新旧两张图之间的色差。
    val contentFade = remember(image) { Animatable(0.72f) }
    LaunchedEffect(image) {
        contentFade.animateTo(1f, tween(durationMillis = 240, easing = FastOutSlowInEasing))
    }

    val density = LocalDensity.current
    val skirtPx = with(density) { BleedSkirt.toPx() }
    val blurPx = with(density) { BleedBlurRadius.toPx() }

    Box(
        modifier = modifier
            // 固定高度的带宽，位置由 translationY 在图层里给：这样高度不必依赖封面几何，
            // 封面在动画里缩放时这里不会触发重新测量。
            .fillMaxWidth()
            .height(BleedBandHeight)
            .graphicsLayer {
                val rect = bounds()
                val a = alpha()
                // 上沿抬到封面内部（羽化起点以上一段），而不是正好压在羽化起点上。
                // 顶边若落在羽化起点，边框外是背景、内侧是模糊图 —— 那条边就是切边，
                // 封面一旦半透明还会透出一整块灰。抬进去之后，羽化区透出的已经是
                // 连续的同一张图（只是被柔化），过渡才是真的「溶解」。
                translationY = rect.bottom - rect.height * ImmersiveCoverFeather * BleedAnchor
                this.alpha = a * contentFade.value
                compositingStrategy = CompositingStrategy.Offscreen
                // 完全透明时把模糊关掉，歌词页那种「看不见但还在算」的状态不占 GPU。
                renderEffect = if (a * contentFade.value > 0.002f) {
                    BlurEffect(blurPx, blurPx, TileMode.Clamp)
                } else {
                    null
                }
            }
            .drawBehind {
                // 歌词页 / 封面不可见时整层不画：模糊图哪怕只剩一点残影，压在封面上
                // 就是一整块灰白蒙版。
                if (alpha() * contentFade.value <= 0.002f) return@drawBehind
                val rect = bounds()
                val featherStart = rect.height * ImmersiveCoverFeather
                val top = rect.bottom - featherStart * BleedAnchor
                val band = size.height.coerceAtLeast(1f)
                // 与封面同一套 ContentScale.Crop 映射（等比放大到刚好盖住可见矩形、居中），
                // 模糊层与封面落在同一块像素上，接缝处才是连续的同一张图。
                val scale = max(rect.width / image.width, rect.height / image.height)
                val drawWidth = image.width * scale
                val drawHeight = image.height * scale
                drawImage(
                    image = image,
                    srcOffset = IntOffset.Zero,
                    srcSize = IntSize(image.width, image.height),
                    dstOffset = IntOffset(
                        (rect.center.x - drawWidth / 2f).roundToInt(),
                        (rect.center.y - drawHeight / 2f - top).roundToInt(),
                    ),
                    dstSize = IntSize(drawWidth.roundToInt(), drawHeight.roundToInt()),
                    filterQuality = FilterQuality.Low,
                )
                // 竖直遮罩（smoothstep）：顶边 0 → 羽化起点 1 → 尾部淡出到背景。
                // 顶边必须有这一小段渐入，否则模糊层被 box 裁断的那条边会直接显示成硬线；
                // 这段落在封面不透明区里，肉眼看不见，只是把接缝让给了封面自己。
                val fadeInEnd = (featherStart * (BleedAnchor - 1f)).coerceAtLeast(1f)
                val skirt = skirtPx.coerceAtLeast(1f)
                val stops = Array(TailStopCount) { index ->
                    val t = index / (TailStopCount - 1f)
                    val y = t * band
                    val rise = smoothstep((y / fadeInEnd).coerceIn(0f, 1f))
                    val fall = if (y <= fadeInEnd) {
                        0f
                    } else {
                        smoothstep(((y - fadeInEnd) / skirt).coerceIn(0f, 1f))
                    }
                    t to Color.Black.copy(alpha = (rise * (1f - fall)).coerceIn(0f, 1f))
                }
                drawRect(
                    brush = Brush.verticalGradient(*stops),
                    blendMode = BlendMode.DstIn,
                )
            },
    )
}

/** 封面边缘羽化比例（相对封面边长），与 Melox 的 `immersiveArtworkFeather` 同一取值。 */
internal const val ImmersiveCoverFeather = 0.14f

/** smoothstep 采样点数：Compose 的渐变不支持缓动，用足够密的色标把曲线铺出来。 */
private const val TailStopCount = 13

/**
 * 模糊带上沿相对羽化起点的抬高倍数。
 *
 * 1.0 就是「顶边正好压在羽化起点」——那是错的：顶边外侧是背景、内侧是模糊图，
 * 封面的羽化区一透光，这条边就变成一道硬切边；封面再半透明一点，整层就是一块灰。
 * 抬到 2.2 之后，顶边落在封面完全不透明的内部，模糊层在被看到之前就已经铺满，
 * 遮罩再给它一段渐入，接缝彻底交给封面自己的羽化去处理。
 */
private const val BleedAnchor = 1.35f

internal fun smoothstep(t: Float): Float = t * t * (3f - 2f * t)

/** 模糊带的固定高度：必须大于「羽化段 + 尾部过渡」，多出来的部分是透明的。 */
private val BleedBandHeight = 320.dp

/** 模糊带在羽化起点以下的长度：越大过渡越缓，太小会像一条硬边。 */
private val BleedSkirt = 180.dp

/** 背景模糊半径：Melox 的沉浸封面用 44.dp。封面本身是清晰的，这一层只负责「延续」。 */
private val BleedBlurRadius = 44.dp

/**
 * 封面下沿羽化遮罩（DstIn 用）。
 *
 * 严格对齐 Melox 的 `ImmersiveFeather.mask`：smoothstep（3t²-2t³）从羽化起点一路铺到素材
 * 边缘 —— 起点处 alpha=1、边缘处 alpha=0。之前用的三个线性色标实际只覆盖最后 7%，
 * 封面下沿会留下一条能看出来的分界线。Compose 的渐变没有缓动，这里按采样点铺出来。
 */
internal fun immersiveFeatherBrush(
    feather: Float,
    startY: Float = 0f,
    endY: Float = Float.POSITIVE_INFINITY,
): Brush {
    val start = (1f - feather).coerceIn(0f, 1f)
    val stops = Array(TailStopCount) { index ->
        val t = index / (TailStopCount - 1f)
        val eased = t * t * (3f - 2f * t)
        (start + (1f - start) * t) to Color.Black.copy(alpha = 1f - eased)
    }
    // 渐变的纵向范围默认是整块 DrawScope。画在「封面自己那么大」的图层里时没问题，
    // 但画在整屏图层里（飞行封面就是）就必须显式给 startY/endY，否则羽化段落在封面下方，
    // 封面矩形内 alpha 恒为 1 —— 等于没有羽化。
    return Brush.verticalGradient(*stops, startY = startY, endY = endY)
}
