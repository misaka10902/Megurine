package moe.megurine.music.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.TopAppBarDefaults
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.BlendColorEntry
import top.yukonga.miuix.kmp.blur.BlurDefaults
import top.yukonga.miuix.kmp.blur.ProgressiveBlur
import top.yukonga.miuix.kmp.blur.progressiveTextureBlur
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Top bar progressive band aligned with Melox's GlassTopAppBar band.
 *
 * The miuix library hard-codes a 32dp radius and a linear (curve = 1) falloff inside
 * GlassTopAppBar, so the parameters below cannot be reached from the outside. This file renders
 * the band in the app instead and the top bar only draws its foreground.
 */
object GlassTopBarBandDefaults {

    /** Melox: GlassTopAppBarDefaults.ProgressiveBlurRadius（80dp）。 */
    const val BlurRadius: Float = 80f

    /** Melox: ProgressiveBlur.Top.copy(curve = 0.25f)。 */
    const val Curve: Float = 0.25f

    /** Melox: RampDistance used by the fixed (non expandable) bar. */
    val RampDistance = 48.dp

    /** Melox: 条带越过顶栏底边继续向下延伸的距离。 */
    val Overhang = 20.dp

    /** Melox multiplies the whole band (content + overhang) by this factor. */
    const val Headroom: Float = 1.2f

    /** 模糊按 Melox 的做法一直渐变到条带底部（ProgressiveBlur.Top 的 endFraction = 1）。 */
    const val BlurEndFraction: Float = 1f

    /** Fraction of the band height that stays fully opaque before the alpha tail starts. */
    private const val FadeMaskStart: Float = 0.72f

    /** Melox: TopAppBarBandBrush.MAX_ALPHA. */
    private const val FallbackMaxAlpha = 0.90f

    /** Brush for a top bar that no longer paints a band itself. */
    val TransparentBrush: Brush = Brush.verticalGradient(
        listOf(Color.Transparent, Color.Transparent),
    )

    /** Melox 的顶部 scrim：模糊之上再压一层 surface 渐变，让顶栏区域保持可读。 */
    @Composable
    fun scrimBrush(surface: Color): Brush = remember(surface) {
        Brush.verticalGradient(
            0f to surface.copy(alpha = 0.50f),
            0.25f to surface.copy(alpha = 0.44f),
            0.5f to surface.copy(alpha = 0.32f),
            0.75f to surface.copy(alpha = 0.16f),
            0.9f to surface.copy(alpha = 0.05f),
            1f to Color.Transparent,
        )
    }

    /** Alpha mask that dissolves the bottom of the band so its rect edge is never visible. */
    val FadeMaskBrush: Brush = Brush.verticalGradient(
        0f to Color.Black,
        FadeMaskStart to Color.Black,
        1f to Color.Transparent,
    )

    /** Melox fallback band: 17 stops easing to zero with smootherstep. */
    @Composable
    fun fallbackBrush(surface: Color): Brush = remember(surface) {
        val stops = List(17) { it / 16f }
        val colorStops = stops.map { t ->
            val fade = t * t * t * (t * (t * 6f - 15f) + 10f)
            t to surface.copy(alpha = FallbackMaxAlpha * (1f - fade))
        }
        Brush.verticalGradient(colorStops = colorStops.toTypedArray())
    }
}

/**
 * Band strength for a top bar.
 *
 * Expandable bars follow the collapse progress, fixed bars ramp in over [GlassTopBarBandDefaults.RampDistance]
 * of scrolling so the band never pops. Without a scroll behavior the material flag is used.
 */
@Composable
fun rememberGlassTopBarBandStrength(
    scrollBehavior: ScrollBehavior?,
    expandable: Boolean,
    isContentScrolled: Boolean = false,
): () -> Float {
    if (expandable && scrollBehavior != null) {
        return remember(scrollBehavior) {
            { scrollBehavior.state.collapsedFraction.coerceIn(0f, 1f) }
        }
    }
    val density = LocalDensity.current
    val rampPx = with(density) { GlassTopBarBandDefaults.RampDistance.toPx() }
    val mask by animateFloatAsState(
        targetValue = if (isContentScrolled) 1f else 0f,
        animationSpec = tween(durationMillis = 100, easing = LinearEasing),
        label = "glassTopBarBandMask",
    )
    val behavior = scrollBehavior
    if (behavior != null) {
        return remember(behavior, rampPx) {
            // Only the settled scroll position drives the band. The elastic overscroll at the top
            // (pull-to-refresh on the explore page) used to ramp it in as well, painting an 80dp
            // frozen snapshot over the content right when the finger pulls — that reads as the
            // wallpaper being cut. Overscroll is excluded here so the band only follows real scroll.
            { ((-behavior.state.contentOffset) / rampPx).coerceIn(0f, 1f) }
        }
    }
    return remember(mask) { { mask } }
}

/** Draws the blurred band that sits behind a top bar. */
@Composable
fun GlassTopBarBand(
    backdrop: Backdrop,
    advanced: Boolean,
    strength: () -> Float,
    modifier: Modifier = Modifier,
) {
    val surface = MiuixTheme.colorScheme.surface
    if (advanced) {
        val blendColors = remember(surface) {
            listOf(BlendColorEntry(surface.copy(alpha = 0.2f)))
        }
        val colors = BlurDefaults.blurColors(blendColors = blendColors)
        val gradient = remember {
            ProgressiveBlur.Top.copy(
                endFraction = GlassTopBarBandDefaults.BlurEndFraction,
                curve = GlassTopBarBandDefaults.Curve,
            )
        }
        val fadeMask = GlassTopBarBandDefaults.FadeMaskBrush
        val active by remember(strength) { derivedStateOf { strength() > 0.001f } }
        // miuix 的 drawBackdrop 节点在 enabled 从 true 变 false 时会 releaseGraphicsLayers()，
        // 下次再启用时又用上一次的坐标重建 progressive padding。滚动到顶后再次上滑，
        // 重建出的采样偏移会让壁纸被切出一块亮色；第一次上滑则是干净的图层，所以正常。
        // 激活过一次之后就保持启用，显隐完全交给外层 graphicsLayer 的 alpha，
        // 杜绝反复释放 / 重建带来的一切采样错位（壁纸、横屏 rail 坐标都受影响）。
        val everActivated = remember { mutableStateOf(false) }
        if (active) everActivated.value = true
        val blurEnabled = active || everActivated.value
        Box(
            modifier = modifier
                .graphicsLayer {
                    alpha = strength().coerceIn(0f, 1f)
                    compositingStrategy = CompositingStrategy.Offscreen
                }
                // The tail mask runs on the *composited* band, after the blurred plate and the
                // scrim are both on the canvas, so the band rect can never end with a hard edge.
                .drawWithContent {
                    // 强度为 0 时整块是不可见的，直接跳过绘制即可：这是横屏最贵的一层
                    // （整条顶栏宽度 × 80dp 的渐进模糊 + DstIn 掩码 + 离屏层），页面停在顶部
                    // 时每帧都在为一个 alpha=0 的图层做全宽的模糊合成。跳过不产生任何像素差异。
                    if (strength() <= 0.0005f) return@drawWithContent
                    drawContent()
                    if (active) drawRect(brush = fadeMask, blendMode = BlendMode.DstIn)
                },
        ) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .progressiveTextureBlur(
                        backdrop = backdrop,
                        shape = RectangleShape,
                        gradient = gradient,
                        blurRadius = GlassTopBarBandDefaults.BlurRadius,
                        colors = colors,
                        enabled = blurEnabled,
                    ),
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(GlassTopBarBandDefaults.scrimBrush(surface)),
            )
        }
    } else {
        val brush = GlassTopBarBandDefaults.fallbackBrush(surface)
        Box(
            modifier = modifier
                .graphicsLayer { alpha = strength().coerceIn(0f, 1f) }
                .drawWithContent { drawRect(brush = brush) },
        )
    }
}

/**
 * Places [bar] normally and paints the band behind it without inflating the slot height, so the
 * band can reach past the bar into the scrolling content.
 *
 * @param bottomContentHeight height of the bar's bottom content (a tab row), or `null` to fall back
 *   to the measured bar height. When a value is given the band is sized from the *collapsed*
 *   geometry (status inset + collapsed title row + this height), which is what the miuix bar does
 *   internally. The measured height cannot be trusted: a bar keeps the large-title expansion
 *   reserved, and when a page arrives already collapsed the bar is measured tall for the first
 *   frames — the band then stretches far past the bar and its tail slices a visible line across the
 *   wallpaper, which reads as the top of the wallpaper being cut.
 */
@Composable
fun GlassTopBarBandHost(
    backdrop: Backdrop,
    advanced: Boolean,
    strength: () -> Float,
    bottomContentHeight: Dp? = null,
    bar: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val topInsets = WindowInsets.systemBars
    val overhangPx = with(density) { GlassTopBarBandDefaults.Overhang.roundToPx() }
    Layout(
        content = {
            GlassTopBarBand(
                backdrop = backdrop,
                advanced = advanced,
                strength = strength,
                modifier = Modifier.fillMaxSize(),
            )
            bar()
        },
    ) { measurables, constraints ->
        val barPlaceable = measurables[1].measure(constraints.copy(minWidth = 0, minHeight = 0))
        val collapsedBasePx = topInsets.getTop(this) +
            with(this) { TopAppBarDefaults.CollapsedHeight.roundToPx() } +
            with(this) { (bottomContentHeight ?: 0.dp).roundToPx() }
        val barBasePx = if (bottomContentHeight != null) collapsedBasePx else barPlaceable.height
        val bandHeight = ((barBasePx.toFloat() + overhangPx) * GlassTopBarBandDefaults.Headroom)
            .toInt()
            .coerceAtLeast(1)
        val bandPlaceable = measurables[0].measure(Constraints.fixed(barPlaceable.width, bandHeight))
        layout(barPlaceable.width, barPlaceable.height) {
            bandPlaceable.placeRelative(0, 0)
            barPlaceable.placeRelative(0, 0)
        }
    }
}
