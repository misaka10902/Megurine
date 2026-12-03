package moe.megurine.music.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.LocalContentColor

/**
 * 顶栏图标统一规格，对齐 Melox 的顶栏图标封装：
 * 尺寸 28dp、字重 300（库内 Normal=305 / Regular=330，按指定数值取 300）。
 * 尺寸与字重只在此处定义。
 */
object TopBarIconDefaults {
    val Size: Dp = 28.dp
    val Weight: Float = 300f
}

/** 以顶栏字重生成 ImageVector，供 SelectionAction 等非 composable 场景复用。 */
fun VariableSymbol.toTopBarVector(): ImageVector = toImageVector(TopBarIconDefaults.Weight)

/**
 * 顶栏槽位切换的视觉参数，由 [TopBarSlotSwap] 逐帧下发。
 *
 * 关键约束：**alpha 不能加在含玻璃按钮的节点上**（包括 `Modifier.alpha` /
 * `fadeIn/fadeOut` / `graphicsLayer { alpha }`）。离屏层会按节点 bounds 裁剪，
 * 而玻璃阴影是画在 bounds 之外的，一裁就露出平直的方形边缘。
 * 所以淡出交给按钮自己的 `surfaceAlpha`（着色器里调制 alpha，不建层），
 * 图标本体再用一层小范围 alpha。缩放是纯变换，由槽位对整块内容统一施加
 * （`graphicsLayer { scaleX/scaleY }`，不建离屏层），因此不管槽位里放的是不是
 * [TopBarSlotGlassButton]，圆钮都会一起放大缩小。
 */
@Immutable
data class TopBarSlotFx(
    val alpha: Float = 1f,
)

val LocalTopBarSlotFx = compositionLocalOf { TopBarSlotFx() }

/** 当前槽位下按钮的整体不透明度，喂给 `GlassIconButton(surfaceAlpha = ...)`。 */
@Composable
fun topBarSlotAlpha(): Float = LocalTopBarSlotFx.current.alpha

/** 顶栏图标统一入口（Symbol）。 */
@Composable
fun TopBarIcon(
    symbol: VariableSymbol,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) {
    Icon(
        imageVector = symbol.toTopBarVector(),
        contentDescription = contentDescription,
        modifier = Modifier.size(TopBarIconDefaults.Size).topBarSlotGlyph(modifier),
        tint = tint,
    )
}

/** 顶栏图标统一入口（已生成的 ImageVector，如 SelectionAction.icon）。 */
@Composable
fun TopBarIcon(
    imageVector: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) {
    Icon(
        imageVector = imageVector,
        contentDescription = contentDescription,
        modifier = Modifier.size(TopBarIconDefaults.Size).topBarSlotGlyph(modifier),
        tint = tint,
    )
}

/** 图标本体跟随槽位淡出淡入；图标尺寸很小，这一层 alpha 不会碰到玻璃阴影。 */
@Composable
private fun Modifier.topBarSlotGlyph(outer: Modifier): Modifier {
    val glyphAlpha = LocalTopBarSlotFx.current.alpha
    return this
        .then(outer)
        .then(if (glyphAlpha < 1f) Modifier.graphicsLayer { alpha = glyphAlpha } else Modifier)
}

/**
 * 顶栏玻璃图标按钮：`GlassIconButton` + [TopBarIcon] 的固定组合。
 *
 * 顶栏动作散落在各个弹层里，每处都要手写一层 GlassIconButton、再手动处理禁用色；
 * 统一到这里以后，尺寸/字重/禁用态只有一份定义。
 */
@Composable
fun TopBarGlassAction(
    imageVector: ImageVector,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = if (enabled) {
        MiuixTheme.colorScheme.onSurface
    } else {
        MiuixTheme.colorScheme.disabledOnSecondaryVariant
    },
) {
    GlassIconButton(
        onClick = { if (enabled) onClick() },
        modifier = modifier,
    ) {
        TopBarIcon(
            imageVector = imageVector,
            contentDescription = description,
            tint = tint,
        )
    }
}

/** 顶栏玻璃图标按钮（Symbol 版本，字重与尺寸沿用 [TopBarIconDefaults]）。 */
@Composable
fun TopBarGlassAction(
    symbol: VariableSymbol,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = if (enabled) {
        MiuixTheme.colorScheme.onSurface
    } else {
        MiuixTheme.colorScheme.disabledOnSecondaryVariant
    },
) {
    GlassIconButton(
        onClick = { if (enabled) onClick() },
        modifier = modifier,
    ) {
        TopBarIcon(
            symbol = symbol,
            contentDescription = description,
            tint = tint,
        )
    }
}

/**
 * 顶栏动作槽位里的玻璃圆钮。
 *
 * 与直接写 [GlassIconButton] 的区别只有一点：整体不透明度走 `surfaceAlpha`
 * （着色器里调制，不产生离屏层），所以按钮淡出时圆形阴影不会露出方角。
 * 缩放由外层槽位统一施加，这里不需要再管。
 */
@Composable
fun TopBarSlotGlassButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    GlassIconButton(
        onClick = onClick,
        modifier = modifier,
        surfaceAlpha = topBarSlotAlpha(),
        content = content,
    )
}

/**
 * 顶栏槽位的两态切换：普通态 ↔ 选择态。
 *
 * 复刻「旧内容整颗淡出缩没、新内容从小长回原尺寸」的手感——
 * 出场的 26% 里淡出并缩小，入场从 30% 才开始，从 0.72 缓出放大到 1.0，
 * 全程单调、结尾不过冲。总时长 460ms，比上一版明显放缓。槽位宽度按时间轴插值，
 * [align] 固定贴边的一侧（右侧动作 `CenterEnd`、左侧返回 `CenterStart`），
 * 收放时图标不会横向漂移。
 *
 * 这里刻意不用 `AnimatedContent`：它的 `fadeIn/fadeOut` 是给整块内容加
 * `graphicsLayer { alpha }`，会把玻璃阴影裁成方影；而纯 `scaleIn/scaleOut`
 * 又没有视频里那种「先化掉再弹出来」的层次。所以淡出淡入改由
 * [LocalTopBarSlotFx] 下发到按钮内部（`surfaceAlpha` + 图标 alpha）。
 */
@Composable
fun TopBarSlotSwap(
    selecting: Boolean,
    modifier: Modifier = Modifier,
    align: Alignment = Alignment.CenterEnd,
    normal: @Composable () -> Unit,
    selectingContent: @Composable () -> Unit,
) {
    val timeline = remember { Animatable(if (selecting) 1f else 0f) }
    LaunchedEffect(selecting) {
        timeline.animateTo(
            targetValue = if (selecting) 1f else 0f,
            animationSpec = tween(SlotSwapMillis, easing = FastOutSlowInEasing),
        )
    }
    val progress = timeline.value
    // 沿「当前这一次切换的方向」归一化，进场慢、退场快，掉头时也连续。
    val travel = if (selecting) progress else 1f - progress
    val outT = (travel / SlotOutFraction).coerceIn(0f, 1f)
    val inT = ((travel - SlotInDelay) / (1f - SlotInDelay)).coerceIn(0f, 1f)
    val outAlpha = 1f - outT
    val inAlpha = inT.coerceIn(0f, 1f)
    val outScale = 1f - SlotExitShrink * outT
    // 只做单调放大：从 SlotEnterScale 缓入到 1，不再有末尾的过冲回弹。
    val inScale = SlotEnterScale + (1f - SlotEnterScale) * easeOutCubic(inT)

    val selectingAlpha = if (selecting) inAlpha else outAlpha
    val selectingScale = if (selecting) inScale else outScale
    val normalAlpha = if (selecting) outAlpha else inAlpha
    val normalScale = if (selecting) outScale else inScale

    // 两端彻底透明后就不再组合，避免常驻一颗采样背景的透明玻璃按钮。
    val showNormal = normalAlpha > 0.002f || progress <= 0.002f
    val showSelecting = selectingAlpha > 0.002f || progress >= 0.998f

    Layout(
        modifier = modifier,
        content = {
            if (showNormal) {
                // 缩放施加在整块槽位内容上：槽位里放什么都会跟着一起放大缩小。
                // 纯变换（alpha 保持 1）不建离屏层，玻璃阴影画在 bounds 之外也不会被裁。
                Box(
                    modifier = Modifier.graphicsLayer {
                        scaleX = normalScale
                        scaleY = normalScale
                    },
                ) {
                    CompositionLocalProvider(
                        LocalTopBarSlotFx provides TopBarSlotFx(alpha = normalAlpha),
                    ) { normal() }
                }
            }
            if (showSelecting) {
                Box(
                    modifier = Modifier.graphicsLayer {
                        scaleX = selectingScale
                        scaleY = selectingScale
                    },
                ) {
                    CompositionLocalProvider(
                        LocalTopBarSlotFx provides TopBarSlotFx(alpha = selectingAlpha),
                    ) { selectingContent() }
                }
            }
        },
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val placeables = measurables.map { it.measure(loose) }
        val width = when {
            placeables.isEmpty() -> 0
            placeables.size == 1 -> placeables[0].width
            // 槽宽比内容先到位：等内容真正弹出来时格子已经是目标宽度，
            // 圆钮不会在过窄的格子里向左溢出。
            else -> lerpInt(
                placeables[0].width,
                placeables[1].width,
                (travel / 0.5f).coerceIn(0f, 1f),
            )
        }
        val height = placeables.maxOfOrNull { it.height } ?: 0
        layout(width, height) {
            placeables.forEach { placeable ->
                val x = if (align == Alignment.CenterEnd) width - placeable.width else 0
                placeable.place(x, (height - placeable.height) / 2)
            }
        }
    }
}

/** 槽位切换总时长；出场占前段、入场占后段。 */
private const val SlotSwapMillis = 460

/** 出场淡出所占的时间比例（越小 = 消失越快）。 */
private const val SlotOutFraction = 0.26f

/** 入场从这一比例之后才开始，形成「先化掉、再长出来」的前后层次。 */
private const val SlotInDelay = 0.30f

/** 入场起始缩放。 */
private const val SlotEnterScale = 0.72f

/** 出场收尾时缩小到的幅度。 */
private const val SlotExitShrink = 0.10f

/** 缓出立方：起步快、收尾贴合 1，不产生过冲。 */
private fun easeOutCubic(t: Float): Float {
    val u = 1f - t
    return 1f - u * u * u
}

private fun lerpInt(start: Int, stop: Int, fraction: Float): Int =
    (start + (stop - start) * fraction).roundToInt()
